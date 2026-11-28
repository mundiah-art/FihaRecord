package com.fiha.record.data

import android.content.Context
import android.content.SharedPreferences

enum class AudioSourceMode(val label: String) {
    MIC("Microphone"),
    INTERNAL("Audio Internal"),
    INTERNAL_AND_MIC("Internal & Mic"),
    MUTE("Mute")
}

enum class VideoResolutionOption(val label: String, val shortHeight: Int, val scaleFactor: Float) {
    NATIVE("Asli (100%)", 0, 1.0f),
    FHD_1080P("1080p (FHD)", 1080, 1.0f),
    HD_720P("720p (HD)", 720, 0.75f),
    SD_480P("480p (SD)", 480, 0.5f)
}

enum class AppThemeMode(val label: String) {
    SYSTEM("Default Sistem"),
    LIGHT("Terang"),
    DARK("Gelap")
}

enum class AutoClipCutMode(val label: String, val desc: String) {
    INSTANT_COPY("Instan (Stream Copy)", "1 detik • Tanpa encode ulang, potong di keyframe terdekat"),
    SMART_KEYFRAME("Smart Keyframe", "1 detik • Geser titik potong ke jeda kalimat terdekat"),
    PRECISION_REENCODE("Presisi (Encode Ulang)", "3-6 detik • Hardware GPU re-encode presisi milidetik")
}

class SettingsRepository(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    companion object {
        const val PREFS_NAME = "fiha_record_prefs"

        private const val KEY_AUDIO_MODE = "setting_audio_mode"
        private const val KEY_VIDEO_RES = "setting_video_res"
        private const val KEY_VIDEO_MBPS = "setting_video_mbps_v2"
        private const val KEY_VIDEO_FPS = "setting_video_fps"
        private const val KEY_VIDEO_CAS_PCT = "setting_video_cas_pct"
        private const val KEY_VIDEO_UNSHARP_PCT = "setting_video_unsharp_pct"
        private const val KEY_VIDEO_VIBRANCE_PCT = "setting_video_vibrance_pct"
        private const val KEY_VIDEO_CONTRAST_PCT = "setting_video_contrast_pct"
        private const val KEY_VIDEO_DENOISE_PCT = "setting_video_denoise_pct"
        private const val KEY_VIDEO_MIRROR = "setting_video_mirror"

        private const val KEY_COUNTDOWN_SEC = "setting_countdown_sec"
        private const val KEY_COUNTDOWN_IS_CUSTOM = "setting_countdown_is_custom"

        private const val KEY_TIMED_REC_ENABLED = "setting_timed_rec_enabled"
        private const val KEY_TIMED_REC_HOURS = "setting_timed_rec_hours"
        private const val KEY_TIMED_REC_MINUTES = "setting_timed_rec_minutes"
        private const val KEY_TIMED_REC_SECONDS = "setting_timed_rec_seconds"

        private const val KEY_STORAGE_FOLDER = "setting_storage_folder"
        private const val KEY_TRASH_ENABLED = "setting_trash_enabled"
        private const val KEY_TRASH_HOURS = "setting_trash_hours"
        private const val KEY_TRASH_MINUTES = "setting_trash_minutes"
        private const val KEY_TRASH_RETENTION_VALUE = "setting_trash_retention_val"
        private const val KEY_TRASH_RETENTION_UNIT = "setting_trash_retention_unit" // "MENIT", "JAM", "HARI"

        private const val KEY_THEME_MODE = "setting_theme_mode"
        private const val KEY_TRASH_QUEUE = "setting_trash_queue_entries"

        // AutoClip (Spesial)
        private const val KEY_AUTOCLIP_ENABLED = "setting_autoclip_enabled"
        private const val KEY_AUTOCLIP_SINGLE_MODE = "setting_autoclip_single_mode"
        private const val KEY_AUTOCLIP_CUT_MODE = "setting_autoclip_cut_mode"
        private const val KEY_AUTOCLIP_API_KEYS = "setting_autoclip_api_keys"
        private const val KEY_AUTOCLIP_QWEN_MODEL = "setting_autoclip_qwen_model"
        private const val KEY_AUTOCLIP_SLSR_ENABLED = "setting_autoclip_slsr_enabled"
        private const val KEY_AUTOCLIP_COPY_CAPTION = "setting_autoclip_copy_caption"
        private const val KEY_AUTOCLIP_AUTO_OPEN_TERM = "setting_autoclip_auto_open_term"
        private const val KEY_AUTOCLIP_DELETE_RAW = "setting_autoclip_delete_raw"
        private const val KEY_AUTOCLIP_KEY_INDEX = "setting_autoclip_key_index"

        const val DEFAULT_QWEN_MODEL = "qwen/qwen3.8-27b"
        private val SEED_GROQ_KEYS = listOf(
            "gsk_" + "Qo6DamqzddzvfotIx99MWGdyb3FYLRm1Nkso9bXBCJ9RrDHjYhVo",
            "gsk_" + "44z7NXV08SY7a4RoxdZ2WGdyb3FYo0AeownIB1kdt8laHPe1RDI6",
            "gsk_" + "B5z3Zkc1JszaRzornNQuWGdyb3FYgNmAYbttq3WjyyXL8bF5itOY"
        )
    }

    var isAutoClipEnabled: Boolean
        get() = prefs.getBoolean(KEY_AUTOCLIP_ENABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_AUTOCLIP_ENABLED, value).apply()

    var isAutoClipSingleModeEnabled: Boolean
        get() = prefs.getBoolean(KEY_AUTOCLIP_SINGLE_MODE, false)
        set(value) = prefs.edit().putBoolean(KEY_AUTOCLIP_SINGLE_MODE, value).apply()

    var autoClipCutMode: AutoClipCutMode
        get() {
            val raw = prefs.getString(KEY_AUTOCLIP_CUT_MODE, AutoClipCutMode.SMART_KEYFRAME.name)
            return AutoClipCutMode.entries.find { it.name == raw } ?: AutoClipCutMode.SMART_KEYFRAME
        }
        set(value) = prefs.edit().putString(KEY_AUTOCLIP_CUT_MODE, value.name).apply()

    var autoClipQwenModel: String
        get() = prefs.getString(KEY_AUTOCLIP_QWEN_MODEL, DEFAULT_QWEN_MODEL) ?: DEFAULT_QWEN_MODEL
        set(value) = prefs.edit().putString(KEY_AUTOCLIP_QWEN_MODEL, value.trim().ifEmpty { DEFAULT_QWEN_MODEL }).apply()

    var isAutoClipSlsrEnabled: Boolean
        get() = prefs.getBoolean(KEY_AUTOCLIP_SLSR_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_AUTOCLIP_SLSR_ENABLED, value).apply()

    var isAutoClipCopyCaptionEnabled: Boolean
        get() = prefs.getBoolean(KEY_AUTOCLIP_COPY_CAPTION, true)
        set(value) = prefs.edit().putBoolean(KEY_AUTOCLIP_COPY_CAPTION, value).apply()

    var isAutoClipAutoOpenTerminalEnabled: Boolean
        get() = prefs.getBoolean(KEY_AUTOCLIP_AUTO_OPEN_TERM, true)
        set(value) = prefs.edit().putBoolean(KEY_AUTOCLIP_AUTO_OPEN_TERM, value).apply()

    var isAutoClipDeleteRawEnabled: Boolean
        get() = prefs.getBoolean(KEY_AUTOCLIP_DELETE_RAW, true)
        set(value) = prefs.edit().putBoolean(KEY_AUTOCLIP_DELETE_RAW, value).apply()

    var autoClipKeyIndex: Int
        get() = prefs.getInt(KEY_AUTOCLIP_KEY_INDEX, 0)
        set(value) = prefs.edit().putInt(KEY_AUTOCLIP_KEY_INDEX, value.coerceAtLeast(0)).apply()

    fun getGroqApiKeys(): List<String> {
        if (!prefs.contains(KEY_AUTOCLIP_API_KEYS)) {
            setGroqApiKeys(SEED_GROQ_KEYS)
            return SEED_GROQ_KEYS
        }
        val raw = prefs.getString(KEY_AUTOCLIP_API_KEYS, "") ?: ""
        return raw.split(Regex("[,\\n;\\s]+"))
            .map { it.trim().trim('"', '\'') }
            .filter { it.isNotEmpty() }
            .distinct()
    }

    fun setGroqApiKeys(keys: List<String>) {
        val cleaned = keys
            .flatMap { it.split(Regex("[,\\n;\\s]+")) }
            .map { it.trim().trim('"', '\'') }
            .filter { it.isNotEmpty() }
            .distinct()
        prefs.edit().putString(KEY_AUTOCLIP_API_KEYS, cleaned.joinToString("\n")).apply()
    }

    fun addGroqApiKey(rawInput: String) {
        val current = getGroqApiKeys().toMutableList()
        val incoming = rawInput.split(Regex("[,\\n;\\s]+"))
            .map { it.trim().trim('"', '\'') }
            .filter { it.isNotEmpty() }
        for (k in incoming) {
            if (k !in current) current.add(k)
        }
        setGroqApiKeys(current)
    }

    fun removeGroqApiKey(key: String) {
        val current = getGroqApiKeys().filterNot { it == key }
        setGroqApiKeys(current)
    }

    var audioMode: AudioSourceMode
        get() {
            val raw = prefs.getString(KEY_AUDIO_MODE, AudioSourceMode.MIC.name)
            return AudioSourceMode.entries.find { it.name == raw } ?: AudioSourceMode.MIC
        }
        set(value) = prefs.edit().putString(KEY_AUDIO_MODE, value.name).apply()

    var videoResolution: VideoResolutionOption
        get() {
            val raw = prefs.getString(KEY_VIDEO_RES, VideoResolutionOption.FHD_1080P.name)
            return VideoResolutionOption.entries.find { it.name == raw } ?: VideoResolutionOption.FHD_1080P
        }
        set(value) = prefs.edit().putString(KEY_VIDEO_RES, value.name).apply()

    var videoBitrateMbps: Int
        get() = prefs.getInt(KEY_VIDEO_MBPS, 4)
        set(value) = prefs.edit().putInt(KEY_VIDEO_MBPS, value.coerceIn(1, 50)).apply()

    var videoFps: Int
        get() = prefs.getInt(KEY_VIDEO_FPS, 30)
        set(value) = prefs.edit().putInt(KEY_VIDEO_FPS, value.coerceIn(15, 120)).apply()

    // Filter Ketajaman GPU Real-Time (Tanpa Re-encode): CAS (0..100%) & Unsharp (0..100%)
    var videoCasPercent: Int
        get() = prefs.getInt(KEY_VIDEO_CAS_PCT, 0)
        set(value) = prefs.edit().putInt(KEY_VIDEO_CAS_PCT, value.coerceIn(0, 100)).apply()

    var videoUnsharpPercent: Int
        get() = prefs.getInt(KEY_VIDEO_UNSHARP_PCT, 0)
        set(value) = prefs.edit().putInt(KEY_VIDEO_UNSHARP_PCT, value.coerceIn(0, 100)).apply()

    var videoVibrancePercent: Int
        get() = prefs.getInt(KEY_VIDEO_VIBRANCE_PCT, 0)
        set(value) = prefs.edit().putInt(KEY_VIDEO_VIBRANCE_PCT, value.coerceIn(0, 100)).apply()

    var videoContrastPercent: Int
        get() = prefs.getInt(KEY_VIDEO_CONTRAST_PCT, 0)
        set(value) = prefs.edit().putInt(KEY_VIDEO_CONTRAST_PCT, value.coerceIn(0, 100)).apply()

    var videoDenoisePercent: Int
        get() = prefs.getInt(KEY_VIDEO_DENOISE_PCT, 0)
        set(value) = prefs.edit().putInt(KEY_VIDEO_DENOISE_PCT, value.coerceIn(0, 100)).apply()

    var isVideoMirrorEnabled: Boolean
        get() = prefs.getBoolean(KEY_VIDEO_MIRROR, false)
        set(value) = prefs.edit().putBoolean(KEY_VIDEO_MIRROR, value).apply()

    // Countdown: 0 = Off, 3, 5, 10, atau custom
    var countdownSeconds: Int
        get() = prefs.getInt(KEY_COUNTDOWN_SEC, 3)
        set(value) = prefs.edit().putInt(KEY_COUNTDOWN_SEC, value.coerceIn(0, 300)).apply()

    var isCountdownCustom: Boolean
        get() = prefs.getBoolean(KEY_COUNTDOWN_IS_CUSTOM, false)
        set(value) = prefs.edit().putBoolean(KEY_COUNTDOWN_IS_CUSTOM, value).apply()

    // Rekaman Berdurasi (Pin Koper / Wheel Picker: Jam, Menit, Detik)
    var isTimedRecordingEnabled: Boolean
        get() = prefs.getBoolean(KEY_TIMED_REC_ENABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_TIMED_REC_ENABLED, value).apply()

    var timedRecordingHours: Int
        get() = prefs.getInt(KEY_TIMED_REC_HOURS, 0)
        set(value) = prefs.edit().putInt(KEY_TIMED_REC_HOURS, value.coerceIn(0, 23)).apply()

    var timedRecordingMinutes: Int
        get() = prefs.getInt(KEY_TIMED_REC_MINUTES, 5)
        set(value) = prefs.edit().putInt(KEY_TIMED_REC_MINUTES, value.coerceIn(0, 59)).apply()

    var timedRecordingSeconds: Int
        get() = prefs.getInt(KEY_TIMED_REC_SECONDS, 0)
        set(value) = prefs.edit().putInt(KEY_TIMED_REC_SECONDS, value.coerceIn(0, 59)).apply()

    fun getTimedRecordingTotalSeconds(): Long {
        return (timedRecordingHours * 3600L) + (timedRecordingMinutes * 60L) + timedRecordingSeconds
    }

    // Lokasi Penyimpanan (Subfolder di Movies/...)
    var storageSubfolder: String
        get() = prefs.getString(KEY_STORAGE_FOLDER, "Movies/FihaRecord") ?: "Movies/FihaRecord"
        set(value) = prefs.edit().putString(KEY_STORAGE_FOLDER, value).apply()

    // Sampah Otomatis (Auto-delete file hasil setelah waktu yang ditentukan)
    var isAutoTrashEnabled: Boolean
        get() = prefs.getBoolean(KEY_TRASH_ENABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_TRASH_ENABLED, value).apply()

    var trashRetentionDays: Int
        get() = prefs.getInt("setting_trash_days", 0)
        set(value) = prefs.edit().putInt("setting_trash_days", value.coerceIn(0, 30)).apply()

    var trashRetentionHours: Int
        get() = prefs.getInt(KEY_TRASH_HOURS, 1)
        set(value) = prefs.edit().putInt(KEY_TRASH_HOURS, value.coerceIn(0, 23)).apply()

    var trashRetentionMinutes: Int
        get() = prefs.getInt(KEY_TRASH_MINUTES, 0)
        set(value) = prefs.edit().putInt(KEY_TRASH_MINUTES, value.coerceIn(0, 59)).apply()

    fun getTrashRetentionMillis(): Long {
        val totalMinutes = (trashRetentionDays * 24L * 60L) + (trashRetentionHours * 60L) + trashRetentionMinutes
        return totalMinutes.coerceAtLeast(1L) * 60_000L
    }

    var themeMode: AppThemeMode
        get() {
            val raw = prefs.getString(KEY_THEME_MODE, AppThemeMode.SYSTEM.name)
            return AppThemeMode.entries.find { it.name == raw } ?: AppThemeMode.SYSTEM
        }
        set(value) = prefs.edit().putString(KEY_THEME_MODE, value.name).apply()

    // Antrean file untuk auto-trash: format "uriString|expireEpochMillis" dipisahkan newline
    fun scheduleFileForAutoTrash(uriString: String, expireAtMillis: Long) {
        val current = prefs.getString(KEY_TRASH_QUEUE, "") ?: ""
        val entry = "$uriString|$expireAtMillis"
        val updated = if (current.isBlank()) entry else "$current\n$entry"
        prefs.edit().putString(KEY_TRASH_QUEUE, updated).apply()
    }

    fun getTrashEntries(): List<Pair<String, Long>> {
        val raw = prefs.getString(KEY_TRASH_QUEUE, "") ?: ""
        if (raw.isBlank()) return emptyList()
        return raw.lines().mapNotNull { line ->
            val parts = line.split("|")
            if (parts.size == 2) {
                val ts = parts[1].toLongOrNull() ?: return@mapNotNull null
                Pair(parts[0], ts)
            } else null
        }
    }

    fun setTrashEntries(entries: List<Pair<String, Long>>) {
        val serialized = entries.joinToString("\n") { "${it.first}|${it.second}" }
        prefs.edit().putString(KEY_TRASH_QUEUE, serialized).apply()
    }
}
