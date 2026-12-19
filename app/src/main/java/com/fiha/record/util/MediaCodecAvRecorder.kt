package com.fiha.record.util

import android.annotation.SuppressLint
import android.media.*
import android.media.projection.MediaProjection
import android.os.Build
import android.os.Bundle
import android.view.Surface
import com.fiha.record.data.AudioSourceMode
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean

class MediaCodecAvRecorder(
    private val outputFile: File,
    private val videoWidth: Int,
    private val videoHeight: Int,
    private val videoBitrateBps: Int,
    private val videoFps: Int,
    private val audioMode: AudioSourceMode,
    private val mediaProjection: MediaProjection
) {
    var inputSurface: Surface? = null
        private set

    private var videoEncoder: MediaCodec? = null
    private var audioEncoder: MediaCodec? = null
    private var muxer: MediaMuxer? = null

    private var micRecord: AudioRecord? = null
    private var internalRecord: AudioRecord? = null

    private val isRunning = AtomicBoolean(false)
    private val muxerLock = Object()
    private var muxerStarted = false
    private var videoTrackIndex = -1
    private var audioTrackIndex = -1
    private var activeAudioCapture = false

    // Shared timeline anchor (microseconds) so Video Frame 0 and Audio Sample 0 are 100% locked
    private var basePtsUs: Long = -1L
    private var firstVideoKeyframeWritten = false
    private var lastVideoPtsUs: Long = -1L
    private var lastAudioPtsUs: Long = -1L

    private class PendingPacket(
        val isVideo: Boolean,
        val data: ByteBuffer,
        val info: MediaCodec.BufferInfo
    )
    private val pendingPackets = ArrayList<PendingPacket>()

    private var videoThread: Thread? = null
    private var audioThread: Thread? = null

    companion object {
        private const val SAMPLE_RATE = 44100
        private const val AUDIO_BITRATE = 128_000
    }

    @SuppressLint("MissingPermission")
    fun prepare() {
        muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

        // 1. Setup Video Encoder (H.264 / AVC) dengan High Profile + CABAC + VBR (TANPA B-Frames agar urutan PTS 100% monotonik & tidak lag/fast-forward!)
        val vCodec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        val highProfileFormat = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, videoWidth, videoHeight).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, videoBitrateBps)
            setInteger(MediaFormat.KEY_FRAME_RATE, videoFps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            setInteger(MediaFormat.KEY_BITRATE_MODE, MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR)
            setInteger(MediaFormat.KEY_PROFILE, MediaCodecInfo.CodecProfileLevel.AVCProfileHigh)
            setInteger(MediaFormat.KEY_LEVEL, MediaCodecInfo.CodecProfileLevel.AVCLevel41)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                setInteger(MediaFormat.KEY_MAX_B_FRAMES, 0)
            }
        }

        try {
            vCodec.configure(highProfileFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        } catch (_: Exception) {
            // Fallback ke konfigurasi standar jika SoC tidak menerima parameter High Profile / B-Frames tertentu
            vCodec.reset()
            val fallbackFormat = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, videoWidth, videoHeight).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE, videoBitrateBps)
                setInteger(MediaFormat.KEY_FRAME_RATE, videoFps)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            }
            vCodec.configure(fallbackFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        }
        inputSurface = vCodec.createInputSurface()
        videoEncoder = vCodec

        // 2. Setup Audio Capture & AAC Encoder (jika tidak MUTE)
        if (audioMode != AudioSourceMode.MUTE) {
            setupAudioPipeline()
        }
    }

    @SuppressLint("MissingPermission")
    private fun setupAudioPipeline() {
        val channelConfig = AudioFormat.CHANNEL_IN_STEREO
        val encoding = AudioFormat.ENCODING_PCM_16BIT
        val minBufSize = AudioRecord.getMinBufferSize(SAMPLE_RATE, channelConfig, encoding)
            .coerceAtLeast(4096) * 2

        val wantMic = audioMode == AudioSourceMode.MIC || audioMode == AudioSourceMode.INTERNAL_AND_MIC
        val wantInternal = (audioMode == AudioSourceMode.INTERNAL || audioMode == AudioSourceMode.INTERNAL_AND_MIC) &&
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q

        if (wantMic) {
            try {
                val rec = AudioRecord(
                    MediaRecorder.AudioSource.MIC,
                    SAMPLE_RATE,
                    channelConfig,
                    encoding,
                    minBufSize
                )
                if (rec.state == AudioRecord.STATE_INITIALIZED) {
                    micRecord = rec
                } else {
                    rec.release()
                }
            } catch (_: Exception) {}
        }

        if (wantInternal && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                val playbackConfig = AudioPlaybackCaptureConfiguration.Builder(mediaProjection)
                    .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                    .addMatchingUsage(AudioAttributes.USAGE_GAME)
                    .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
                    .build()

                val audioFormat = AudioFormat.Builder()
                    .setEncoding(encoding)
                    .setSampleRate(SAMPLE_RATE)
                    .setChannelMask(channelConfig)
                    .build()

                val rec = AudioRecord.Builder()
                    .setAudioFormat(audioFormat)
                    .setBufferSizeInBytes(minBufSize)
                    .setAudioPlaybackCaptureConfig(playbackConfig)
                    .build()

                if (rec.state == AudioRecord.STATE_INITIALIZED) {
                    internalRecord = rec
                } else {
                    rec.release()
                }
            } catch (_: Exception) {}
        }

        if (micRecord != null || internalRecord != null) {
            try {
                val audioFormat = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, SAMPLE_RATE, 2).apply {
                    setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                    setInteger(MediaFormat.KEY_BIT_RATE, AUDIO_BITRATE)
                    setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
                }
                val aCodec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
                aCodec.configure(audioFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                audioEncoder = aCodec
                activeAudioCapture = true
            } catch (_: Exception) {
                activeAudioCapture = false
            }
        }
    }

    fun start() {
        isRunning.set(true)
        videoEncoder?.start()

        // Force instant keyframe on start so second 0 doesn't lag
        requestImmediateSyncFrame()

        if (activeAudioCapture) {
            audioEncoder?.start()
            try { micRecord?.startRecording() } catch (_: Exception) {}
            try { internalRecord?.startRecording() } catch (_: Exception) {}
        }

        videoThread = Thread({ drainVideoLoop() }, "FihaVideoDrain").apply { start() }
        if (activeAudioCapture) {
            audioThread = Thread({ pumpAndDrainAudioLoop() }, "FihaAudioLoop").apply { start() }
        }
    }

    fun requestImmediateSyncFrame() {
        try {
            val params = Bundle().apply {
                putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0)
            }
            videoEncoder?.setParameters(params)
        } catch (_: Exception) {}
    }

    private fun drainVideoLoop() {
        val codec = videoEncoder ?: return
        val bufferInfo = MediaCodec.BufferInfo()

        while (isRunning.get()) {
            drainCodec(codec, bufferInfo, isVideo = true, firstTimeoutUs = 10_000L)
        }

        try {
            codec.signalEndOfInputStream()
            var eosAttempts = 0
            while (eosAttempts < 50) {
                val sawEos = drainCodec(codec, bufferInfo, isVideo = true, firstTimeoutUs = 10_000L)
                if (sawEos) break
                eosAttempts++
            }
        } catch (_: Exception) {}
    }

    private fun pumpAndDrainAudioLoop() {
        val codec = audioEncoder ?: return
        val bufferInfo = MediaCodec.BufferInfo()
        val chunkBytes = 2048
        val micBuffer = ByteArray(chunkBytes)
        val internalBuffer = ByteArray(chunkBytes)
        val mixedBuffer = ByteArray(chunkBytes)
        val bb1 = ByteBuffer.wrap(micBuffer).order(ByteOrder.LITTLE_ENDIAN)
        val bb2 = ByteBuffer.wrap(internalBuffer).order(ByteOrder.LITTLE_ENDIAN)
        val bbOut = ByteBuffer.wrap(mixedBuffer).order(ByteOrder.LITTLE_ENDIAN)

        var anchorAudioStartUs = -1L
        var totalSamplesQueued = 0L

        while (isRunning.get()) {
            var readBytes = 0
            val mic = micRecord
            val internal = internalRecord

            if (mic != null && internal != null) {
                // Pace loop with blocking mic read, and pull internal audio non-blocking
                // so sequential blocking reads never double latency or cause buffer underruns.
                val r1 = mic.read(micBuffer, 0, chunkBytes)
                val r2 = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    internal.read(internalBuffer, 0, chunkBytes, AudioRecord.READ_NON_BLOCKING)
                } else {
                    internal.read(internalBuffer, 0, chunkBytes)
                }
                readBytes = maxOf(r1.coerceAtLeast(0), r2.coerceAtLeast(0))
                if (readBytes > 0) {
                    val samples = readBytes / 2
                    for (i in 0 until samples) {
                        val s1 = if (i * 2 < r1) bb1.getShort(i * 2).toInt() else 0
                        val s2 = if (i * 2 < r2) bb2.getShort(i * 2).toInt() else 0
                        val sum = (s1 + s2).coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                        bbOut.putShort(i * 2, sum)
                    }
                }
            } else if (mic != null) {
                val r = mic.read(mixedBuffer, 0, chunkBytes)
                if (r > 0) readBytes = r
            } else if (internal != null) {
                val r = internal.read(mixedBuffer, 0, chunkBytes)
                if (r > 0) readBytes = r
            }

            if (readBytes > 0) {
                val readFinishedUs = System.nanoTime() / 1000L
                val framesInChunk = (readBytes / 4).toLong() // 16-bit stereo = 4 bytes per audio frame
                val chunkDurationUs = (framesInChunk * 1_000_000L) / SAMPLE_RATE

                // AudioRecord.read() blocks UNTIL the chunk is full, so the first sample of this chunk
                // was actually captured (readFinishedUs - chunkDurationUs) ago!
                if (anchorAudioStartUs < 0L) {
                    anchorAudioStartUs = readFinishedUs - chunkDurationUs
                }
                val chunkPtsUs = anchorAudioStartUs + ((totalSamplesQueued * 1_000_000L) / SAMPLE_RATE)
                totalSamplesQueued += framesInChunk

                try {
                    val inIdx = codec.dequeueInputBuffer(10_000)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx)
                        inBuf?.clear()
                        inBuf?.put(mixedBuffer, 0, readBytes)
                        codec.queueInputBuffer(inIdx, 0, readBytes, chunkPtsUs, 0)
                    }
                } catch (_: Exception) {}
            }

            drainCodec(codec, bufferInfo, isVideo = false)
        }

        // Send EOS to audio encoder
        try {
            val inIdx = codec.dequeueInputBuffer(10_000)
            if (inIdx >= 0) {
                val eosPtsUs = if (anchorAudioStartUs >= 0L) {
                    anchorAudioStartUs + ((totalSamplesQueued * 1_000_000L) / SAMPLE_RATE)
                } else {
                    System.nanoTime() / 1000L
                }
                codec.queueInputBuffer(
                    inIdx,
                    0,
                    0,
                    eosPtsUs,
                    MediaCodec.BUFFER_FLAG_END_OF_STREAM
                )
            }
            drainCodec(codec, bufferInfo, isVideo = false)
        } catch (_: Exception) {}
    }

    private fun drainCodec(
        codec: MediaCodec,
        bufferInfo: MediaCodec.BufferInfo,
        isVideo: Boolean,
        firstTimeoutUs: Long = 0L
    ): Boolean {
        var waitUs = firstTimeoutUs
        var sawEos = false
        while (true) {
            val outIdx = try {
                codec.dequeueOutputBuffer(bufferInfo, waitUs)
            } catch (_: Exception) {
                break
            }
            waitUs = 0L

            if (outIdx == MediaCodec.INFO_TRY_AGAIN_LATER) {
                break
            } else if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                synchronized(muxerLock) {
                    val newFormat = codec.outputFormat
                    if (isVideo) {
                        if (videoTrackIndex < 0) {
                            videoTrackIndex = muxer?.addTrack(newFormat) ?: -1
                        }
                    } else {
                        if (audioTrackIndex < 0) {
                            audioTrackIndex = muxer?.addTrack(newFormat) ?: -1
                        }
                    }
                    checkAndStartMuxerLocked()
                }
            } else if (outIdx >= 0) {
                val encodedData = codec.getOutputBuffer(outIdx)
                if (encodedData != null && bufferInfo.size > 0 &&
                    (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0
                ) {
                    synchronized(muxerLock) {
                        // Establish basePtsUs exclusively from the FIRST VIDEO KEYFRAME
                        // so video starts smoothly at 0.00s and audio aligns with that exact moment
                        if (isVideo && basePtsUs < 0L) {
                            val isKeyFrame = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_SYNC_FRAME) != 0
                            if (isKeyFrame || !activeAudioCapture) {
                                basePtsUs = bufferInfo.presentationTimeUs
                                firstVideoKeyframeWritten = true
                            }
                        }

                        if (muxerStarted && basePtsUs >= 0L) {
                            writeNormalizedSampleLocked(isVideo, encodedData, bufferInfo)
                        } else if (!isVideo || (bufferInfo.flags and MediaCodec.BUFFER_FLAG_SYNC_FRAME) != 0) {
                            // Queue packet in memory while waiting for the other track or first video keyframe
                            if (pendingPackets.size < 180) {
                                encodedData.position(bufferInfo.offset)
                                encodedData.limit(bufferInfo.offset + bufferInfo.size)
                                val copyBuf = ByteBuffer.allocate(bufferInfo.size)
                                copyBuf.put(encodedData)
                                copyBuf.flip()

                                val copyInfo = MediaCodec.BufferInfo().apply {
                                    set(0, bufferInfo.size, bufferInfo.presentationTimeUs, bufferInfo.flags)
                                }
                                pendingPackets.add(PendingPacket(isVideo, copyBuf, copyInfo))
                            }
                        }
                    }
                }
                try {
                    codec.releaseOutputBuffer(outIdx, false)
                } catch (_: Exception) {}

                if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                    sawEos = true
                    break
                }
            } else {
                break
            }
        }
        return sawEos
    }

    private fun checkAndStartMuxerLocked() {
        if (muxerStarted) return
        val videoReady = videoTrackIndex >= 0
        val audioReady = !activeAudioCapture || audioTrackIndex >= 0
        if (videoReady && audioReady) {
            try {
                muxer?.start()
                muxerStarted = true
                flushPendingPacketsLocked()
            } catch (_: Exception) {}
        }
    }

    private fun flushPendingPacketsLocked() {
        if (!muxerStarted || pendingPackets.isEmpty()) return

        // Find the first video keyframe in pending packets if basePtsUs isn't set yet
        if (basePtsUs < 0L) {
            val firstVideo = pendingPackets.firstOrNull { it.isVideo }
            if (firstVideo != null) {
                basePtsUs = firstVideo.info.presentationTimeUs
                firstVideoKeyframeWritten = true
            } else {
                // Wait until the first video keyframe arrives before flushing
                return
            }
        }

        for (pkt in pendingPackets) {
            writeNormalizedSampleLocked(pkt.isVideo, pkt.data, pkt.info)
        }
        pendingPackets.clear()
    }

    private fun writeNormalizedSampleLocked(
        isVideo: Boolean,
        encodedData: ByteBuffer,
        bufferInfo: MediaCodec.BufferInfo
    ) {
        if (pendingPackets.isNotEmpty()) {
            val queueCopy = ArrayList(pendingPackets)
            pendingPackets.clear()
            for (pkt in queueCopy) {
                writeSingleSampleLocked(pkt.isVideo, pkt.data, pkt.info)
            }
        }
        writeSingleSampleLocked(isVideo, encodedData, bufferInfo)
    }

    private fun writeSingleSampleLocked(
        isVideo: Boolean,
        encodedData: ByteBuffer,
        bufferInfo: MediaCodec.BufferInfo
    ) {
        val relPtsUs = bufferInfo.presentationTimeUs - basePtsUs
        // Drop any pre-video audio packets captured before the first video frame
        if (!isVideo && relPtsUs < 0L) {
            return
        }

        var safePtsUs = relPtsUs.coerceAtLeast(0L)
        if (isVideo) {
            if (safePtsUs <= lastVideoPtsUs) {
                safePtsUs = lastVideoPtsUs + 1L
            }
            lastVideoPtsUs = safePtsUs
        } else {
            if (safePtsUs <= lastAudioPtsUs) {
                safePtsUs = lastAudioPtsUs + 1L
            }
            lastAudioPtsUs = safePtsUs
        }

        val trackIdx = if (isVideo) videoTrackIndex else audioTrackIndex
        if (trackIdx >= 0) {
            val outInfo = MediaCodec.BufferInfo().apply {
                set(bufferInfo.offset, bufferInfo.size, safePtsUs, bufferInfo.flags)
            }
            encodedData.position(bufferInfo.offset)
            encodedData.limit(bufferInfo.offset + bufferInfo.size)
            try {
                muxer?.writeSampleData(trackIdx, encodedData, outInfo)
            } catch (_: Exception) {}
        }
    }

    fun stopAndRelease() {
        isRunning.set(false)

        try { videoThread?.join(1500) } catch (_: Exception) {}
        try { audioThread?.join(1500) } catch (_: Exception) {}

        try { micRecord?.stop() } catch (_: Exception) {}
        try { micRecord?.release() } catch (_: Exception) {}
        micRecord = null

        try { internalRecord?.stop() } catch (_: Exception) {}
        try { internalRecord?.release() } catch (_: Exception) {}
        internalRecord = null

        try { videoEncoder?.stop() } catch (_: Exception) {}
        try { videoEncoder?.release() } catch (_: Exception) {}
        videoEncoder = null

        try { audioEncoder?.stop() } catch (_: Exception) {}
        try { audioEncoder?.release() } catch (_: Exception) {}
        audioEncoder = null

        synchronized(muxerLock) {
            pendingPackets.clear()
            if (muxerStarted) {
                try { muxer?.stop() } catch (_: Exception) {}
                muxerStarted = false
            }
            try { muxer?.release() } catch (_: Exception) {}
            muxer = null
        }

        try { inputSurface?.release() } catch (_: Exception) {}
        inputSurface = null
    }
}
