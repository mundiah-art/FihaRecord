package com.fiha.record.util

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import com.fiha.record.data.AutoClipCutMode
import com.fiha.record.data.SettingsRepository
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.DataOutputStream
import java.io.File
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * 1:1 Native Kotlin Port of slsr_workflow.py (AutoClip Engine) dengan Live Terminal Logging.
 */
class AutoClipProcessor(
    private val context: Context,
    private val settingsRepo: SettingsRepository
) {
    data class TranscriptSegment(
        val id: Int,
        val start: Double,
        val end: Double,
        val text: String
    )

    data class TimeRange(
        val start: Double,
        val end: Double
    )

    data class ValidatedClip(
        val title: String,
        val hook: String,
        val caption: String,
        val duration: Double,
        val ranges: List<TimeRange>
    )

    data class AutoClipResult(
        val savedUris: List<Uri>,
        val savedNames: List<String>,
        val clips: List<ValidatedClip>
    )

    interface ProgressListener {
        fun onStepProgress(step: Int, totalSteps: Int, label: String, detail: String)
        fun onLog(line: String)
    }

    companion object {
        private const val MIN_CLIP_SEC = 35.0
        private const val MAX_CLIP_SEC = 50.0
        private const val MIN_SUB_PART_SEC = 12.0
        private const val MIN_TOTAL_CLIP_SEC = 28.0
        private const val PRICE_SAFETY_MARGIN_SEC = 0.25

        // Kamus Kosakata Live Shopping Indonesia untuk Whisper (agar "LD", "BB", "rayon twill", "75 ribu" tidak salah dengar)
        private const val WHISPER_LIVE_FASHION_PROMPT =
            "Transkrip live shopping fashion wanita Indonesia: LD, lingkar dada, BB, berat badan, TB, tinggi badan, " +
            "PB, panjang baju, LP, lingkar pinggang, kg, kilo, cm, etalase, keranjang kuning, checkout, harga, ribu, " +
            "rupiah, diskon, voucher, promo, cashback, flash sale, tebus murah, rayon, twill, crinkle, airflow, " +
            "viscose, katun, rajut, knit, blouse, kemeja, gamis, one set, dress, kulot, jumbo, all size, tujuh puluh, " +
            "delapan puluh, sembilan puluh, seratus."

        // Pola kata harga/promo eksplisit (selalu diblokir di semua mode, termasuk Mode Tunggal)
        private val EXPLICIT_PRICE_PATTERNS = listOf(
            Regex("\\b(?:harga|harganya|seharga|nominal|rupiah|rp\\.?|idr|ribu|ribuan|rb\\b|cepek|gocap|goban|seceng|tebus\\s+murah|murce|under\\s+\\d+|di\\s+bawah\\s+\\d+)\\b", RegexOption.IGNORE_CASE) to "harga/nominal",
            Regex("\\b(?:diskon|promo|promosi|cashback|voucher|kupon|potongan\\s+harga|flash\\s+sale|sale|deal|harga\\s+normal|harga\\s+live|harga\\s+coret|turun\\s+harga)\\b", RegexOption.IGNORE_CASE) to "promo/diskon",
            Regex("\\b(?:hemat|cuma|hanya|mulai\\s+dari|jadi|turun\\s+jadi|dapat\\s+di|kena\\s+di|bayar|cukup|gak\\s+nyampe|nggak\\s+nyampe|ga\\s+sampai)\\s+(?:\\d{2,6}|(?:dua|tiga|empat|lima|enam|tujuh|tuju|delapan|lapan|sembilan|seratus|cepek|gocap|goban)(?:\\s+(?:puluh|pulu|ratus|ribu|lima|satu|dua|tiga|empat|enam|tujuh|delapan|sembilan))*)\\b", RegexOption.IGNORE_CASE) to "penawaran harga"
        )

        // Pola tambahan khusus Mode Standar (lokasi pengiriman)
        private val EXTRA_STANDARD_FORBIDDEN_PATTERNS = listOf(
            Regex("\\b(?:lokasi\\s+pengiriman|pengiriman\\s+dari|dikirim\\s+dari|kirim\\s+dari|asal\\s+pengiriman|gudang\\s+di|berlokasi\\s+di)\\b", RegexOption.IGNORE_CASE) to "lokasi pengiriman"
        )

        // Pola konteks ukuran fisik (BB/TB/LD/LP/PB/etalase) agar angka ukuran TIDAK salah dianggap harga
        private val SIZE_CONTEXT_REGEX = Regex(
            "\\b(?:bb|bebe|be\\s*be|berat\\s+badan|tb|tinggi\\s+badan|ld|elde|el\\s*de|lingkar\\s+dada|lp|lingkar\\s+pinggang|lingkar\\s+paha|pb|pj|panjang|lebar|kg|kilo|cm|centi|senti|size|ukuran|etalase|nomor|no\\.?|kode|warna|motif|model|pcs|biji|pasang|detik|menit|jam)\\b",
            RegexOption.IGNORE_CASE
        )

        // Pola angka lisan ala Host Live tanpa kata ribu/rupiah (misal "tujuh puluh", "delapan lima", "seratus dua puluh", "75", "89")
        private val SPOKEN_OR_DIGIT_PRICE_NUM_REGEX = Regex(
            "\\b(?:(?:(?:dua|tiga|empat|lima|enam|tujuh|tuju|delapan|lapan|sembilan)\\s+(?:puluh|pulu)(?:\\s+(?:satu|dua|tiga|empat|lima|enam|tujuh|tuju|delapan|sembilan))?)|(?:(?:lima|enam|tujuh|tuju|delapan|lapan|sembilan)\\s+(?:lima|sembilan|delapan|tujuh|tuju))|(?:seratus(?:\\s+(?:sepuluh|dua|tiga|empat|lima|enam|tujuh|delapan|sembilan|puluh|ribu))*)|(?:[3-9]\\d|1\\d{2}|2\\d{2})\\s*(?:k|rb|ribu|aja|doang|an)?)\\b",
            RegexOption.IGNORE_CASE
        )

        private val CAPTION_FORBIDDEN_PATTERNS = listOf(
            Regex("\\b(?:stok\\s+tinggal|stok\\s+terbatas|stok\\s+menipis|sisa\\s+stok|limited\\s+stock|barang\\s+ready|ready\\s+stock|ready\\s+ya|po\\b|pre[\\s-]?order)\\b", RegexOption.IGNORE_CASE) to "klaim stok/ready/PO",
            Regex("\\b(?:link|tautan|cek\\s+bio|di\\s+bio|klik\\s+bio)\\b", RegexOption.IGNORE_CASE) to "kata link/bio",
            Regex("\\brekomendasi\\b", RegexOption.IGNORE_CASE) to "kata rekomendasi"
        )
    }

    /**
     * Deteksi Harga Kontekstual (Lapis 1 - Regex Cerdas):
     * - Menangkap kata harga/promo eksplisit ("harga", "ribu", "diskon", "cuma tujuh puluh").
     * - Menangkap angka lisan/digit tanpa kata "ribu" (misal "tujuh puluh", "delapan lima", "75")
     *   HANYA JIKA kalimat tersebut TIDAK mengandung konteks ukuran fisik (BB/TB/LD/LP/PB/cm/kg/etalase).
     */
    private fun hasPriceOrPromoWords(text: String): String? {
        for ((regex, label) in EXPLICIT_PRICE_PATTERNS) {
            if (regex.containsMatchIn(text)) return label
        }
        // Jika tidak ada kata ukuran (BB/LD/cm/kg/etalase), cek angka lisan/digit mencurigakan yang sering dipakai sebut harga
        if (!SIZE_CONTEXT_REGEX.containsMatchIn(text)) {
            val match = SPOKEN_OR_DIGIT_PRICE_NUM_REGEX.find(text)
            if (match != null) {
                val lower = text.lowercase()
                val hasTransactionHint = listOf(
                    "aja", "doang", "kak", "bunda", "say", "checkout", "cek out", "co ",
                    "keranjang", "ambil", "beli", "murah", "dikasih", "kasih", "dapet", "dapat",
                    "normal", "aslinya", "tadinya", "sekarang", "hari ini", "live"
                ).any { it in lower }
                if (hasTransactionHint) {
                    return "indikasi harga lisan (${match.value})"
                }
            }
        }
        return null
    }

    private fun hasForbiddenWords(text: String, includeStandardExtras: Boolean = true): String? {
        hasPriceOrPromoWords(text)?.let { return it }
        if (includeStandardExtras) {
            for ((regex, label) in EXTRA_STANDARD_FORBIDDEN_PATTERNS) {
                if (regex.containsMatchIn(text)) return label
            }
        }
        return null
    }

    private fun hasForbiddenCaptionWords(text: String): String? {
        hasForbiddenWords(text, includeStandardExtras = true)?.let { return it }
        for ((regex, label) in CAPTION_FORBIDDEN_PATTERNS) {
            if (regex.containsMatchIn(text)) return label
        }
        return null
    }

    private fun getVideoDurationSeconds(file: File): Double {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            val durMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            durMs / 1000.0
        } catch (_: Exception) {
            0.0
        } finally {
            try { retriever.release() } catch (_: Exception) {}
        }
    }

    fun processVideo(sourceVideo: File, listener: ProgressListener): AutoClipResult {
        val startTimeMs = System.currentTimeMillis()
        listener.onLog("================================================")
        listener.onLog("   FIHARECORD AUTOCLIP + SLSR TERMINAL LOG")
        listener.onLog("================================================")
        listener.onLog("[FILE] ${sourceVideo.name} (${String.format(Locale.US, "%.2f", sourceVideo.length() / (1024.0 * 1024.0))} MB)")

        val apiKeys = settingsRepo.getGroqApiKeys()
        require(apiKeys.isNotEmpty()) {
            "API Key Groq belum diisi di Pengaturan -> Spesial -> AutoClip"
        }
        val isSingleSuperHook = settingsRepo.isAutoClipSingleModeEnabled
        val cutMode = settingsRepo.autoClipCutMode
        val modeLabel = if (isSingleSuperHook) "Mode Tunggal (Super Hook + Price Shield)" else "Mode Standar (Multi-Klip + Price Shield)"
        listener.onLog("[INFO] $modeLabel")
        listener.onLog("[INFO] API Slot: ${apiKeys.size} key | Pemotongan: ${cutMode.label}")

        val workDir = File(context.cacheDir, "autoclip_work_${System.currentTimeMillis()}").apply { mkdirs() }
        try {
            val totalDur = getVideoDurationSeconds(sourceVideo)
            require(totalDur > 0.0) { "Durasi video tidak terbaca." }
            listener.onLog("[INFO] Durasi Video Mentah: ${String.format(Locale.US, "%.1f", totalDur)} detik")

            // STEP 1: Ekstrak Audio Track (.m4a stream copy)
            listener.onStepProgress(1, 5, "1/5 Audio", "Mengekstrak track audio...")
            listener.onLog("")
            listener.onLog("[1/5] Ekstrak Audio   [██░░░░░░░░] Mengekstrak track AAC...")
            val audioFile = File(workDir, "audio.m4a")
            extractAudioTrackNative(sourceVideo, audioFile)
            val audioKb = audioFile.length() / 1024
            listener.onLog("[1/5] Ekstrak Audio   [██████████] 100% OK (${audioKb} KB)")

            // STEP 2: Groq Whisper Large V3 Turbo
            listener.onStepProgress(2, 5, "2/5 Whisper", "Transkripsi Groq Whisper Turbo...")
            listener.onLog("")
            listener.onLog("[2/5] Groq Whisper    [███░░░░░░░] Mengunggah & transkripsi (whisper-large-v3-turbo)...")
            val segments = transcribeWithGroqWhisper(apiKeys, audioFile, listener)
            listener.onLog("[2/5] Groq Whisper    [██████████] 100% OK (${segments.size} segmen kalimat)")
            for (seg in segments.take(6)) {
                val bad = hasForbiddenWords(seg.text, includeStandardExtras = !isSingleSuperHook)
                val tag = if (bad != null) " [TERLARANG:$bad]" else ""
                listener.onLog(String.format(Locale.US, "   #%02d [%.1f-%.1fs]%s %s", seg.id, seg.start, seg.end, tag, seg.text))
            }
            if (segments.size > 6) {
                listener.onLog("   ... (+${segments.size - 6} segmen lainnya)")
            }

            // STEP 3: Groq Qwen AI Hook & Caption
            listener.onStepProgress(3, 5, "3/5 Qwen AI", "Memilih hook & menulis caption...")
            listener.onLog("")
            listener.onLog("[3/5] Groq Qwen AI    [████░░░░░░] Merancang hook & caption (${settingsRepo.autoClipQwenModel})...")
            val clips = selectClipsWithGroqQwen(apiKeys, segments, totalDur, isSingleSuperHook, listener)
            listener.onLog("[3/5] Groq Qwen AI    [██████████] 100% OK (${clips.size} klip terpilih)")
            for ((idx, c) in clips.withIndex()) {
                val cutsInfo = c.ranges.joinToString(" + ") {
                    String.format(Locale.US, "%.1f-%.1fs", it.start, it.end)
                }
                listener.onLog("   -> Klip ${idx + 1} (${c.duration}s | ${c.ranges.size} part: $cutsInfo)")
                listener.onLog("      Judul: ${c.title}")
                listener.onLog("      Hook : \"${c.hook.take(60)}...\"")
            }

            // STEP 4: Potong & Merge Klip sesuai Mode Pemotongan pilihan
            listener.onLog("")
            val cutFiles = mutableListOf<Pair<File, ValidatedClip>>()
            for ((idx, clip) in clips.withIndex()) {
                val clipNum = idx + 1
                listener.onStepProgress(4, 5, "4/5 Potong ($clipNum/${clips.size})", "Memotong klip $clipNum/${clips.size} (${cutMode.label})...")
                listener.onLog("[4/5] Potong Video    [██████░░░░] Memotong Klip $clipNum/${clips.size} (${cutMode.label})...")
                val cutMp4 = File(workDir, "cut_$clipNum.mp4")

                val adjustedRanges = if (cutMode == AutoClipCutMode.SMART_KEYFRAME) {
                    snapRangesToNearestSegmentPause(clip.ranges, segments)
                } else {
                    clip.ranges
                }

                if (cutMode == AutoClipCutMode.PRECISION_REENCODE) {
                    try {
                        HardwareExactVideoCutter.cutAndMergeExact(
                            sourceVideo = sourceVideo,
                            ranges = adjustedRanges,
                            outMp4 = cutMp4,
                            targetBitrateMbps = settingsRepo.videoBitrateMbps,
                            targetFps = settingsRepo.videoFps
                        )
                    } catch (reErr: Throwable) {
                        listener.onLog("  [WARN] Hardware re-encode fallback ke Stream Copy: ${reErr.message}")
                        cutAndMergeClipNative(sourceVideo, adjustedRanges, cutMp4, workDir, clipNum)
                    }
                } else {
                    cutAndMergeClipNative(sourceVideo, adjustedRanges, cutMp4, workDir, clipNum)
                }
                cutFiles.add(Pair(cutMp4, clip))
            }
            listener.onLog("[4/5] Potong Video    [██████████] 100% (${cutFiles.size} klip siap)")

            // STEP 5: Injeksi SLSR & Simpan ke Galeri + Copy Caption ke Gboard
            listener.onLog("")
            val savedUris = mutableListOf<Uri>()
            val savedNames = mutableListOf<String>()
            val useSlsr = settingsRepo.isAutoClipSlsrEnabled

            for ((idx, pair) in cutFiles.withIndex()) {
                val clipNum = idx + 1
                val (cutMp4, clipMeta) = pair
                listener.onStepProgress(
                    5,
                    5,
                    if (useSlsr) "5/5 SLSR ($clipNum/${cutFiles.size})" else "5/5 Simpan",
                    "Injeksi SLSR & simpan klip $clipNum/${cutFiles.size}..."
                )

                val finalBytes = if (useSlsr) {
                    try {
                        val patched = SlsrMp4Patcher.patchBytesSlsr(cutMp4.readBytes())
                        listener.onLog("[5/5] Injeksi SLSR    [████████░░] Klip $clipNum: Patch byte-level SLSR sukses!")
                        patched
                    } catch (slsrErr: Throwable) {
                        listener.onLog("[WARN] Klip $clipNum SLSR fallback ke normal: ${slsrErr.message}")
                        cutMp4.readBytes()
                    }
                } else {
                    cutMp4.readBytes()
                }

                val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
                val slug = sanitizeHookSlug(clipMeta.title)
                val outName = "VID_${stamp}_${slug}_$clipNum.mp4"

                val savedUri = saveBytesToGallery(finalBytes, outName)
                if (savedUri != null) {
                    savedUris.add(savedUri)
                    savedNames.add(outName)
                    val mbSize = String.format(Locale.US, "%.2f", finalBytes.size / (1024.0 * 1024.0))
                    listener.onLog("  [OK] Klip $clipNum: $outName ($mbSize MB)")
                    listener.onLog("       Caption: ${clipMeta.caption.replace("\n", " | ")}")
                }
            }

            if (settingsRepo.isAutoClipCopyCaptionEnabled) {
                copyCaptionsSequentiallyToClipboard(clips)
                listener.onLog("  [OK] ${clips.size} Caption tersalin berurutan ke Papan Klip Gboard!")
            }

            val elapsedSec = String.format(Locale.US, "%.1f", (System.currentTimeMillis() - startTimeMs) / 1000.0)
            listener.onLog("================================================")
            listener.onLog("SELESAI | Klip Jadi: ${savedUris.size} | Waktu Proses: $elapsedSec detik")
            listener.onLog("================================================")

            return AutoClipResult(
                savedUris = savedUris,
                savedNames = savedNames,
                clips = clips
            )
        } finally {
            try { workDir.deleteRecursively() } catch (_: Exception) {}
        }
    }

    /**
     * Ekstrak track audio AAC langsung ke container .m4a (Zero re-encoding, <0.5 detik)
     */
    private fun extractAudioTrackNative(sourceVideo: File, outAudioM4a: File) {
        val extractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        try {
            extractor.setDataSource(sourceVideo.absolutePath)
            var audioTrackIdx = -1
            var audioFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("audio/")) {
                    audioTrackIdx = i
                    audioFormat = fmt
                    break
                }
            }
            require(audioTrackIdx >= 0 && audioFormat != null) {
                "Video tidak memiliki track audio (Pastikan Pengaturan Audio bukan Mute)."
            }

            extractor.selectTrack(audioTrackIdx)
            muxer = MediaMuxer(outAudioM4a.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val dstTrack = muxer.addTrack(audioFormat)
            muxer.start()

            val buf = ByteBuffer.allocate(256 * 1024)
            val info = MediaCodec.BufferInfo()
            var lastPts = -1L
            while (true) {
                val sampleSize = extractor.readSampleData(buf, 0)
                if (sampleSize < 0) break
                var pts = extractor.sampleTime.coerceAtLeast(0L)
                if (pts <= lastPts) pts = lastPts + 1L
                lastPts = pts

                info.offset = 0
                info.size = sampleSize
                info.presentationTimeUs = pts
                info.flags = extractor.sampleFlags
                muxer.writeSampleData(dstTrack, buf, info)
                extractor.advance()
            }
            muxer.stop()
        } finally {
            try { extractor.release() } catch (_: Exception) {}
            try { muxer?.release() } catch (_: Exception) {}
        }
        require(outAudioM4a.exists() && outAudioM4a.length() > 0) {
            "Gagal mengekstrak audio dari video."
        }
    }

    /**
     * Eksekusi HTTP dengan Multi-Key Rolling otomatis jika limit/error (429, 401, 500, timeout, dll.)
     */
    private fun <T> executeWithRollingKeys(
        apiKeys: List<String>,
        listener: ProgressListener,
        onKeySwitch: (fromSlot: Int, toSlot: Int, reason: String) -> Unit,
        block: (apiKey: String, slotNum: Int) -> T
    ): T {
        val total = apiKeys.size
        val startIdx = settingsRepo.autoClipKeyIndex % total
        var lastError: Exception? = null

        for (attempt in 0 until total) {
            val curIdx = (startIdx + attempt) % total
            val key = apiKeys[curIdx]
            val slotNum = curIdx + 1
            try {
                val result = block(key, slotNum)
                settingsRepo.autoClipKeyIndex = curIdx
                return result
            } catch (e: Exception) {
                lastError = e
                val msg = (e.message ?: e.javaClass.simpleName)
                val lower = msg.lowercase()
                val isRollable = listOf(
                    "429", "rate_limit", "rate limit", "tokens per minute", "tpm",
                    "rpm", "quota", "401", "invalid_api_key", "organization_restricted",
                    "500", "502", "503", "timeout", "connection", "http", "400"
                ).any { it in lower }

                if (isRollable && (attempt + 1) < total) {
                    val nextIdx = (curIdx + 1) % total
                    onKeySwitch(slotNum, nextIdx + 1, msg.take(80))
                    continue
                }
                listener.onLog("  [ERROR Slot #$slotNum] $msg")
                throw e
            }
        }
        throw lastError ?: RuntimeException("Semua API Key Groq gagal.")
    }

    private fun transcribeWithGroqWhisper(
        apiKeys: List<String>,
        audioFile: File,
        listener: ProgressListener
    ): List<TranscriptSegment> {
        val audioBytes = audioFile.readBytes()
        val boundary = "FihaGroqBoundary${System.currentTimeMillis()}"

        val responseJson = executeWithRollingKeys(
            apiKeys = apiKeys,
            listener = listener,
            onKeySwitch = { from, to, reason ->
                listener.onLog("  [ROLLING KEY] Slot #$from error ($reason) -> pindah ke Slot #$to...")
                listener.onStepProgress(2, 5, "2/5 Key #$to", "Rolling Key #$from -> #$to...")
            }
        ) { apiKey, slotNum ->
            listener.onLog("  -> Menggunakan API Key Slot #$slotNum (...${apiKey.takeLast(4)})")
            val url = URL("https://api.groq.com/openai/v1/audio/transcriptions")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 30_000
                readTimeout = 90_000
                setRequestProperty("Authorization", "Bearer $apiKey")
                setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
            }

            DataOutputStream(conn.outputStream).use { out ->
                fun writeField(name: String, value: String) {
                    out.writeBytes("--$boundary\r\n")
                    out.writeBytes("Content-Disposition: form-data; name=\"$name\"\r\n\r\n")
                    out.writeBytes("$value\r\n")
                }

                writeField("model", "whisper-large-v3-turbo")
                writeField("language", "id")
                writeField("prompt", WHISPER_LIVE_FASHION_PROMPT)
                writeField("response_format", "verbose_json")
                writeField("timestamp_granularities[]", "segment")

                out.writeBytes("--$boundary\r\n")
                out.writeBytes("Content-Disposition: form-data; name=\"file\"; filename=\"audio.m4a\"\r\n")
                out.writeBytes("Content-Type: audio/m4a\r\n\r\n")
                out.write(audioBytes)
                out.writeBytes("\r\n")
                out.writeBytes("--$boundary--\r\n")
                out.flush()
            }

            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.let { BufferedReader(InputStreamReader(it)).use { r -> r.readText() } } ?: ""
            if (code !in 200..299) {
                throw RuntimeException("HTTP $code: $body")
            }
            JSONObject(body)
        }

        val rawSegments = responseJson.optJSONArray("segments") ?: JSONArray()
        val segments = mutableListOf<TranscriptSegment>()
        for (i in 0 until rawSegments.length()) {
            val seg = rawSegments.optJSONObject(i) ?: continue
            val st = seg.optDouble("start", 0.0)
            val en = seg.optDouble("end", 0.0)
            val txt = seg.optString("text", "").trim()
            if (txt.isNotEmpty() && en > st) {
                segments.add(
                    TranscriptSegment(
                        id = segments.size + 1,
                        start = (st * 1000.0).roundToInt() / 1000.0,
                        end = (en * 1000.0).roundToInt() / 1000.0,
                        text = txt
                    )
                )
            }
        }

        // Jika video pendek namun Whisper hanya mengembalikan root text tanpa array segments
        if (segments.isEmpty()) {
            val fullText = responseJson.optString("text", "").trim()
            val dur = responseJson.optDouble("duration", 15.0).coerceAtLeast(5.0)
            if (fullText.isNotEmpty()) {
                segments.add(TranscriptSegment(1, 0.0, dur, fullText))
            }
        }

        require(segments.isNotEmpty()) { "Whisper tidak menemukan ucapan suara di dalam audio rekaman." }
        return segments
    }

    private fun selectClipsWithGroqQwen(
        apiKeys: List<String>,
        segments: List<TranscriptSegment>,
        videoDur: Double,
        isSingleSuperHook: Boolean,
        listener: ProgressListener
    ): List<ValidatedClip> {
        val preferredModel = settingsRepo.autoClipQwenModel.ifBlank { SettingsRepository.DEFAULT_QWEN_MODEL }
        val fallbackModels = listOf(
            preferredModel,
            "qwen/qwen3-32b",
            "qwen-qwq-32b",
            "llama-3.3-70b-versatile"
        ).distinct()

        val transcriptTxt = segments.joinToString("\n") { s ->
            val bad = hasForbiddenWords(s.text, includeStandardExtras = !isSingleSuperHook)
            val tag = if (bad != null) " [TERLARANG:$bad]" else ""
            String.format(Locale.US, "[%d] [%.2f-%.2f]%s %s", s.id, s.start, s.end, tag, s.text)
        }

        val priceShieldRules = buildString {
            append("TUGAS DETEKSI HARGA KONTEKSTUAL (WAJIB):\n")
            append("- Hasil transkrip Whisper mungkin mengandung salah ketik (typo), misal 'be be' = BB, 'el de' = LD, 'tuju pulu' = 70, 'cepek' = 100rb, 'gocap' = 50rb.\n")
            append("- Perbaiki pemahaman maknanya, lalu periksa SETIAP segmen yang menyebut angka (digit maupun kata lisan tanpa 'ribu'/'rupiah'):\n")
            append("  * AMAN: Jika angka merujuk ke BB (berat badan), TB (tinggi badan), LD (lingkar dada), LP, PB, cm, kg, ukuran/size, atau nomor etalase (misal 'BB 70', 'tujuh puluh kilo', 'LD seratus sepuluh', 'etalase nomor dua').\n")
            append("  * BAHAYA HARGA: Jika angka merujuk ke HARGA, nominal uang, diskon, promo, cashback, voucher, tebus murah, atau penawaran biaya (meski TANPA kata 'ribu'/'rupiah', misal 'cuma tujuh puluh aja', 'dari sembilan puluh jadi enam lima', 'delapan lima udah dapet').\n")
            append("- Masukkan semua ID segmen BAHAYA HARGA dan segmen bertanda [TERLARANG] ke array JSON \"price_segment_ids\":[...], dan JANGAN PERNAH memasukkan ID tersebut ke dalam \"clips\"!\n\n")
        }

        val prompt = if (isSingleSuperHook) {
            buildString {
                append("Kamu adalah Editor Video TikTok Viral & Copywriter ahli retensi tinggi.\n")
                append("Dari transkrip video berdurasi ~${videoDur.roundToInt()} detik di bawah ini, rancang HANYA 1 KLIP KOMPILASI SUPER HOOK TERBAIK (total durasi gabungan 35 hingga 50 detik).\n\n")
                append(priceShieldRules)
                append("ATURAN MODE TUNGGAL (SUPER HOOK + PRICE SHIELD):\n")
                append("1. FOKUS UTAMA ADALAH HOOK PALING MELEDAK: Pilih 1 bagian awal (part pertama) yang kalimatnya paling bikin orang penasaran / berhenti scroll.\n")
                append("2. BEBAS POTONG-SAMBUNG (MULTI-PART): Kamu BISA menggabungkan 1 hingga 3 rentang segmen (`parts`) terbaik dari bagian mana pun di video untuk membuang jeda yang membosankan maupun membuang segmen BAHAYA HARGA (urutan waktu segmen harus maju).\n")
                append("3. JUDUL HOOK (title): Buat 2-4 kata singkat yang menggambarkan inti hook klip tersebut (tanpa tanda baca, untuk nama file).\n")
                append("4. CAPTION & HASHTAG (caption): Buat caption TikTok Affiliate yang menarik tanpa menyebut harga/promo/link/stok + baris baru berisi 5 hashtag relevan (termasuk #racuntiktok #ootdwanita #fyp).\n\n")
                append("Kembalikan HANYA JSON valid dengan format berikut:\n")
                append("{\"price_segment_ids\":[5,11],\"clips\":[{\"title\":\"Blouse Rayon Super Adem\",\"hook_quote\":\"kalimat hook pembuka\",\"caption\":\"Blouse Rayon Twill Premium! Bahan super adem, jatuh, dan nyaman dipakai harian maupun OOTD ✨ Langsung cek keranjang kuning ya!\\n#blouserayon #atasanwanita #racuntiktok #ootdwanita #fyp\",\"parts\":[{\"start_segment\":3,\"end_segment\":4},{\"start_segment\":6,\"end_segment\":10}]}]}\n\n")
                append("TRANSKRIP:\n$transcriptTxt")
            }
        } else {
            buildString {
                append("Kamu adalah Asisten Copywriter TikTok Affiliate khusus Fashion Wanita (gaya Racun TikTok) & editor video ahli retensi.\n")
                append("Dari transkrip video berdurasi ~${videoDur.roundToInt()} detik di bawah ini, pilih 4 KANDIDAT TITIK HOOK TERBAIK untuk dipotong menjadi blok video berdurasi 35 hingga 50 detik (urutkan dari yang hook-nya paling kuat).\n\n")
                append(priceShieldRules)
                append("ATURAN WAJIB:\n")
                append("1. POTONGAN UTUH MULUS: Setiap kandidat klip harus berupa 1 RENTANG SEGMEN BERURUTAN dimulai tepat dari kalimat HOOK TERKUAT agar orang berhenti scroll.\n")
                append("2. JUDUL HOOK (title): Buat 2-4 kata singkat yang menggambarkan inti hook klip tersebut (tanpa tanda baca, untuk nama file).\n")
                append("3. CAPTION & HASHTAG (caption): Gunakan FORMAT STANDAR ini:\n")
                append("   [Nama/Judul Produk Spesifik]! [Highlight Utama / Spesifikasi Bahan seperti Rayon Premium/Viscose Rajut/Twill/Cupro/Katun & Detail Desain Unik], [Karakter Look seperti Casual Chic/Elegant/Retro/Classy/Flowy], Nyaman Dipakai [Konteks Pemakaian / OOTD] ✨ Langsung cek keranjang kuning ya!\n")
                append("   [Baris baru berisi maksimal 5 hashtag]\n")
                append("   BATASAN WAJIB CAPTION & HASHTAG:\n")
                append("   - DILARANG menggunakan kata 'Rekomendasi' atau kata pembuka basa-basi di awal caption. Langsung mulai dengan Nama/Judul Produk!\n")
                append("   - Total hashtag MAKSIMAL 5 buah tanpa spasi, WAJIB ada 1 hashtag spesifik nama/tipe pakaian (misal #onesetrayon, #blousewanita) serta wajib ada #racuntiktok dan #ootdwanita.\n")
                append("   - LARANGAN KERAS DI CAPTION: Dilarang menyebut kata 'link', 'tautan', 'bio', 'stok tinggal...', 'stok terbatas', 'barang ready', 'ready stock', 'PO/pre-order', harga/nominal, diskon, promo, cashback, voucher, atau lokasi pengiriman.\n")
                append("4. DURASI: Total durasi tiap klip di kisaran ${MIN_CLIP_SEC.roundToInt()} hingga ${MAX_CLIP_SEC.roundToInt()} detik.\n")
                append("5. LARANGAN MUTLAK VIDEO: JANGAN PERNAH memilih segmen di \"price_segment_ids\", yang ditandai [TERLARANG], atau yang menyebut: harga/nominal rupiah, diskon, promo, cashback, voucher, sale, atau lokasi/kota asal pengiriman.\n")
                append("6. Pastikan 2 kandidat teratas tidak menggunakan nomor segmen yang sama.\n\n")
                append("Kembalikan HANYA JSON valid dengan format berikut:\n")
                append("{\"price_segment_ids\":[5],\"clips\":[{\"title\":\"Blouse Rayon Twill Adem\",\"hook_quote\":\"kalimat hook\",\"caption\":\"Blouse Rayon Twill Premium! Bahan super adem, jatuh, dan anti kusut dengan detail kerah lipat manis, tampilan Casual Chic dan Flowy, Nyaman Dipakai ngantor maupun hangout OOTD ✨ Langsung cek keranjang kuning ya!\\n#blouserayon #atasanwanita #racuntiktok #ootdwanita #fyp\",\"parts\":[{\"start_segment\":2,\"end_segment\":4}]}]}\n\n")
                append("TRANSKRIP:\n$transcriptTxt")
            }
        }

        var rawClipsJson = JSONArray()
        val aiPriceIds = mutableSetOf<Int>()
        for (candidateModel in fallbackModels) {
            try {
                val reqJson = JSONObject().apply {
                    put("model", candidateModel)
                    put("temperature", 0.2)
                    put("max_completion_tokens", 4096)
                    put("response_format", JSONObject().put("type", "json_object"))
                    val msgs = JSONArray()
                        .put(JSONObject().put("role", "system").put("content", "Kembalikan hanya JSON valid tanpa markdown atau penjelasan tambahan."))
                        .put(JSONObject().put("role", "user").put("content", prompt))
                    put("messages", msgs)
                }

                val parsedObj = executeWithRollingKeys(
                    apiKeys = apiKeys,
                    listener = listener,
                    onKeySwitch = { from, to, reason ->
                        listener.onLog("  [ROLLING KEY] Slot #$from ($reason) -> pindah ke Slot #$to...")
                        listener.onStepProgress(3, 5, "3/5 Key #$to", "Rolling Key #$from -> #$to...")
                    }
                ) { apiKey, _ ->
                    val url = URL("https://api.groq.com/openai/v1/chat/completions")
                    val conn = (url.openConnection() as HttpURLConnection).apply {
                        requestMethod = "POST"
                        doOutput = true
                        connectTimeout = 25_000
                        readTimeout = 60_000
                        setRequestProperty("Authorization", "Bearer $apiKey")
                        setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    }
                    conn.outputStream.use { it.write(reqJson.toString().toByteArray(Charsets.UTF_8)) }

                    val code = conn.responseCode
                    val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                    val body = stream?.let { BufferedReader(InputStreamReader(it)).use { r -> r.readText() } } ?: ""
                    if (code !in 200..299) {
                        throw RuntimeException("HTTP $code: $body")
                    }

                    val rootResp = JSONObject(body)
                    var content = rootResp.getJSONArray("choices")
                        .getJSONObject(0)
                        .getJSONObject("message")
                        .optString("content", "{}")
                        .trim()

                    // Bersihkan tag <think>...</think> jika model Qwen mengeluarkannya
                    content = content.replace(Regex("<think>[\\s\\S]*?</think>", RegexOption.IGNORE_CASE), "").trim()
                    if (content.startsWith("```")) {
                        content = content.replace(Regex("^```(?:json)?\\s*", RegexOption.IGNORE_CASE), "")
                            .replace(Regex("\\s*```$"), "")
                    }
                    JSONObject(content)
                }

                val clipsArr = parsedObj.optJSONArray("clips") ?: JSONArray()
                val priceArr = parsedObj.optJSONArray("price_segment_ids")
                if (priceArr != null) {
                    for (i in 0 until priceArr.length()) {
                        val id = priceArr.optInt(i, -1)
                        if (id > 0) aiPriceIds.add(id)
                    }
                }
                rawClipsJson = clipsArr
                if (rawClipsJson.length() > 0) {
                    listener.onLog("  -> Model LLM aktif: $candidateModel (${rawClipsJson.length()} kandidat hook, ${aiPriceIds.size} segmen harga ditandai)")
                    break
                }
            } catch (e: Exception) {
                listener.onLog("  [INFO] Model $candidateModel tidak tersedia (${e.message?.take(60)}), mencoba fallback...")
            }
        }

        // Gabungkan deteksi Lapis 1 (Regex Konteks) + Lapis 2 (Qwen Semantic Price Audit)
        val blockedSegmentIds = mutableSetOf<Int>()
        blockedSegmentIds.addAll(aiPriceIds)
        for (seg in segments) {
            if (hasForbiddenWords(seg.text, includeStandardExtras = !isSingleSuperHook) != null) {
                blockedSegmentIds.add(seg.id)
            }
        }
        if (blockedSegmentIds.isNotEmpty()) {
            listener.onLog("  [PRICE SHIELD] Memblokir ${blockedSegmentIds.size} segmen harga/terlarang (ID: ${blockedSegmentIds.sorted().joinToString(",")}) + margin ${PRICE_SAFETY_MARGIN_SEC}s")
        }

        if (isSingleSuperHook) {
            return buildSingleSuperHookClip(segments, rawClipsJson, blockedSegmentIds, listener)
        }
        return buildValidatedClipsFromSegments(segments, rawClipsJson, blockedSegmentIds, listener)
    }

    /**
     * Mode Tunggal (Super Hook + Price Shield):
     * - Output HANYA 1 Klip.
     * - Mendukung multi-part (potong-gabung beberapa bagian hook & highlight terbaik dari Qwen).
     * - Segmen harga/terlarang dipotong paksa (excised) dengan margin keamanan 0.25 detik!
     */
    private fun buildSingleSuperHookClip(
        segments: List<TranscriptSegment>,
        rawClips: JSONArray,
        blockedSegmentIds: Set<Int>,
        listener: ProgressListener
    ): List<ValidatedClip> {
        val byId = segments.associateBy { it.id }
        val minId = byId.keys.minOrNull() ?: 1
        val maxId = byId.keys.maxOrNull() ?: 1

        val chosenRaw = if (rawClips.length() > 0) rawClips.optJSONObject(0) else null
        val rawParts = chosenRaw?.optJSONArray("parts")
        val ranges = mutableListOf<TimeRange>()
        var totalDur = 0.0
        var firstSid = -1

        fun appendSafeSegmentRange(sId: Int, eId: Int) {
            var curSt: Double? = null
            var curEn: Double? = null
            var curStartSid = -1
            for (sid in sId..eId) {
                val seg = byId[sid] ?: continue
                if (sid in blockedSegmentIds) {
                    if (curSt != null && curEn != null) {
                        val safeEn = (curEn - PRICE_SAFETY_MARGIN_SEC).coerceAtLeast(curSt)
                        if (safeEn > curSt + 0.8) {
                            ranges.add(TimeRange(curSt, safeEn))
                            totalDur += (safeEn - curSt)
                            if (firstSid < 0) firstSid = curStartSid
                        }
                    }
                    curSt = null
                    curEn = null
                    curStartSid = -1
                    continue
                }
                val prevBlocked = (sid - 1) in blockedSegmentIds
                val segStart = if (prevBlocked) (seg.start + PRICE_SAFETY_MARGIN_SEC).coerceAtMost(seg.end) else seg.start
                if (seg.end <= segStart + 0.3) continue

                if (curSt == null) {
                    curSt = segStart
                    curEn = seg.end
                    curStartSid = sid
                } else {
                    curEn = seg.end
                }
            }
            if (curSt != null && curEn != null) {
                val nextBlocked = (eId + 1) in blockedSegmentIds
                val safeEn = if (nextBlocked) (curEn - PRICE_SAFETY_MARGIN_SEC).coerceAtLeast(curSt) else curEn
                if (safeEn > curSt + 0.8) {
                    ranges.add(TimeRange(curSt, safeEn))
                    totalDur += (safeEn - curSt)
                    if (firstSid < 0) firstSid = curStartSid
                }
            }
        }

        if (rawParts != null && rawParts.length() > 0) {
            var lastEndSid = 0
            for (i in 0 until rawParts.length()) {
                val p = rawParts.optJSONObject(i) ?: continue
                val sId = p.optInt("start_segment", -1).coerceIn(minId, maxId).coerceAtLeast(lastEndSid + 1)
                val eId = p.optInt("end_segment", sId).coerceIn(sId, maxId)
                if (sId <= maxId) {
                    appendSafeSegmentRange(sId, eId)
                    lastEndSid = eId
                }
                if (totalDur >= MAX_CLIP_SEC) break
            }
        }

        // Jika total durasi dari parts Qwen masih terlalu pendek (< 25 detik), tambah segmen aman berikutnya
        if (totalDur < 25.0 && segments.isNotEmpty()) {
            val lastTime = ranges.lastOrNull()?.end ?: 0.0
            for (seg in segments) {
                if (seg.id in blockedSegmentIds) continue
                if (seg.start >= lastTime && totalDur < 40.0) {
                    val prevBlocked = (seg.id - 1) in blockedSegmentIds
                    val nextBlocked = (seg.id + 1) in blockedSegmentIds
                    val sSt = if (prevBlocked) (seg.start + PRICE_SAFETY_MARGIN_SEC).coerceAtMost(seg.end) else seg.start
                    val sEn = if (nextBlocked) (seg.end - PRICE_SAFETY_MARGIN_SEC).coerceAtLeast(sSt) else seg.end
                    if (sEn <= sSt + 0.5) continue

                    if (firstSid < 0) firstSid = seg.id
                    if (ranges.isNotEmpty() && !prevBlocked && (sSt - ranges.last().end) <= 1.2) {
                        val prev = ranges.removeAt(ranges.lastIndex)
                        totalDur -= (prev.end - prev.start)
                        ranges.add(TimeRange(prev.start, sEn))
                        totalDur += (sEn - prev.start)
                    } else {
                        ranges.add(TimeRange(sSt, sEn))
                        totalDur += (sEn - sSt)
                    }
                }
            }
        }

        if (ranges.isEmpty()) {
            val cleanSegs = segments.filter { it.id !in blockedSegmentIds }
            require(cleanSegs.isNotEmpty()) {
                "Seluruh segmen video mengandung penyebutan harga/kata terlarang."
            }
            for (seg in cleanSegs) {
                if (totalDur >= 45.0) break
                if (firstSid < 0) firstSid = seg.id
                if (ranges.isNotEmpty() && (seg.start - ranges.last().end) <= 1.2) {
                    val prev = ranges.removeAt(ranges.lastIndex)
                    totalDur -= (prev.end - prev.start)
                    ranges.add(TimeRange(prev.start, seg.end))
                    totalDur += (seg.end - prev.start)
                } else {
                    ranges.add(TimeRange(seg.start, seg.end))
                    totalDur += (seg.end - seg.start)
                }
            }
        }

        if (firstSid < 0) firstSid = minId
        val firstSegTxt = byId[firstSid]?.text?.trim() ?: segments.first().text.trim()
        val fallbackTitle = firstSegTxt.split(Regex("\\s+")).take(4).joinToString(" ").ifBlank { "Super Hook Clip" }
        val titleClean = chosenRaw?.optString("title", "")?.trim()?.ifBlank { fallbackTitle } ?: fallbackTitle
        val hookQ = chosenRaw?.optString("hook_quote", "")?.trim()?.ifBlank { firstSegTxt } ?: firstSegTxt
        var rawCap = chosenRaw?.optString("caption", "")?.trim() ?: ""

        if (rawCap.isBlank() || hasForbiddenCaptionWords(rawCap) != null) {
            var slugTag = "#" + titleClean.lowercase().replace(Regex("[^a-z0-9]"), "")
            if (slugTag.length < 4) slugTag = "#fashionwanita"
            rawCap = "$titleClean! Bahan adem, jatuh, dan nyaman dipakai seharian dengan tampilan Casual Chic dan Flowy, " +
                    "Nyaman Dipakai harian maupun OOTD ✨ Langsung cek keranjang kuning ya!\n" +
                    "$slugTag #racuntiktok #ootdwanita #outfitwanita #fyp"
        }

        listener.onLog("  [SINGLE MODE] 1 Klip Super Hook (${ranges.size} part aman, total ${String.format(Locale.US, "%.1f", totalDur)}d)")
        return listOf(
            ValidatedClip(
                title = titleClean,
                hook = hookQ,
                caption = rawCap,
                duration = (totalDur * 100.0).roundToInt() / 100.0,
                ranges = ranges
            )
        )
    }

    /**
     * Smart Keyframe Pause Snapper:
     * Menggeser sedikit titik mulai/akhir ke jeda antar-kalimat Whisper terdekat
     * agar pemotongan lebih natural di jeda napas.
     */
    private fun snapRangesToNearestSegmentPause(
        ranges: List<TimeRange>,
        segments: List<TranscriptSegment>
    ): List<TimeRange> {
        if (segments.isEmpty()) return ranges
        return ranges.map { r ->
            val nearestStartSeg = segments.minByOrNull { kotlin.math.abs(it.start - r.start) }
            val nearestEndSeg = segments.minByOrNull { kotlin.math.abs(it.end - r.end) }
            val snappedStart = if (nearestStartSeg != null && kotlin.math.abs(nearestStartSeg.start - r.start) <= 0.8) {
                (nearestStartSeg.start - 0.08).coerceAtLeast(0.0)
            } else r.start
            val snappedEnd = if (nearestEndSeg != null && kotlin.math.abs(nearestEndSeg.end - r.end) <= 0.8) {
                (nearestEndSeg.end + 0.08).coerceAtLeast(snappedStart + 1.0)
            } else r.end
            TimeRange(snappedStart, snappedEnd)
        }
    }

    private data class CandidateBlock(
        val startSid: Int,
        val endSid: Int,
        val duration: Double,
        val ranges: List<TimeRange>,
        val score: Int,
        val meta: JSONObject?
    )

    private fun buildValidatedClipsFromSegments(
        segments: List<TranscriptSegment>,
        rawClips: JSONArray,
        blockedSegmentIds: Set<Int>,
        listener: ProgressListener
    ): List<ValidatedClip> {
        val byId = segments.associateBy { it.id }
        val maxId = byId.keys.maxOrNull() ?: return emptyList()

        val qwenMetaBySid = linkedMapOf<Int, Pair<Int, JSONObject>>()
        for (rankIdx in 0 until rawClips.length()) {
            val rawClip = rawClips.optJSONObject(rankIdx) ?: continue
            val parts = rawClip.optJSONArray("parts")
            if (parts != null && parts.length() > 0) {
                val startSeg = parts.optJSONObject(0)?.optInt("start_segment", -1) ?: -1
                if (startSeg > 0) {
                    qwenMetaBySid[startSeg] = Pair(rankIdx, rawClip)
                }
            }
        }

        fun getMetaForSids(sidsList: List<Int>): Pair<Int, JSONObject?> {
            for (sid in sidsList) {
                qwenMetaBySid[sid]?.let { return Pair(it.first, it.second) }
            }
            return Pair(99, null)
        }

        fun buildCandidateFromSid(startSid: Int, targetMax: Double): CandidateBlock? {
            if (startSid in blockedSegmentIds || byId[startSid] == null) return null

            val ranges = mutableListOf<TimeRange>()
            val usedSids = mutableListOf<Int>()
            var totalD = 0.0
            var curSt: Double? = null
            var curEn: Double? = null
            var curChunkSids = mutableListOf<Int>()

            for (sid in startSid..maxId) {
                val seg = byId[sid] ?: continue
                if (sid in blockedSegmentIds) {
                    if (curSt != null && curEn != null) {
                        val safeEn = (curEn - PRICE_SAFETY_MARGIN_SEC).coerceAtLeast(curSt)
                        if ((safeEn - curSt) >= MIN_SUB_PART_SEC) {
                            ranges.add(TimeRange(curSt, safeEn))
                            usedSids.addAll(curChunkSids)
                            totalD += (safeEn - curSt)
                        }
                    }
                    curSt = null
                    curEn = null
                    curChunkSids = mutableListOf()
                    if (ranges.size >= 3 || totalD >= 34.0) break
                    continue
                }

                val prevBlocked = (sid - 1) in blockedSegmentIds
                val sSt = if (prevBlocked) (seg.start + PRICE_SAFETY_MARGIN_SEC).coerceAtMost(seg.end) else seg.start
                val sEn = seg.end
                if (sEn <= sSt + 0.3) continue

                if (curSt == null) {
                    curSt = sSt
                    curEn = sEn
                    curChunkSids = mutableListOf(sid)
                } else {
                    if (totalD + (sEn - curSt) > targetMax) break
                    curEn = sEn
                    curChunkSids.add(sid)
                }
            }

            if (curSt != null && curEn != null && ranges.size < 3) {
                val lastSid = curChunkSids.lastOrNull() ?: maxId
                val nextBlocked = (lastSid + 1) in blockedSegmentIds
                val safeEn = if (nextBlocked) (curEn - PRICE_SAFETY_MARGIN_SEC).coerceAtLeast(curSt) else curEn
                if ((safeEn - curSt) >= MIN_SUB_PART_SEC) {
                    ranges.add(TimeRange(curSt, safeEn))
                    usedSids.addAll(curChunkSids)
                    totalD += (safeEn - curSt)
                }
            }

            if (totalD >= MIN_TOTAL_CLIP_SEC && usedSids.isNotEmpty()) {
                val (rankI, meta) = getMetaForSids(usedSids)
                val baseScore = if (rankI < 99) 100 - (rankI * 10) else 50
                val concatPenalty = (ranges.size - 1) * 8
                return CandidateBlock(
                    startSid = usedSids.first(),
                    endSid = usedSids.last(),
                    duration = totalD,
                    ranges = ranges,
                    score = baseScore - concatPenalty,
                    meta = meta
                )
            }
            return null
        }

        val candidateClips = mutableListOf<CandidateBlock>()
        val allStartSids = (qwenMetaBySid.keys + byId.keys.sorted()).distinct()
        for (sId in allStartSids) {
            for (capLen in listOf(38.0, MAX_CLIP_SEC)) {
                buildCandidateFromSid(sId, capLen)?.let { candidateClips.add(it) }
            }
        }

        // Jika durasi rekaman di bawah 28 detik (misal video tes singkat), tetap buat 1 klip fallback dari segmen bersih
        if (candidateClips.isEmpty()) {
            listener.onLog("  [INFO] Durasi bersih < 28d, mengaktifkan mode Fallback 1 Klip...")
            val cleanSegs = segments.filter { it.id !in blockedSegmentIds }
            if (cleanSegs.isNotEmpty()) {
                val st = cleanSegs.first().start
                val en = cleanSegs.last().end.coerceAtLeast(st + 1.0)
                val firstMeta = if (rawClips.length() > 0) rawClips.optJSONObject(0) else null
                candidateClips.add(
                    CandidateBlock(
                        startSid = cleanSegs.first().id,
                        endSid = cleanSegs.last().id,
                        duration = en - st,
                        ranges = listOf(TimeRange(st, en)),
                        score = 50,
                        meta = firstMeta
                    )
                )
            }
        }

        var bestPair = listOf<CandidateBlock>()
        var bestPairScore = -1

        for ((i, c1) in candidateClips.withIndex()) {
            if (c1.score > bestPairScore) {
                bestPairScore = c1.score
                bestPair = listOf(c1)
            }
            for ((j, c2) in candidateClips.withIndex()) {
                if (i == j) continue
                if (c1.endSid < c2.startSid || c2.endSid < c1.startSid) {
                    val pairScore = c1.score + c2.score + (min(c1.duration, 42.0) + min(c2.duration, 42.0)).toInt()
                    if (pairScore > bestPairScore) {
                        bestPairScore = pairScore
                        bestPair = listOf(c1, c2).sortedByDescending { it.score }
                    }
                }
            }
        }

        require(bestPair.isNotEmpty()) {
            "Tidak ada segmen bersih tanpa kata terlarang yang bisa dipotong."
        }

        val validated = mutableListOf<ValidatedClip>()
        for ((idxB, blk) in bestPair.withIndex()) {
            val rawClip = blk.meta ?: (if (idxB < rawClips.length()) rawClips.optJSONObject(idxB) else null)
            val firstSegTxt = byId[blk.startSid]?.text?.trim() ?: "Outfit Pilihan"
            val fallbackTitle = firstSegTxt.split(Regex("\\s+")).take(4).joinToString(" ").ifBlank { "Outfit Pilihan ${idxB + 1}" }
            val titleClean = rawClip?.optString("title", "")?.trim()?.ifBlank { fallbackTitle } ?: fallbackTitle
            val hookQ = rawClip?.optString("hook_quote", "")?.trim()?.ifBlank { firstSegTxt } ?: firstSegTxt
            var rawCap = rawClip?.optString("caption", "")?.trim() ?: ""

            if (rawCap.isBlank() || hasForbiddenCaptionWords(rawCap) != null) {
                var slugTag = "#" + titleClean.lowercase().replace(Regex("[^a-z0-9]"), "")
                if (slugTag.length < 4) slugTag = "#fashionwanita"
                rawCap = "$titleClean! Bahan adem, jatuh, dan nyaman dipakai seharian dengan tampilan Casual Chic dan Flowy, " +
                        "Nyaman Dipakai harian maupun OOTD ✨ Langsung cek keranjang kuning ya!\n" +
                        "$slugTag #racuntiktok #ootdwanita #outfitwanita #fyp"
            }

            validated.add(
                ValidatedClip(
                    title = titleClean,
                    hook = hookQ,
                    caption = rawCap,
                    duration = (blk.duration * 100.0).roundToInt() / 100.0,
                    ranges = blk.ranges
                )
            )
        }
        return validated
    }

    private fun cutAndMergeClipNative(
        sourceVideo: File,
        ranges: List<TimeRange>,
        outMp4: File,
        workDir: File,
        clipIdx: Int
    ) {
        val muxer = MediaMuxer(outMp4.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(sourceVideo.absolutePath)
            var videoTrack = -1
            var audioTrack = -1
            var muxVideoTrack = -1
            var muxAudioTrack = -1

            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("video/") && videoTrack < 0) {
                    videoTrack = i
                    muxVideoTrack = muxer.addTrack(fmt)
                } else if (mime.startsWith("audio/") && audioTrack < 0) {
                    audioTrack = i
                    muxAudioTrack = muxer.addTrack(fmt)
                }
            }
            require(videoTrack >= 0) { "Track video tidak ditemukan saat memotong klip $clipIdx." }

            muxer.start()
            val buf = ByteBuffer.allocate(1024 * 1024)
            val info = MediaCodec.BufferInfo()

            var timelineOffsetUs = 0L
            var lastWrittenVideoPts = -1L
            var lastWrittenAudioPts = -1L

            for (range in ranges) {
                val targetStartUs = (range.start * 1_000_000.0).toLong().coerceAtLeast(0L)
                val targetEndUs = (range.end * 1_000_000.0).toLong().coerceAtLeast(targetStartUs + 500_000L)

                for (i in 0 until extractor.trackCount) extractor.unselectTrack(i)
                extractor.selectTrack(videoTrack)
                extractor.seekTo(targetStartUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                val kfStartUs = extractor.sampleTime.coerceAtLeast(0L)

                var maxVideoPtsInPart = kfStartUs
                while (true) {
                    val sampleTime = extractor.sampleTime
                    if (sampleTime < 0L || sampleTime > targetEndUs) break
                    val size = extractor.readSampleData(buf, 0)
                    if (size < 0) break

                    var outPts = timelineOffsetUs + (sampleTime - kfStartUs).coerceAtLeast(0L)
                    if (outPts <= lastWrittenVideoPts) outPts = lastWrittenVideoPts + 1L
                    lastWrittenVideoPts = outPts
                    if (sampleTime > maxVideoPtsInPart) maxVideoPtsInPart = sampleTime

                    info.offset = 0
                    info.size = size
                    info.presentationTimeUs = outPts
                    info.flags = extractor.sampleFlags
                    muxer.writeSampleData(muxVideoTrack, buf, info)
                    extractor.advance()
                }

                if (audioTrack >= 0 && muxAudioTrack >= 0) {
                    for (i in 0 until extractor.trackCount) extractor.unselectTrack(i)
                    extractor.selectTrack(audioTrack)
                    extractor.seekTo(kfStartUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)

                    while (true) {
                        val sampleTime = extractor.sampleTime
                        if (sampleTime < 0L || sampleTime > targetEndUs) break
                        val size = extractor.readSampleData(buf, 0)
                        if (size < 0) break

                        if (sampleTime >= kfStartUs) {
                            var outPts = timelineOffsetUs + (sampleTime - kfStartUs).coerceAtLeast(0L)
                            if (outPts <= lastWrittenAudioPts) outPts = lastWrittenAudioPts + 1L
                            lastWrittenAudioPts = outPts

                            info.offset = 0
                            info.size = size
                            info.presentationTimeUs = outPts
                            info.flags = extractor.sampleFlags
                            muxer.writeSampleData(muxAudioTrack, buf, info)
                        }
                        extractor.advance()
                    }
                }

                val partDurationUs = (maxVideoPtsInPart - kfStartUs).coerceAtLeast(33_333L)
                timelineOffsetUs += partDurationUs + 33_333L
            }

            muxer.stop()
        } finally {
            try { extractor.release() } catch (_: Exception) {}
            try { muxer.release() } catch (_: Exception) {}
        }

        require(outMp4.exists() && outMp4.length() > 0) {
            "Gagal memotong klip $clipIdx."
        }
    }

    private fun sanitizeHookSlug(text: String, maxWords: Int = 4): String {
        val cleaned = text.replace(Regex("[^A-Za-z0-9\\s]"), " ")
        val words = cleaned.split(Regex("\\s+"))
            .filter { it.length > 1 }
            .take(maxWords)
            .map { it.lowercase().replaceFirstChar { c -> c.uppercase() } }
        val slug = words.joinToString("")
        return if (slug.isNotEmpty()) slug.take(32) else "Clip"
    }

    private fun saveBytesToGallery(bytes: ByteArray, fileName: String): Uri? {
        val relativeFolder = settingsRepo.storageSubfolder.ifBlank {
            Environment.DIRECTORY_DCIM + "/FihaRecord"
        }
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, relativeFolder)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
        }

        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: return null
        return try {
            resolver.openOutputStream(uri)?.use { out ->
                out.write(bytes)
                out.flush()
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                values.clear()
                values.put(MediaStore.Video.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            }
            if (settingsRepo.isAutoTrashEnabled) {
                val expireAt = System.currentTimeMillis() + settingsRepo.getTrashRetentionMillis()
                settingsRepo.scheduleFileForAutoTrash(uri.toString(), expireAt)
            }
            uri
        } catch (_: Exception) {
            null
        }
    }

    private fun copyCaptionsSequentiallyToClipboard(clips: List<ValidatedClip>) {
        if (clips.isEmpty()) return
        val mainHandler = Handler(Looper.getMainLooper())
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return

        for (revIdx in clips.indices.reversed()) {
            val caption = clips[revIdx].caption
            if (caption.isNotBlank()) {
                val latch = java.util.concurrent.CountDownLatch(1)
                mainHandler.post {
                    try {
                        val clipData = ClipData.newPlainText("FihaRecord Caption ${revIdx + 1}", caption)
                        clipboard.setPrimaryClip(clipData)
                    } catch (_: Exception) {}
                    latch.countDown()
                }
                try { latch.await() } catch (_: Exception) {}
                if (revIdx > 0) {
                    try { Thread.sleep(800) } catch (_: Exception) {}
                }
            }
        }
    }
}
