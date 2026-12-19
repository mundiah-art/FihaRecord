package com.fiha.record.util

import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToLong

/**
 * 1:1 Native Kotlin Port of slsr.py (patch_bytes_slsr).
 * Melakukan injeksi byte-level pada box MP4 (moov, trak, mdia, minf, stbl, stsd, esds, stsz, stsc, stts, stco/co64)
 * dengan memodifikasi descriptor AAC SBR/PS, menambahkan silent tail frame, dan mengkloning track audio kedua.
 */
object SlsrMp4Patcher {

    private val CONTAINERS = setOf("moov", "trak", "mdia", "minf", "stbl", "edts", "dinf")
    private val AAC_RATES = intArrayOf(
        96000, 88200, 64000, 48000, 44100, 32000, 24000, 22050, 16000, 12000, 11025, 8000, 7350
    )
    private val SILENT_FRAME = byteArrayOf(33, 16, 4, 96, 140.toByte(), 28)

    private fun u32(data: ByteArray, off: Int): Long {
        return ((data[off].toLong() and 0xFF) shl 24) or
                ((data[off + 1].toLong() and 0xFF) shl 16) or
                ((data[off + 2].toLong() and 0xFF) shl 8) or
                (data[off + 3].toLong() and 0xFF)
    }

    private fun u64(data: ByteArray, off: Int): Long {
        return (u32(data, off) shl 32) or (u32(data, off + 4) and 0xFFFFFFFFL)
    }

    private fun p32(value: Long): ByteArray {
        val v = value and 0xFFFFFFFFL
        return byteArrayOf(
            ((v ushr 24) and 0xFF).toByte(),
            ((v ushr 16) and 0xFF).toByte(),
            ((v ushr 8) and 0xFF).toByte(),
            (v and 0xFF).toByte()
        )
    }

    private fun p64(value: Long): ByteArray {
        val out = ByteArray(8)
        ByteBuffer.wrap(out).putLong(value)
        return out
    }

    private fun p32s(vararg values: Long): ByteArray {
        val out = ByteArray(values.size * 4)
        for (i in values.indices) {
            val b = p32(values[i])
            System.arraycopy(b, 0, out, i * 4, 4)
        }
        return out
    }

    private fun fourccStr(bytes: ByteArray, off: Int = 0): String {
        return String(bytes, off, 4, StandardCharsets.ISO_8859_1)
    }

    private fun fourccBytes(name: String): ByteArray {
        val raw = name.toByteArray(StandardCharsets.ISO_8859_1)
        val out = ByteArray(4) { ' '.code.toByte() }
        System.arraycopy(raw, 0, out, 0, minOf(4, raw.size))
        return out
    }

    private fun makeBox(name: String, payload: ByteArray): ByteArray {
        val out = ByteArray(8 + payload.size)
        val lenBytes = p32((payload.size + 8).toLong())
        val nameBytes = fourccBytes(name)
        System.arraycopy(lenBytes, 0, out, 0, 4)
        System.arraycopy(nameBytes, 0, out, 4, 4)
        System.arraycopy(payload, 0, out, 8, payload.size)
        return out
    }

    private class SlSrBox(
        var name: String,
        var data: ByteArray,
        var raw: ByteArray? = null,
        var children: MutableList<SlSrBox>? = null
    ) {
        fun deepCopy(): SlSrBox {
            return SlSrBox(
                name = name,
                data = data.copyOf(),
                raw = raw?.copyOf(),
                children = children?.map { it.deepCopy() }?.toMutableList()
            )
        }
    }

    private data class HeaderInfo(
        val name: String,
        val headerSize: Int,
        val totalSize: Int,
        val isZeroSize: Boolean
    )

    private fun readHeader(data: ByteArray, offset: Int, available: Int): HeaderInfo {
        require(available >= 8) { "Invalid MP4 header (<8 bytes)" }
        val size32 = u32(data, offset)
        val header = if (size32 == 1L) 16 else 8
        require(available >= header) { "Invalid MP4 extended header" }
        val totalLong = when {
            size32 == 1L -> u64(data, offset + 8)
            size32 == 0L -> available.toLong()
            else -> size32
        }
        require(totalLong >= header && totalLong <= available) {
            "Invalid box size $totalLong (available $available)"
        }
        return HeaderInfo(
            name = fourccStr(data, offset + 4),
            headerSize = header,
            totalSize = totalLong.toInt(),
            isZeroSize = (size32 == 0L)
        )
    }

    private fun parseBoxes(data: ByteArray, depth: Int = 0): MutableList<SlSrBox> {
        require(depth < 16) { "Box nesting too deep" }
        val result = mutableListOf<SlSrBox>()
        var pos = 0
        while (pos < data.size) {
            val h = readHeader(data, pos, data.size - pos)
            val raw = data.copyOfRange(pos, pos + h.totalSize)
            val payload = raw.copyOfRange(h.headerSize, raw.size)
            val children = if (h.name in CONTAINERS) parseBoxes(payload, depth + 1) else null
            result.add(SlSrBox(h.name, payload, raw, children))
            pos += h.totalSize
        }
        return result
    }

    private fun serializeBox(item: SlSrBox): ByteArray {
        val ch = item.children
        if (ch != null) {
            val bos = ByteArrayOutputStream()
            for (c in ch) {
                bos.write(serializeBox(c))
            }
            return makeBox(item.name, bos.toByteArray())
        }
        item.raw?.let { return it }
        return makeBox(item.name, item.data)
    }

    private fun child(item: SlSrBox, name: String): SlSrBox {
        return item.children?.firstOrNull { it.name == name }
            ?: throw IllegalStateException("Missing MP4 box: $name")
    }

    private fun findChild(item: SlSrBox, name: String): SlSrBox? {
        return item.children?.firstOrNull { it.name == name }
    }

    private fun setData(item: SlSrBox, newData: ByteArray) {
        item.data = newData
        item.raw = null
    }

    private fun writeInt(item: SlSrBox, offset: Int, width: Int, value: Long) {
        require(value >= 0) { "Negative int write" }
        val copy = item.data.copyOf()
        val encoded = if (width == 8) p64(value) else p32(value)
        System.arraycopy(encoded, 0, copy, offset, width)
        setData(item, copy)
    }

    private fun readInt(data: ByteArray, offset: Int, width: Int): Long {
        return if (width == 8) u64(data, offset) else u32(data, offset)
    }

    private data class DescriptorSpan(val tag: Int, val contentStart: Int, val contentEnd: Int)

    private fun readDescriptor(data: ByteArray, start: Int, limit: Int = data.size): DescriptorSpan {
        require(start < limit) { "Descriptor out of range" }
        val tag = data[start].toInt() and 0xFF
        var pos = start + 1
        var length = 0
        for (i in 0 until 4) {
            require(pos < limit) { "Invalid descriptor length" }
            val v = data[pos].toInt() and 0xFF
            pos++
            length = (length * 128) + (v and 0x7F)
            if ((v and 0x80) == 0) {
                require(pos + length <= limit) { "Descriptor content exceeds limit" }
                return DescriptorSpan(tag, pos, pos + length)
            }
        }
        throw IllegalStateException("Invalid MPEG-4 descriptor")
    }

    private fun descriptorBytes(tag: Int, payload: ByteArray): ByteArray {
        val len = payload.size
        val header = byteArrayOf(
            tag.toByte(),
            (0x80 or (len ushr 21)).toByte(),
            (0x80 or ((len ushr 14) and 0x7F)).toByte(),
            (0x80 or ((len ushr 7) and 0x7F)).toByte(),
            (len and 0x7F).toByte()
        )
        return header + payload
    }

    private fun patchAudioDescription(stsd: SlSrBox): Pair<Int, ByteArray> {
        val data = stsd.data
        require(data.size >= 44 && u32(data, 0) == 0L && u32(data, 4) == 1L) {
            "Invalid stsd header"
        }
        val sample = data.copyOfRange(8, data.size)
        require(fourccStr(sample, 4) == "mp4a" && u32(sample, 0) == sample.size.toLong()) {
            "Not an mp4a sample entry"
        }
        // Pastikan channel count = 2 (stereo) di byte 24..25
        if ((sample[24].toInt() and 0xFF) != 0 || (sample[25].toInt() and 0xFF) != 2) {
            sample[24] = 0
            sample[25] = 2
        }

        val entries = parseBoxes(sample.copyOfRange(36, sample.size))
        val esds = entries.firstOrNull { it.name == "esds" }
            ?: throw IllegalStateException("Missing esds box")
        val esdsData = esds.data
        require(esdsData.size >= 4 && u32(esdsData, 0) == 0L) { "Invalid esds version" }
        val decoder = readDescriptor(esdsData, 4)
        require(decoder.tag == 3 && decoder.contentEnd - decoder.contentStart >= 3) {
            "Invalid ES_Descriptor"
        }

        var rateIndex = -1
        val rebuilt = ByteArrayOutputStream()
        var pos = decoder.contentStart + 3
        while (pos < decoder.contentEnd) {
            val item = readDescriptor(esdsData, pos, decoder.contentEnd)
            if (item.tag != 4) {
                rebuilt.write(esdsData.copyOfRange(pos, item.contentEnd))
            } else {
                require(item.contentEnd - item.contentStart >= 13 && (esdsData[item.contentStart].toInt() and 0xFF) == 64) {
                    "Invalid DecoderConfigDescriptor"
                }
                val nested = ByteArrayOutputStream()
                var nestedPos = item.contentStart + 13
                while (nestedPos < item.contentEnd) {
                    val sub = readDescriptor(esdsData, nestedPos, item.contentEnd)
                    if (sub.tag != 5) {
                        nested.write(esdsData.copyOfRange(nestedPos, sub.contentEnd))
                    } else {
                        val config = esdsData.copyOfRange(sub.contentStart, sub.contentEnd)
                        require(rateIndex < 0 && config.size >= 2) { "Duplicate or short AudioSpecificConfig" }
                        val b0 = config[0].toInt() and 0xFF
                        val b1 = config[1].toInt() and 0xFF
                        rateIndex = ((b0 and 7) shl 1) or (b1 ushr 7)
                        require(rateIndex in AAC_RATES.indices) { "Unsupported AAC rate index: $rateIndex" }

                        val table = rateIndex.toString(2).padStart(4, '0')
                        val configBits = "00010" + table + "0000000000001" + table +
                                "00000001000000000000000010000"
                        val paddedLen = ((configBits.length + 7) / 8) * 8
                        val padded = configBits.padEnd(paddedLen, '0') + "00000000"
                        val patchedConfig = ByteArray(padded.length / 8) { idx ->
                            padded.substring(idx * 8, idx * 8 + 8).toInt(2).toByte()
                        }
                        nested.write(descriptorBytes(5, patchedConfig))
                    }
                    nestedPos = sub.contentEnd
                }
                val decPayload = esdsData.copyOfRange(item.contentStart, item.contentStart + 13) + nested.toByteArray()
                rebuilt.write(descriptorBytes(4, decPayload))
            }
            pos = item.contentEnd
        }

        require(rateIndex >= 0) { "AAC rate index not found" }
        val newEsdsPayload = esdsData.copyOfRange(0, 4) +
                descriptorBytes(
                    3,
                    esdsData.copyOfRange(decoder.contentStart, decoder.contentStart + 3) + rebuilt.toByteArray()
                ) +
                esdsData.copyOfRange(decoder.contentEnd, esdsData.size)
        setData(esds, newEsdsPayload)

        val entriesBytes = ByteArrayOutputStream()
        for (e in entries) {
            entriesBytes.write(serializeBox(e))
        }
        val replacement = makeBox("mp4a", sample.copyOfRange(8, 36) + entriesBytes.toByteArray())
        return Pair(AAC_RATES[rateIndex], p32s(0L, 2L) + sample + replacement)
    }

    private fun tableCount(item: SlSrBox, stride: Int): Int {
        require(item.data.size >= 8 && u32(item.data, 0) == 0L) { "Invalid table box ${item.name}" }
        val count = u32(item.data, 4).toInt()
        require(item.data.size == 8 + count * stride && count <= 5_000_000) {
            "Table size mismatch in ${item.name}"
        }
        return count
    }

    private data class HeaderFields(val offset: Int, val width: Int, val duration: Long, val scale: Long)

    private fun headerFields(item: SlSrBox): HeaderFields {
        val v = item.data[0].toInt() and 0xFF
        require(v == 0 || v == 1) { "Unsupported header version $v" }
        val version1 = (v == 1)
        val isTkhd = (item.name == "tkhd")
        val offset = if (isTkhd) (if (version1) 28 else 20) else (if (version1) 24 else 16)
        val width = if (version1) 8 else 4
        return HeaderFields(
            offset = offset,
            width = width,
            duration = readInt(item.data, offset, width),
            scale = if (isTkhd) 0L else u32(item.data, offset - 4)
        )
    }

    private fun extendEdit(
        item: SlSrBox,
        audioDuration: Long,
        audioScale: Long,
        movieScale: Long,
        sampleRate: Int,
        duration: Long,
        tail: Long
    ): Long {
        val edts = findChild(item, "edts") ?: return tail
        val elst = child(edts, "elst")
        val data = elst.data
        val v = data[0].toInt() and 0xFF
        val width = if (v == 1) 8 else 4
        val count = u32(data, 4).toInt()
        val stride = 2 * width + 4
        if (count !in 1..2 || data.size != 8 + count * stride) return tail
        val offset = 8 + (count - 1) * stride
        val segment = readInt(data, offset, width)
        val mediaTime = readInt(data, offset + width, width)
        val difference = (audioDuration - mediaTime) * movieScale - segment * audioScale
        val extra = tail + max(0L, ceil(difference.toDouble() / audioScale.toDouble()).toLong())
        writeInt(elst, offset, width, segment + extra)
        return extra
    }

    private data class TopBox(
        val name: String,
        val at: Long,
        val size: Long,
        val width: Int,
        val zero: Boolean
    )

    private fun copyRange(raf: RandomAccessFile, out: OutputStream, offset: Long, length: Long, buf: ByteArray) {
        raf.seek(offset)
        var remaining = length
        while (remaining > 0L) {
            val toRead = minOf(buf.size.toLong(), remaining).toInt()
            val n = raf.read(buf, 0, toRead)
            require(n > 0) { "Unexpected EOF while streaming MP4 box" }
            out.write(buf, 0, n)
            remaining -= n.toLong()
        }
    }

    /**
     * Versi streaming rendah-RAM dari patchBytesSlsr:
     * Hanya membaca box `moov` ke memori, sementara `mdat` dan box lain di-stream langsung
     * dalam potongan 64 KB antar file untuk mencegah OutOfMemoryError pada video besar.
     */
    fun patchFileSlsr(inputFile: File, outputFile: File) {
        val fileLength = inputFile.length()
        require(fileLength >= 8L) { "Invalid MP4 file (<8 bytes)" }

        RandomAccessFile(inputFile, "r").use { raf ->
            val tops = mutableListOf<TopBox>()
            val hdrBuf = ByteArray(16)
            var pos = 0L
            while (pos < fileLength) {
                val available = fileLength - pos
                require(available >= 8L) { "Invalid MP4 header (<8 bytes)" }
                raf.seek(pos)
                raf.readFully(hdrBuf, 0, 8)
                val size32 = u32(hdrBuf, 0)
                val headerSize = if (size32 == 1L) 16 else 8
                require(available >= headerSize.toLong()) { "Invalid MP4 extended header" }
                if (headerSize == 16) {
                    raf.readFully(hdrBuf, 8, 8)
                }
                val totalLong = when {
                    size32 == 1L -> u64(hdrBuf, 8)
                    size32 == 0L -> available
                    else -> size32
                }
                require(totalLong >= headerSize.toLong() && totalLong <= available) {
                    "Invalid box size $totalLong (available $available)"
                }
                val name = fourccStr(hdrBuf, 4)
                require(tops.size < 10000 && name !in setOf("moof", "sidx", "mfra", "ssix")) {
                    "Unsupported fragmented MP4 box $name"
                }
                tops.add(TopBox(name, pos, totalLong, headerSize, size32 == 0L))
                pos += totalLong
            }

            val moovs = tops.filter { it.name == "moov" }
            val mdats = tops.filter { it.name == "mdat" }
            require(moovs.size == 1 && mdats.isNotEmpty() && moovs[0].width == 8) {
                "Invalid moov/mdat layout"
            }
            val moov = moovs[0]
            require(moov.size <= Int.MAX_VALUE.toLong()) { "moov box too large" }
            val moovBytes = ByteArray(moov.size.toInt())
            raf.seek(moov.at)
            raf.readFully(moovBytes)

            val (silent, serializedRoot) = buildPatchedSlsrTail(moovBytes, fileLength)

            val copyBuf = ByteArray(64 * 1024)
            BufferedOutputStream(FileOutputStream(outputFile), 64 * 1024).use { out ->
                for (item in tops) {
                    if (item == moov) {
                        out.write(p32(item.size))
                        out.write(fourccBytes("free"))
                        copyRange(raf, out, item.at + 8L, item.size - 8L, copyBuf)
                    } else if (item.zero) {
                        out.write(p32(item.size))
                        copyRange(raf, out, item.at + 4L, item.size - 4L, copyBuf)
                    } else {
                        copyRange(raf, out, item.at, item.size, copyBuf)
                    }
                }
                out.write(makeBox("mdat", silent))
                out.write(serializedRoot)
                out.flush()
            }
        }
    }

    fun patchBytesSlsr(data: ByteArray): ByteArray {
        val tops = mutableListOf<TopBox>()
        var pos = 0
        while (pos < data.size) {
            val h = readHeader(data, pos, data.size - pos)
            require(tops.size < 10000 && h.name !in setOf("moof", "sidx", "mfra", "ssix")) {
                "Unsupported fragmented MP4 box ${h.name}"
            }
            tops.add(TopBox(h.name, pos.toLong(), h.totalSize.toLong(), h.headerSize, h.isZeroSize))
            pos += h.totalSize
        }

        val moovs = tops.filter { it.name == "moov" }
        val mdats = tops.filter { it.name == "mdat" }
        require(moovs.size == 1 && mdats.isNotEmpty() && moovs[0].width == 8) {
            "Invalid moov/mdat layout"
        }
        val moov = moovs[0]
        val moovAt = moov.at.toInt()
        val moovSize = moov.size.toInt()
        val (silent, serializedRoot) = buildPatchedSlsrTail(
            data.copyOfRange(moovAt, moovAt + moovSize),
            data.size.toLong()
        )

        val outBos = ByteArrayOutputStream(data.size + silent.size + serializedRoot.size + 16)
        for (item in tops) {
            val at = item.at.toInt()
            val sz = item.size.toInt()
            if (item == moov) {
                outBos.write(p32(item.size))
                outBos.write(fourccBytes("free"))
                outBos.write(data, at + 8, sz - 8)
            } else if (item.zero) {
                outBos.write(p32(item.size))
                outBos.write(data, at + 4, sz - 4)
            } else {
                outBos.write(data, at, sz)
            }
        }
        outBos.write(makeBox("mdat", silent))
        outBos.write(serializedRoot)
        return outBos.toByteArray()
    }

    private fun buildPatchedSlsrTail(moovBytes: ByteArray, originalFileLength: Long): Pair<ByteArray, ByteArray> {
        val root = parseBoxes(moovBytes)[0]
        val tracks = root.children!!.filter { it.name == "trak" }
        val audioTracks = tracks.filter { track ->
            val hdlr = child(child(track, "mdia"), "hdlr")
            fourccStr(hdlr.data, 8) == "soun"
        }
        require(audioTracks.size == 1) { "Expected 1 audio track, found ${audioTracks.size}" }
        val audio = audioTracks[0]
        val media = child(audio, "mdia")
        val minf = child(media, "minf")
        val stbl = child(minf, "stbl")

        val stsd = child(stbl, "stsd")
        val (sampleRate, patchedStsd) = patchAudioDescription(stsd)

        val stsz = child(stbl, "stsz")
        val uniform = u32(stsz.data, 4)
        val sampleCount = u32(stsz.data, 8).toInt()
        require(sampleCount in 1..5_000_000) { "Invalid audio sample count" }

        fun sampleSize(index: Int): Long {
            return if (uniform != 0L) uniform else u32(stsz.data, 12 + 4 * index)
        }

        val stsc = child(stbl, "stsc")
        val runs = tableCount(stsc, 12)
        val offsets = findChild(stbl, "stco") ?: child(stbl, "co64")
        var offsetWidth = if (offsets.name == "stco") 4 else 8
        val chunks = tableCount(offsets, offsetWidth)

        val stts = child(stbl, "stts")
        val timingCount = tableCount(stts, 8)
        var audioDuration = 0L
        val timing = mutableListOf<LongArray>()
        for (i in 0 until timingCount) {
            val count = u32(stts.data, 8 + 8 * i)
            val delta = u32(stts.data, 12 + 8 * i)
            timing.add(longArrayOf(count, delta))
            audioDuration += count * delta
        }

        val mdhd = child(media, "mdhd")
        val mvhd = child(root, "mvhd")
        val tkhd = child(audio, "tkhd")
        val audioHeader = headerFields(mdhd)
        val movieHeader = headerFields(mvhd)
        val trackHeader = headerFields(tkhd)

        val tailFrames = max(10, ceil(0.35 * sampleRate.toDouble() / 1024.0).toInt())
        for (item in stbl.children!!) {
            val payload = item.data
            when (item.name) {
                "sbgp" -> {
                    val header = if ((payload[0].toInt() and 0xFF) == 1) 12 else 8
                    val groups = u32(payload, header).toInt()
                    var covered = 0L
                    for (g in 0 until groups) {
                        covered += u32(payload, header + 4 + 8 * g)
                    }
                    val extra = sampleCount - covered + tailFrames
                    if (groups > 0 && u32(payload, payload.size - 4) == 0L) {
                        val at = payload.size - 8
                        writeInt(item, at, 4, u32(payload, at) + extra)
                    } else {
                        setData(
                            item,
                            payload.copyOfRange(0, header) +
                                    p32((groups + 1).toLong()) +
                                    payload.copyOfRange(header + 4, payload.size) +
                                    p32s(extra, 0L)
                        )
                    }
                }
                "ctts" -> {
                    val count = tableCount(item, 8)
                    setData(
                        item,
                        p32s(0L, (count + 1).toLong()) +
                                payload.copyOfRange(8, payload.size) +
                                p32s(tailFrames.toLong(), 0L)
                    )
                }
                "stss", "stps" -> {
                    val count = tableCount(item, 4)
                    val extraIds = LongArray(tailFrames) { (sampleCount + it + 1).toLong() }
                    setData(
                        item,
                        p32s(0L, (count + tailFrames).toLong()) +
                                payload.copyOfRange(8, payload.size) +
                                p32s(*extraIds)
                    )
                }
                "sdtp", "stdp" -> {
                    val stride = if (item.name == "sdtp") 1 else 2
                    setData(item, payload + ByteArray(stride * tailFrames))
                }
            }
        }

        val tailExtra = tailFrames - 8
        val audioTail = floor(tailFrames.toDouble() * 1024.0 * audioHeader.scale.toDouble() / sampleRate.toDouble()).toLong()
        val movieTail = (audioTail.toDouble() * movieHeader.scale.toDouble() / audioHeader.scale.toDouble()).roundToLong()
        val editExtra = extendEdit(
            audio,
            audioDuration,
            audioHeader.scale,
            movieHeader.scale,
            sampleRate,
            trackHeader.duration,
            movieTail
        )
        writeInt(tkhd, trackHeader.offset, trackHeader.width, trackHeader.duration + editExtra)
        writeInt(mdhd, audioHeader.offset, audioHeader.width, audioHeader.duration + audioTail)

        for (i in 0 until tailFrames) {
            val d1 = floor((i + 1).toDouble() * 1024.0 * audioHeader.scale.toDouble() / sampleRate.toDouble()).toLong()
            val d0 = floor(i.toDouble() * 1024.0 * audioHeader.scale.toDouble() / sampleRate.toDouble()).toLong()
            val delta = d1 - d0
            if (timing.last()[1] == delta) {
                timing.last()[0] += 1L
            } else {
                timing.add(longArrayOf(1L, delta))
            }
        }

        val newStts = ByteArray(8 + timing.size * 8)
        System.arraycopy(p32(timing.size.toLong()), 0, newStts, 4, 4)
        for ((idx, pair) in timing.withIndex()) {
            System.arraycopy(p32(pair[0]), 0, newStts, 8 + idx * 8, 4)
            System.arraycopy(p32(pair[1]), 0, newStts, 12 + idx * 8, 4)
        }
        setData(stts, newStts)

        val totalSamples = sampleCount + tailFrames
        val newStsz = ByteArray(12 + 4 * totalSamples)
        System.arraycopy(p32(totalSamples.toLong()), 0, newStsz, 8, 4)
        for (i in 0 until totalSamples) {
            val sz = if (i < sampleCount) sampleSize(i) else SILENT_FRAME.size.toLong()
            System.arraycopy(p32(sz), 0, newStsz, 12 + 4 * i, 4)
        }
        setData(stsz, newStsz)

        val oldOffsetWidth = offsetWidth
        val firstOffset = originalFileLength + 8L
        val secondOffset = firstOffset + tailExtra.toLong() * SILENT_FRAME.size.toLong()
        offsetWidth = if (oldOffsetWidth == 8 || secondOffset > 0xFFFFFFFFL) 8 else 4
        val newOffsets = ByteArray(8 + (chunks + 2) * offsetWidth)
        System.arraycopy(p32((chunks + 2).toLong()), 0, newOffsets, 4, 4)
        for (i in 0 until (chunks + 2)) {
            val value = when {
                i < chunks -> readInt(offsets.data, 8 + i * oldOffsetWidth, oldOffsetWidth)
                i == chunks -> firstOffset
                else -> secondOffset
            }
            val encoded = if (offsetWidth == 8) p64(value) else p32(value)
            System.arraycopy(encoded, 0, newOffsets, 8 + i * offsetWidth, offsetWidth)
        }
        offsets.name = if (offsetWidth == 8) "co64" else "stco"
        setData(offsets, newOffsets)

        val stscPayload = stsc.data.copyOfRange(8, stsc.data.size)
        fun rebuiltStsc(description: Long): ByteArray {
            return p32s(0L, (runs + 2).toLong()) +
                    stscPayload +
                    p32s((chunks + 1).toLong(), tailExtra.toLong(), 1L, (chunks + 2).toLong(), 8L, description)
        }

        setData(stsc, rebuiltStsc(1L))
        val clone = audio.deepCopy()
        setData(stsc, rebuiltStsc(2L))
        setData(stsd, patchedStsd)

        fun trackId(item: SlSrBox): Long {
            val tkhdBox = child(item, "tkhd")
            return u32(tkhdBox.data, if ((tkhdBox.data[0].toInt() and 0xFF) == 1) 20 else 12)
        }

        val ids = tracks.map { trackId(it) }
        val nextId = (ids.maxOrNull() ?: 1L) + 1L
        val cloneTkhd = child(clone, "tkhd")
        writeInt(cloneTkhd, if ((cloneTkhd.data[0].toInt() and 0xFF) == 1) 20 else 12, 4, nextId)
        val nextOffset = if ((mvhd.data[0].toInt() and 0xFF) == 1) 108 else 96
        val previousNext = u32(mvhd.data, nextOffset)
        val updatedNext = max(nextId + 1L, if (previousNext == 0xFFFFFFFFL) 0L else previousNext)
        writeInt(mvhd, nextOffset, 4, updatedNext)

        if (movieHeader.duration > 0L && !(movieHeader.width == 4 && movieHeader.duration == 0xFFFFFFFFL)) {
            var longest = movieHeader.duration
            for (track in tracks) {
                val fields = headerFields(child(track, "tkhd"))
                if (fields.duration > 0L && !(fields.width == 4 && fields.duration == 0xFFFFFFFFL)) {
                    longest = max(longest, fields.duration)
                }
            }
            writeInt(mvhd, movieHeader.offset, movieHeader.width, longest)
        }

        val audioIdx = root.children!!.indexOf(audio)
        root.children!!.add(audioIdx + 1, clone)

        val silent = ByteArray(SILENT_FRAME.size * tailFrames)
        for (i in 0 until tailFrames) {
            System.arraycopy(SILENT_FRAME, 0, silent, i * SILENT_FRAME.size, SILENT_FRAME.size)
        }

        return Pair(silent, serializeBox(root))
    }
}
