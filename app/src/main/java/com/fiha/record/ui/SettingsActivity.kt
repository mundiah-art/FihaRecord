package com.fiha.record.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.fiha.record.data.*
import kotlinx.coroutines.launch

class SettingsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val repo = SettingsRepository(this)
        setContent {
            var themeMode by remember { mutableStateOf(repo.themeMode) }
            val systemDark = isSystemInDarkTheme()
            val useDark = when (themeMode) {
                AppThemeMode.SYSTEM -> systemDark
                AppThemeMode.DARK -> true
                AppThemeMode.LIGHT -> false
            }

            val colorScheme = if (useDark) {
                darkColorScheme(
                    primary = Color(0xFF38BDF8),
                    secondary = Color(0xFFA855F7),
                    tertiary = Color(0xFFF43F5E),
                    background = Color(0xFF090C14),
                    surface = Color(0xFF121723),
                    surfaceVariant = Color(0xFF1C2334),
                    onBackground = Color(0xFFF1F5F9),
                    onSurface = Color(0xFFF1F5F9),
                    onSurfaceVariant = Color(0xFF94A3B8)
                )
            } else {
                lightColorScheme(
                    primary = Color(0xFF2563EB),
                    secondary = Color(0xFF7C3AED),
                    tertiary = Color(0xFFE11D48),
                    background = Color(0xFFF4F6FB),
                    surface = Color(0xFFFFFFFF),
                    surfaceVariant = Color(0xFFE8EEF7),
                    onBackground = Color(0xFF0F172A),
                    onSurface = Color(0xFF0F172A),
                    onSurfaceVariant = Color(0xFF64748B)
                )
            }

            MaterialTheme(colorScheme = colorScheme) {
                SettingsScreen(
                    repo = repo,
                    currentTheme = themeMode,
                    onThemeChanged = {
                        themeMode = it
                        repo.themeMode = it
                    },
                    onBack = { finish() }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    repo: SettingsRepository,
    currentTheme: AppThemeMode,
    onThemeChanged: (AppThemeMode) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current

    // States
    var audioMode by remember { mutableStateOf(repo.audioMode) }
    var videoRes by remember { mutableStateOf(repo.videoResolution) }
    var videoMbps by remember { mutableIntStateOf(repo.videoBitrateMbps) }
    var videoFps by remember { mutableIntStateOf(repo.videoFps) }
    var isVideoExpanded by remember { mutableStateOf(false) }

    var countdownSec by remember { mutableIntStateOf(repo.countdownSeconds) }
    var isCountdownCustom by remember { mutableStateOf(repo.isCountdownCustom) }
    var showCustomCountdownDialog by remember { mutableStateOf(false) }

    var timedEnabled by remember { mutableStateOf(repo.isTimedRecordingEnabled) }
    var timedHours by remember { mutableIntStateOf(repo.timedRecordingHours) }
    var timedMinutes by remember { mutableIntStateOf(repo.timedRecordingMinutes) }
    var timedSeconds by remember { mutableIntStateOf(repo.timedRecordingSeconds) }

    var storageFolder by remember { mutableStateOf(repo.storageSubfolder) }
    var showStorageDialog by remember { mutableStateOf(false) }

    var trashEnabled by remember { mutableStateOf(repo.isAutoTrashEnabled) }
    var trashDays by remember { mutableIntStateOf(repo.trashRetentionDays) }
    var trashHours by remember { mutableIntStateOf(repo.trashRetentionHours) }
    var trashMinutes by remember { mutableIntStateOf(repo.trashRetentionMinutes) }

    // States AutoClip (Spesial)
    var autoClipEnabled by remember { mutableStateOf(repo.isAutoClipEnabled) }
    var autoClipKeys by remember { mutableStateOf(repo.getGroqApiKeys()) }
    var autoClipQwenModel by remember { mutableStateOf(repo.autoClipQwenModel) }
    var autoClipSlsr by remember { mutableStateOf(repo.isAutoClipSlsrEnabled) }
    var autoClipCopyCaption by remember { mutableStateOf(repo.isAutoClipCopyCaptionEnabled) }
    var autoClipAutoOpenTerm by remember { mutableStateOf(repo.isAutoClipAutoOpenTerminalEnabled) }
    var showApiKeyDialog by remember { mutableStateOf(false) }
    var showQwenModelDialog by remember { mutableStateOf(false) }

    // Audio permission launcher
    val audioPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ -> }

    fun selectAudioMode(mode: AudioSourceMode) {
        audioMode = mode
        repo.audioMode = mode
        if (mode == AudioSourceMode.MIC || mode == AudioSourceMode.INTERNAL_AND_MIC) {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED
            ) {
                audioPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        // Custom Studio Brand Badge (matching new Adaptive Icon)
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .shadow(6.dp, RoundedCornerShape(12.dp))
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    Brush.linearGradient(
                                        listOf(
                                            Color(0xFF1E1B4B),
                                            Color(0xFF3B0764),
                                            Color(0xFF0F172A)
                                        )
                                    )
                                )
                                .border(
                                    width = 1.2.dp,
                                    brush = Brush.linearGradient(
                                        listOf(Color(0xFF38BDF8), Color(0xFFA855F7), Color(0xFFF43F5E))
                                    ),
                                    shape = RoundedCornerShape(12.dp)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .border(1.5.dp, Color.White.copy(alpha = 0.9f), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(12.dp)
                                        .clip(CircleShape)
                                        .background(
                                            Brush.linearGradient(
                                                listOf(Color(0xFFFF5E7E), Color(0xFFE11D48))
                                            )
                                        )
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "FihaRecord",
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Surface(
                                    color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.18f),
                                    shape = RoundedCornerShape(6.dp)
                                ) {
                                    Text(
                                        text = "STUDIO",
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        letterSpacing = 0.8.sp,
                                        color = MaterialTheme.colorScheme.secondary,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Text(
                                text = "Screen Cropper • AI AutoClip • SLSR",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                actions = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "Tutup"
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            // ==================== HERO STATUS DASHBOARD BANNER ====================
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .shadow(8.dp, RoundedCornerShape(22.dp))
                    .border(
                        width = 1.dp,
                        brush = Brush.horizontalGradient(
                            listOf(
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.5f),
                                MaterialTheme.colorScheme.secondary.copy(alpha = 0.5f),
                                MaterialTheme.colorScheme.tertiary.copy(alpha = 0.4f)
                            )
                        ),
                        shape = RoundedCornerShape(22.dp)
                    ),
                shape = RoundedCornerShape(22.dp),
                color = Color.Transparent
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                                    MaterialTheme.colorScheme.secondary.copy(alpha = 0.16f),
                                    MaterialTheme.colorScheme.surface
                                )
                            )
                        )
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Konfigurasi Aktif",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "${videoRes.label.substringBefore(" ")} • ${videoMbps}Mbps • ${videoFps}FPS",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Audio: ${audioMode.label}  |  AutoClip: ${if (autoClipEnabled) "ON (${autoClipKeys.size} Key)" else "OFF"}",
                            fontSize = 11.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(
                                Brush.linearGradient(
                                    listOf(
                                        MaterialTheme.colorScheme.primary,
                                        MaterialTheme.colorScheme.secondary
                                    )
                                )
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (autoClipEnabled) Icons.Outlined.AutoAwesome else Icons.Outlined.Videocam,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
            // ==================== KATEGORI 1: VIDEO ====================
            SettingsCategoryCard(title = "Video") {
                // - Pengaturan Audio
                SettingSectionHeader(
                    icon = Icons.Outlined.GraphicEq,
                    title = "Pengaturan Audio",
                    subtitle = audioMode.label
                )

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val audioItems = listOf(
                        Triple(AudioSourceMode.MIC, Icons.Outlined.Mic, "Microphone"),
                        Triple(AudioSourceMode.INTERNAL, Icons.Outlined.Speaker, "Internal"),
                        Triple(AudioSourceMode.INTERNAL_AND_MIC, Icons.Outlined.SettingsVoice, "Int + Mic"),
                        Triple(AudioSourceMode.MUTE, Icons.Outlined.VolumeOff, "Mute")
                    )

                    audioItems.forEach { (mode, icon, label) ->
                        val isSelected = audioMode == mode
                        val scale by animateFloatAsState(
                            targetValue = if (isSelected) 1.03f else 1f,
                            animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
                            label = "audioScale"
                        )
                        val bgColor by animateColorAsState(
                            targetValue = if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                            else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                            label = "audioBg"
                        )
                        val borderColor by animateColorAsState(
                            targetValue = if (isSelected) MaterialTheme.colorScheme.primary
                            else Color.Transparent,
                            label = "audioBorder"
                        )
                        val contentColor by animateColorAsState(
                            targetValue = if (isSelected) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            label = "audioContent"
                        )

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .scale(scale)
                                .clip(RoundedCornerShape(14.dp))
                                .background(bgColor)
                                .border(1.5.dp, borderColor, RoundedCornerShape(14.dp))
                                .clickable { selectAudioMode(mode) }
                                .padding(vertical = 12.dp, horizontal = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = label,
                                tint = contentColor,
                                modifier = Modifier.size(22.dp)
                            )
                            Text(
                                text = label,
                                fontSize = 11.sp,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                color = contentColor,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant
                )

                // - Pengaturan Video (Expandable)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { isVideoExpanded = !isVideoExpanded }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MinimalSettingIcon(Icons.Outlined.Tune)
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Pengaturan Video",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "${videoRes.label} • $videoMbps Mbps • $videoFps FPS",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Icon(
                        imageVector = if (isVideoExpanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                        contentDescription = "Expand",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                AnimatedVisibility(
                    visible = isVideoExpanded,
                    enter = expandVertically(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 12.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        // Resolusi
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "Resolusi Video",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                VideoResolutionOption.entries.forEach { res ->
                                    val selected = videoRes == res
                                    PillOptionChip(
                                        text = res.label.substringBefore(" "),
                                        selected = selected,
                                        modifier = Modifier.weight(1f),
                                        onClick = {
                                            videoRes = res
                                            repo.videoResolution = res
                                        }
                                    )
                                }
                            }
                        }

                        // Kualitas (Mbps)
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "Kualitas Bitrate (Mbps)",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            val mbpsOptions = listOf(4, 6, 8, 12, 16, 24)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                mbpsOptions.forEach { mbps ->
                                    PillOptionChip(
                                        text = "${mbps}M",
                                        selected = videoMbps == mbps,
                                        modifier = Modifier.weight(1f),
                                        onClick = {
                                            videoMbps = mbps
                                            repo.videoBitrateMbps = mbps
                                        }
                                    )
                                }
                            }
                        }

                        // Frame Rate (FPS)
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "Frame Rate (FPS)",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            val fpsOptions = listOf(24, 30, 48, 60)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                fpsOptions.forEach { fps ->
                                    PillOptionChip(
                                        text = "$fps FPS",
                                        selected = videoFps == fps,
                                        modifier = Modifier.weight(1f),
                                        onClick = {
                                            videoFps = fps
                                            repo.videoFps = fps
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // ==================== KATEGORI 2: KONTROL ====================
            SettingsCategoryCard(title = "Kontrol") {
                // - Hitung Mundur
                val countdownLabel = if (countdownSec == 0) "Off (Langsung Rekam)" else "$countdownSec Detik"
                SettingSectionHeader(
                    icon = Icons.Outlined.Timer,
                    title = "Hitung Mundur",
                    subtitle = countdownLabel
                )

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val presets = listOf(
                        Pair("Off", 0),
                        Pair("3s", 3),
                        Pair("5s", 5),
                        Pair("10s", 10)
                    )
                    presets.forEach { (label, sec) ->
                        val isSelected = !isCountdownCustom && countdownSec == sec
                        PillOptionChip(
                            text = label,
                            selected = isSelected,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                isCountdownCustom = false
                                countdownSec = sec
                                repo.isCountdownCustom = false
                                repo.countdownSeconds = sec
                            }
                        )
                    }

                    PillOptionChip(
                        text = if (isCountdownCustom) "${countdownSec}s" else "Custom",
                        selected = isCountdownCustom,
                        modifier = Modifier.weight(1.2f),
                        onClick = { showCustomCountdownDialog = true }
                    )
                }

                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant
                )

                // - Rekaman Berdurasi (Pin Koper / Suitcase Lock Wheel)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MinimalSettingIcon(Icons.Outlined.av_timer())
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Rekaman Berdurasi",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        val durSummary = if (timedEnabled) {
                            String.format("Otomatis berhenti: %02d:%02d:%02d", timedHours, timedMinutes, timedSeconds)
                        } else {
                            "Nonaktif (Rekam tanpa batas waktu)"
                        }
                        Text(
                            text = durSummary,
                            fontSize = 12.sp,
                            color = if (timedEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = timedEnabled,
                        onCheckedChange = {
                            timedEnabled = it
                            repo.isTimedRecordingEnabled = it
                        }
                    )
                }

                AnimatedVisibility(
                    visible = timedEnabled,
                    enter = expandVertically(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        SuitcaseLockWheelContainer(
                            columns = listOf(
                                WheelColumnData(
                                    label = "JAM",
                                    range = 0..23,
                                    selectedValue = timedHours,
                                    onValueChanged = {
                                        timedHours = it
                                        repo.timedRecordingHours = it
                                    }
                                ),
                                WheelColumnData(
                                    label = "MENIT",
                                    range = 0..59,
                                    selectedValue = timedMinutes,
                                    onValueChanged = {
                                        timedMinutes = it
                                        repo.timedRecordingMinutes = it
                                    }
                                ),
                                WheelColumnData(
                                    label = "DETIK",
                                    range = 0..59,
                                    selectedValue = timedSeconds,
                                    onValueChanged = {
                                        timedSeconds = it
                                        repo.timedRecordingSeconds = it
                                    }
                                )
                            )
                        )
                    }
                }
            }

            // ==================== KATEGORI 3: SPESIAL ====================
            SettingsCategoryCard(title = "Spesial") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MinimalSettingIcon(
                        icon = Icons.Outlined.AutoAwesome,
                        tint = MaterialTheme.colorScheme.secondary
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "AutoClip AI + SLSR",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Surface(
                                color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.2f),
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text(
                                    text = "GROQ",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Text(
                            text = if (autoClipEnabled) {
                                "Aktif • Otomatis potong hook & injeksi SLSR selesai rekam"
                            } else {
                                "Potong otomatis pakai Whisper Turbo + Qwen + TikTok SLSR"
                            },
                            fontSize = 12.sp,
                            color = if (autoClipEnabled) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = autoClipEnabled,
                        onCheckedChange = {
                            autoClipEnabled = it
                            repo.isAutoClipEnabled = it
                        }
                    )
                }

                AnimatedVisibility(
                    visible = autoClipEnabled,
                    enter = expandVertically(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 12.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // - Multi API Key Groq (Rolling Key)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(MaterialTheme.colorScheme.surface)
                                .clickable { showApiKeyDialog = true }
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Key,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Multi API Key Groq (Rolling)",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = if (autoClipKeys.isEmpty()) {
                                        "Belum ada API Key (Ketuk untuk tambah)"
                                    } else {
                                        "${autoClipKeys.size} Slot API Key aktif • Otomatis rolling saat limit"
                                    },
                                    fontSize = 11.sp,
                                    color = if (autoClipKeys.isEmpty()) Color(0xFFE53935) else MaterialTheme.colorScheme.primary
                                )
                            }
                            Icon(
                                imageVector = Icons.Outlined.ChevronRight,
                                contentDescription = "Kelola Key",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        // - Model LLM Qwen & Transkrip Whisper
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(MaterialTheme.colorScheme.surface)
                                .clickable { showQwenModelDialog = true }
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Memory,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Engine AI (Whisper + Qwen)",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "whisper-large-v3-turbo • $autoClipQwenModel",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Icon(
                                imageVector = Icons.Outlined.Edit,
                                contentDescription = "Ubah Model",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                        }

                        // - Toggle Injeksi TikTok SLSR & Copy Caption Gboard
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            PillOptionChip(
                                text = if (autoClipSlsr) "SLSR: ON" else "SLSR: OFF",
                                selected = autoClipSlsr,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    autoClipSlsr = !autoClipSlsr
                                    repo.isAutoClipSlsrEnabled = autoClipSlsr
                                }
                            )
                            PillOptionChip(
                                text = if (autoClipCopyCaption) "Auto-Copy Caption: ON" else "Auto-Copy Caption: OFF",
                                selected = autoClipCopyCaption,
                                modifier = Modifier.weight(1.3f),
                                onClick = {
                                    autoClipCopyCaption = !autoClipCopyCaption
                                    repo.isAutoClipCopyCaptionEnabled = autoClipCopyCaption
                                }
                            )
                        }

                        // - Toggle Auto-Open Floating Terminal Log selesai rekam
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(MaterialTheme.colorScheme.surface)
                                .clickable {
                                    autoClipAutoOpenTerm = !autoClipAutoOpenTerm
                                    repo.isAutoClipAutoOpenTerminalEnabled = autoClipAutoOpenTerm
                                }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Terminal,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Auto-Open Log Terminal",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Buka jendela log otomatis saat selesai rekam (bisa di-minimize)",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = autoClipAutoOpenTerm,
                                onCheckedChange = {
                                    autoClipAutoOpenTerm = it
                                    repo.isAutoClipAutoOpenTerminalEnabled = it
                                }
                            )
                        }
                    }
                }
            }

            // ==================== KATEGORI 4: LAINNYA ====================
            SettingsCategoryCard(title = "Lainnya") {
                // - Lokasi Penyimpanan
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { showStorageDialog = true }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MinimalSettingIcon(Icons.Outlined.Folder)
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Lokasi Penyimpanan",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "/Internal Storage/$storageFolder",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Icon(
                        imageVector = Icons.Outlined.ChevronRight,
                        contentDescription = "Ubah",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant
                )

                // - Sampah (Auto-delete file hasil setelah waktu terpilih)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MinimalSettingIcon(Icons.Outlined.DeleteSweep)
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Sampah Otomatis",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        val trashDesc = if (trashEnabled) {
                            "Hapus rekaman otomatis setelah ${trashDays}h ${trashHours}j ${trashMinutes}m"
                        } else {
                            "Simpan file permanen (Tidak dihapus otomatis)"
                        }
                        Text(
                            text = trashDesc,
                            fontSize = 12.sp,
                            color = if (trashEnabled) Color(0xFFE53935) else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = trashEnabled,
                        onCheckedChange = {
                            trashEnabled = it
                            repo.isAutoTrashEnabled = it
                        }
                    )
                }

                AnimatedVisibility(
                    visible = trashEnabled,
                    enter = expandVertically(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        SuitcaseLockWheelContainer(
                            columns = listOf(
                                WheelColumnData(
                                    label = "HARI",
                                    range = 0..30,
                                    selectedValue = trashDays,
                                    onValueChanged = {
                                        trashDays = it
                                        repo.trashRetentionDays = it
                                    }
                                ),
                                WheelColumnData(
                                    label = "JAM",
                                    range = 0..23,
                                    selectedValue = trashHours,
                                    onValueChanged = {
                                        trashHours = it
                                        repo.trashRetentionHours = it
                                    }
                                ),
                                WheelColumnData(
                                    label = "MENIT",
                                    range = 0..59,
                                    selectedValue = trashMinutes,
                                    onValueChanged = {
                                        trashMinutes = it
                                        repo.trashRetentionMinutes = it
                                    }
                                )
                            )
                        )
                    }
                }

                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant
                )

                // - Tema
                SettingSectionHeader(
                    icon = Icons.Outlined.Palette,
                    title = "Tema Aplikasi",
                    subtitle = currentTheme.label
                )

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val themeItems = listOf(
                        Triple(AppThemeMode.SYSTEM, Icons.Outlined.SettingsBrightness, "Default Sistem"),
                        Triple(AppThemeMode.LIGHT, Icons.Outlined.LightMode, "Terang"),
                        Triple(AppThemeMode.DARK, Icons.Outlined.DarkMode, "Gelap")
                    )
                    themeItems.forEach { (mode, icon, label) ->
                        val selected = currentTheme == mode
                        val bg by animateColorAsState(
                            targetValue = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                            else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                            label = "themeBg"
                        )
                        val borderCol by animateColorAsState(
                            targetValue = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
                            label = "themeBorder"
                        )
                        val fg by animateColorAsState(
                            targetValue = if (selected) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            label = "themeFg"
                        )

                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(bg)
                                .border(1.5.dp, borderCol, RoundedCornerShape(12.dp))
                                .clickable { onThemeChanged(mode) }
                                .padding(vertical = 10.dp, horizontal = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = label,
                                tint = fg,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = label,
                                fontSize = 11.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                color = fg,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }

    // Dialog Custom Hitung Mundur
    if (showCustomCountdownDialog) {
        var customInput by remember { mutableStateOf(countdownSec.coerceAtLeast(1).toString()) }
        AlertDialog(
            onDismissRequest = { showCustomCountdownDialog = false },
            title = { Text("Hitung Mundur Custom", fontSize = 17.sp, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Masukkan waktu hitung mundur (1 - 120 detik):",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = customInput,
                        onValueChange = { str -> customInput = str.filter { it.isDigit() }.take(3) },
                        singleLine = true,
                        suffix = { Text("detik") }
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val parsed = (customInput.toIntOrNull() ?: 5).coerceIn(1, 120)
                        countdownSec = parsed
                        isCountdownCustom = true
                        repo.countdownSeconds = parsed
                        repo.isCountdownCustom = true
                        showCustomCountdownDialog = false
                    }
                ) {
                    Text("Simpan")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCustomCountdownDialog = false }) {
                    Text("Batal")
                }
            }
        )
    }

    // Dialog Lokasi Penyimpanan
    if (showStorageDialog) {
        val folderOptions = listOf(
            "Movies/FihaRecord",
            "DCIM/FihaRecord",
            "Movies/ScreenRecordings"
        )
        AlertDialog(
            onDismissRequest = { showStorageDialog = false },
            title = { Text("Pilih Lokasi Penyimpanan", fontSize = 17.sp, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    folderOptions.forEach { folder ->
                        val selected = storageFolder == folder
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)
                                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                                )
                                .clickable {
                                    storageFolder = folder
                                    repo.storageSubfolder = folder
                                    showStorageDialog = false
                                }
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Folder,
                                contentDescription = null,
                                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = "/Internal Storage/$folder",
                                fontSize = 13.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showStorageDialog = false }) {
                    Text("Tutup")
                }
            }
        )
    }

    // Dialog Multi API Key Groq (Rolling Key Manager)
    if (showApiKeyDialog) {
        var newKeyInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showApiKeyDialog = false },
            title = {
                Text("Multi API Key Groq (Rolling)", fontSize = 17.sp, fontWeight = FontWeight.Bold)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Jika salah satu API Key terkena limit/error, AutoClip otomatis berpindah (rolling) ke slot berikutnya.",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (autoClipKeys.isEmpty()) {
                        Text(
                            text = "Belum ada API Key tersimpan.",
                            fontSize = 12.sp,
                            color = Color(0xFFE53935),
                            fontWeight = FontWeight.SemiBold
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            autoClipKeys.forEachIndexed { idx, key ->
                                val masked = if (key.length >= 12) {
                                    "${key.take(7)}...${key.takeLast(4)}"
                                } else {
                                    key
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Slot #${idx + 1}",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = masked,
                                        fontSize = 12.sp,
                                        modifier = Modifier.weight(1f),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    IconButton(
                                        onClick = {
                                            repo.removeGroqApiKey(key)
                                            autoClipKeys = repo.getGroqApiKeys()
                                        },
                                        modifier = Modifier.size(26.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Delete,
                                            contentDescription = "Hapus Key",
                                            tint = Color(0xFFE53935),
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    OutlinedTextField(
                        value = newKeyInput,
                        onValueChange = { newKeyInput = it },
                        label = { Text("Tambah API Key (gsk_...)") },
                        placeholder = { Text("Bisa paste beberapa key sekaligus") },
                        singleLine = false,
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Button(
                        onClick = {
                            if (newKeyInput.isNotBlank()) {
                                repo.addGroqApiKey(newKeyInput)
                                autoClipKeys = repo.getGroqApiKeys()
                                newKeyInput = ""
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Tambah ke Slot Rolling")
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showApiKeyDialog = false }) {
                    Text("Selesai")
                }
            }
        )
    }

    // Dialog Pilihan Model Qwen di Groq
    if (showQwenModelDialog) {
        var customModel by remember { mutableStateOf(autoClipQwenModel) }
        val modelPresets = listOf(
            "qwen/qwen3.8-27b",
            "qwen/qwen3-32b",
            "qwen-qwq-32b"
        )
        AlertDialog(
            onDismissRequest = { showQwenModelDialog = false },
            title = { Text("Model LLM Qwen (Groq)", fontSize = 17.sp, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Pilih atau ketik ID model Qwen di Groq:",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    modelPresets.forEach { preset ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(
                                    if (customModel == preset) MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)
                                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                                )
                                .clickable { customModel = preset }
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = preset,
                                fontSize = 13.sp,
                                fontWeight = if (customModel == preset) FontWeight.Bold else FontWeight.Normal,
                                color = if (customModel == preset) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                    OutlinedTextField(
                        value = customModel,
                        onValueChange = { customModel = it },
                        label = { Text("Model ID") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val cleaned = customModel.trim().ifEmpty { SettingsRepository.DEFAULT_QWEN_MODEL }
                        autoClipQwenModel = cleaned
                        repo.autoClipQwenModel = cleaned
                        showQwenModelDialog = false
                    }
                ) {
                    Text("Simpan")
                }
            },
            dismissButton = {
                TextButton(onClick = { showQwenModelDialog = false }) {
                    Text("Batal")
                }
            }
        )
    }
}

private fun Icons.Outlined.av_timer(): ImageVector = Icons.Outlined.AvTimer

@Composable
fun SettingsCategoryCard(
    title: String,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 6.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height(13.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                MaterialTheme.colorScheme.primary,
                                MaterialTheme.colorScheme.secondary
                            )
                        )
                    )
            )
            Spacer(modifier = Modifier.width(7.dp))
            Text(
                text = title.uppercase(),
                fontSize = 12.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 1.2.sp,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .border(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(22.dp)
                ),
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 3.dp,
            shadowElevation = 4.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                content = content
            )
        }
    }
}

@Composable
fun MinimalSettingIcon(
    icon: ImageVector,
    tint: Color = MaterialTheme.colorScheme.primary
) {
    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(RoundedCornerShape(11.dp))
            .background(tint.copy(alpha = 0.12f)),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
fun SettingSectionHeader(
    icon: ImageVector,
    title: String,
    subtitle: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        MinimalSettingIcon(icon)
        Spacer(modifier = Modifier.width(12.dp))
        Column {
            Text(
                text = title,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
fun PillOptionChip(
    text: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val bg by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primary
        else MaterialTheme.colorScheme.surfaceVariant,
        label = "chipBg"
    )
    val fg by animateColorAsState(
        targetValue = if (selected) Color.White
        else MaterialTheme.colorScheme.onSurfaceVariant,
        label = "chipFg"
    )

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .clickable { onClick() }
            .padding(vertical = 8.dp, horizontal = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

data class WheelColumnData(
    val label: String,
    val range: IntRange,
    val selectedValue: Int,
    val onValueChanged: (Int) -> Unit
)

/**
 * Komponen Roda Putar ala Pin Koper (Suitcase Combination Lock Drum)
 */
@Composable
fun SuitcaseLockWheelContainer(
    columns: List<WheelColumnData>
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.25f),
                shape = RoundedCornerShape(16.dp)
            )
            .padding(vertical = 12.dp, horizontal = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            columns.forEachIndexed { idx, col ->
                SuitcaseDrumWheel(
                    label = col.label,
                    range = col.range,
                    selectedValue = col.selectedValue,
                    onValueChanged = col.onValueChanged,
                    modifier = Modifier.weight(1f)
                )
                if (idx < columns.lastIndex) {
                    Text(
                        text = ":",
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SuitcaseDrumWheel(
    label: String,
    range: IntRange,
    selectedValue: Int,
    onValueChanged: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val values = remember(range) { range.toList() }
    val initialIndex = remember { values.indexOf(selectedValue).coerceAtLeast(0) }
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = initialIndex)
    val flingBehavior = rememberSnapFlingBehavior(lazyListState = listState)
    val coroutineScope = rememberCoroutineScope()

    val centerIndex by remember {
        derivedStateOf {
            val layoutInfo = listState.layoutInfo
            val visibleItems = layoutInfo.visibleItemsInfo
            if (visibleItems.isEmpty()) {
                initialIndex
            } else {
                val viewportCenter = (layoutInfo.viewportStartOffset + layoutInfo.viewportEndOffset) / 2
                visibleItems.minByOrNull { kotlin.math.abs((it.offset + it.size / 2) - viewportCenter) }?.index
                    ?: initialIndex
            }
        }
    }

    LaunchedEffect(listState.isScrollInProgress, centerIndex) {
        if (!listState.isScrollInProgress) {
            val safeIdx = centerIndex.coerceIn(0, values.lastIndex)
            val newVal = values[safeIdx]
            if (newVal != selectedValue) {
                onValueChanged(newVal)
            }
        }
    }

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = label,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.8.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(6.dp))

        Box(
            modifier = Modifier
                .width(68.dp)
                .height(108.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surface)
                .border(
                    width = 1.5.dp,
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.4f),
                    shape = RoundedCornerShape(12.dp)
                ),
            contentAlignment = Alignment.Center
        ) {
            // Highlight slot tengah ala pin koper
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(36.dp)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f))
                    .border(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f),
                        shape = RoundedCornerShape(4.dp)
                    )
            )

            LazyColumn(
                state = listState,
                flingBehavior = flingBehavior,
                contentPadding = PaddingValues(vertical = 36.dp),
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                items(values.size) { index ->
                    val itemVal = values[index]
                    val isCenter = index == centerIndex
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(36.dp)
                            .clickable {
                                coroutineScope.launch {
                                    listState.animateScrollToItem(index)
                                }
                                onValueChanged(itemVal)
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = String.format("%02d", itemVal),
                            fontSize = if (isCenter) 18.sp else 13.sp,
                            fontWeight = if (isCenter) FontWeight.ExtraBold else FontWeight.Medium,
                            color = if (isCenter) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                            modifier = Modifier.alpha(if (isCenter) 1f else 0.55f)
                        )
                    }
                }
            }
        }
    }
}
