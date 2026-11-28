package com.fiha.record.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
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
            val context = LocalContext.current
            var themeMode by remember { mutableStateOf(repo.themeMode) }
            val systemDark = isSystemInDarkTheme()
            val useDark = when (themeMode) {
                AppThemeMode.SYSTEM -> systemDark
                AppThemeMode.DARK -> true
                AppThemeMode.LIGHT -> false
            }

            val colorScheme = when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && useDark -> dynamicDarkColorScheme(context)
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !useDark -> dynamicLightColorScheme(context)
                useDark -> darkColorScheme(
                    primary = Color(0xFFA8C7FA),
                    onPrimary = Color(0xFF062E6F),
                    primaryContainer = Color(0xFF0842A0),
                    onPrimaryContainer = Color(0xFFD3E3FD),
                    secondary = Color(0xFFBFC6DC),
                    onSecondary = Color(0xFF293041),
                    secondaryContainer = Color(0xFF3F4759),
                    onSecondaryContainer = Color(0xFFDBE2F9),
                    background = Color(0xFF111318),
                    surface = Color(0xFF111318),
                    surfaceVariant = Color(0xFF1E2025),
                    onBackground = Color(0xFFE2E2E9),
                    onSurface = Color(0xFFE2E2E9),
                    onSurfaceVariant = Color(0xFFC4C6D0)
                )
                else -> lightColorScheme(
                    primary = Color(0xFF0B57D0),
                    onPrimary = Color(0xFFFFFFFF),
                    primaryContainer = Color(0xFFD3E3FD),
                    onPrimaryContainer = Color(0xFF041E49),
                    secondary = Color(0xFF565E71),
                    onSecondary = Color(0xFFFFFFFF),
                    secondaryContainer = Color(0xFFDBE2F9),
                    onSecondaryContainer = Color(0xFF131C2B),
                    background = Color(0xFFF7F9FF),
                    surface = Color(0xFFF7F9FF),
                    surfaceVariant = Color(0xFFECEEF4),
                    onBackground = Color(0xFF191C20),
                    onSurface = Color(0xFF191C20),
                    onSurfaceVariant = Color(0xFF44474E)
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

enum class GroupItemPosition {
    SINGLE, TOP, MIDDLE, BOTTOM
}

@Composable
fun groupItemShape(position: GroupItemPosition): Shape {
    return when (position) {
        GroupItemPosition.SINGLE -> RoundedCornerShape(18.dp)
        GroupItemPosition.TOP -> RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = 4.dp, bottomEnd = 4.dp)
        GroupItemPosition.MIDDLE -> RoundedCornerShape(4.dp)
        GroupItemPosition.BOTTOM -> RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp, bottomStart = 18.dp, bottomEnd = 18.dp)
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

    // States Video & GPU Filters
    var audioMode by remember { mutableStateOf(repo.audioMode) }
    var videoRes by remember { mutableStateOf(repo.videoResolution) }
    var videoMbps by remember { mutableIntStateOf(repo.videoBitrateMbps) }
    var videoFps by remember { mutableIntStateOf(repo.videoFps) }
    var videoCasPct by remember { mutableIntStateOf(repo.videoCasPercent) }
    var videoUnsharpPct by remember { mutableIntStateOf(repo.videoUnsharpPercent) }
    var videoVibrancePct by remember { mutableIntStateOf(repo.videoVibrancePercent) }
    var videoContrastPct by remember { mutableIntStateOf(repo.videoContrastPercent) }
    var videoDenoisePct by remember { mutableIntStateOf(repo.videoDenoisePercent) }
    var videoMirror by remember { mutableStateOf(repo.isVideoMirrorEnabled) }
    var isVideoExpanded by remember { mutableStateOf(false) }

    // States Kontrol
    var countdownSec by remember { mutableIntStateOf(repo.countdownSeconds) }
    var isCountdownCustom by remember { mutableStateOf(repo.isCountdownCustom) }
    var showCustomCountdownDialog by remember { mutableStateOf(false) }

    var timedEnabled by remember { mutableStateOf(repo.isTimedRecordingEnabled) }
    var timedHours by remember { mutableIntStateOf(repo.timedRecordingHours) }
    var timedMinutes by remember { mutableIntStateOf(repo.timedRecordingMinutes) }
    var timedSeconds by remember { mutableIntStateOf(repo.timedRecordingSeconds) }

    // States Lainnya
    var storageFolder by remember { mutableStateOf(repo.storageSubfolder) }
    var showStorageDialog by remember { mutableStateOf(false) }

    var trashEnabled by remember { mutableStateOf(repo.isAutoTrashEnabled) }
    var trashDays by remember { mutableIntStateOf(repo.trashRetentionDays) }
    var trashHours by remember { mutableIntStateOf(repo.trashRetentionHours) }
    var trashMinutes by remember { mutableIntStateOf(repo.trashRetentionMinutes) }

    // States AutoClip (Spesial)
    var autoClipEnabled by remember { mutableStateOf(repo.isAutoClipEnabled) }
    var autoClipSingleMode by remember { mutableStateOf(repo.isAutoClipSingleModeEnabled) }
    var autoClipCutMode by remember { mutableStateOf(repo.autoClipCutMode) }
    var autoClipKeys by remember { mutableStateOf(repo.getGroqApiKeys()) }
    var autoClipQwenModel by remember { mutableStateOf(repo.autoClipQwenModel) }
    var autoClipSlsr by remember { mutableStateOf(repo.isAutoClipSlsrEnabled) }
    var autoClipCopyCaption by remember { mutableStateOf(repo.isAutoClipCopyCaptionEnabled) }
    var autoClipAutoOpenTerm by remember { mutableStateOf(repo.isAutoClipAutoOpenTerminalEnabled) }
    var showApiKeyDialog by remember { mutableStateOf(false) }
    var showQwenModelDialog by remember { mutableStateOf(false) }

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
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = "Kembali",
                            modifier = Modifier.size(20.dp)
                        )
                    }
                },
                title = {
                    Text(
                        text = "Setelan FihaRecord",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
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
                .padding(horizontal = 12.dp, vertical = 2.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // ==================== KATEGORI 1: VIDEO ====================
            Android16CategorySection(title = "Video") {
                // Item 1 (TOP): Pengaturan Audio
                Android16GroupCard(position = GroupItemPosition.TOP) {
                    Android16SettingRowHeader(
                        icon = Icons.Outlined.GraphicEq,
                        title = "Pengaturan audio",
                        subtitle = audioMode.label
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        val audioItems = listOf(
                            Triple(AudioSourceMode.MIC, Icons.Outlined.Mic, "Microphone"),
                            Triple(AudioSourceMode.INTERNAL, Icons.Outlined.Speaker, "Internal"),
                            Triple(AudioSourceMode.INTERNAL_AND_MIC, Icons.Outlined.SettingsVoice, "Int + Mic"),
                            Triple(AudioSourceMode.MUTE, Icons.Outlined.VolumeOff, "Mute")
                        )

                        audioItems.forEach { (mode, icon, label) ->
                            val isSelected = audioMode == mode
                            val containerBg by animateColorAsState(
                                targetValue = if (isSelected) MaterialTheme.colorScheme.secondaryContainer
                                else MaterialTheme.colorScheme.background.copy(alpha = 0.55f),
                                label = "audioBg"
                            )
                            val contentCol by animateColorAsState(
                                targetValue = if (isSelected) MaterialTheme.colorScheme.onSecondaryContainer
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                label = "audioCol"
                            )

                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(containerBg)
                                    .clickable { selectAudioMode(mode) }
                                    .padding(vertical = 6.dp, horizontal = 2.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = label,
                                    tint = contentCol,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    text = label,
                                    fontSize = 9.sp,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                    color = contentCol,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                // Item 2 (BOTTOM): Pengaturan Video & Filter GPU Real-Time
                Android16GroupCard(
                    position = GroupItemPosition.BOTTOM,
                    onClick = { isVideoExpanded = !isVideoExpanded }
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Android16TonalIcon(Icons.Outlined.Tune)
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Pengaturan video & filter GPU",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            val activeFilters = mutableListOf<String>()
                            if (videoMirror) activeFilters.add("Mirror")
                            if (videoCasPct > 0) activeFilters.add("CAS $videoCasPct%")
                            if (videoUnsharpPct > 0) activeFilters.add("Unsharp $videoUnsharpPct%")
                            if (videoVibrancePct > 0) activeFilters.add("Vib $videoVibrancePct%")
                            if (videoContrastPct > 0) activeFilters.add("EQ $videoContrastPct%")
                            if (videoDenoisePct > 0) activeFilters.add("Denoise $videoDenoisePct%")
                            val filterSuffix = if (activeFilters.isNotEmpty()) " • " + activeFilters.joinToString(", ") else ""

                            Text(
                                text = "${videoRes.label.substringBefore(" ")} • ${videoMbps}M • ${videoFps}fps$filterSuffix",
                                fontSize = 11.5.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Icon(
                            imageVector = if (isVideoExpanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                            contentDescription = "Expand",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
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
                                .padding(top = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))

                            // Resolusi
                            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(
                                    text = "Resolusi",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    VideoResolutionOption.entries.forEach { res ->
                                        TonalSegChip(
                                            text = res.label.substringBefore(" "),
                                            selected = videoRes == res,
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
                            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(
                                    text = "Bitrate (Mbps) • High Profile VBR Hemat Ukuran",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                val mbpsOptions = listOf(2, 3, 4, 5, 6, 8)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    mbpsOptions.forEach { mbps ->
                                        TonalSegChip(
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
                            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(
                                    text = "Frame Rate (FPS)",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                val fpsOptions = listOf(24, 30, 48, 60)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    fpsOptions.forEach { fps ->
                                        TonalSegChip(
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

                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))

                            // Toggle Mirror Video (Horizontal Flip Real-Time di GPU, Tanpa Encode Ulang)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.background.copy(alpha = 0.55f))
                                    .clickable {
                                        videoMirror = !videoMirror
                                        repo.isVideoMirrorEnabled = videoMirror
                                    }
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Flip,
                                    contentDescription = "Mirror",
                                    tint = if (videoMirror) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Mirror video (Balik Kanan-Kiri)",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "Efek cermin real-time di GPU tanpa encode ulang",
                                        fontSize = 9.5.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                SubCompactSwitch(
                                    checked = videoMirror,
                                    onCheckedChange = {
                                        videoMirror = it
                                        repo.isVideoMirrorEnabled = it
                                    }
                                )
                            }

                            Text(
                                text = "Filter Shader GPU Real-Time (Tanpa Re-encode Pasca-Rekam)",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )

                            // Tombol Preset Rekomendasi Sekali Klik
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                val isNaturalHd = videoCasPct == 85 && videoUnsharpPct == 40 &&
                                        videoVibrancePct == 25 && videoContrastPct == 15 && videoDenoisePct == 25
                                val isCas90Classic = videoCasPct == 90 && videoUnsharpPct == 60 &&
                                        videoVibrancePct == 0 && videoContrastPct == 0 && videoDenoisePct == 0
                                val isAllOff = videoCasPct == 0 && videoUnsharpPct == 0 &&
                                        videoVibrancePct == 0 && videoContrastPct == 0 && videoDenoisePct == 0

                                TonalSegChip(
                                    text = "✨ Rekomendasi HD",
                                    selected = isNaturalHd,
                                    modifier = Modifier.weight(1.3f),
                                    onClick = {
                                        videoCasPct = 85; repo.videoCasPercent = 85
                                        videoUnsharpPct = 40; repo.videoUnsharpPercent = 40
                                        videoVibrancePct = 25; repo.videoVibrancePercent = 25
                                        videoContrastPct = 15; repo.videoContrastPercent = 15
                                        videoDenoisePct = 25; repo.videoDenoisePercent = 25
                                    }
                                )
                                TonalSegChip(
                                    text = "CAS 90 Murni",
                                    selected = isCas90Classic,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        videoCasPct = 90; repo.videoCasPercent = 90
                                        videoUnsharpPct = 60; repo.videoUnsharpPercent = 60
                                        videoVibrancePct = 0; repo.videoVibrancePercent = 0
                                        videoContrastPct = 0; repo.videoContrastPercent = 0
                                        videoDenoisePct = 0; repo.videoDenoisePercent = 0
                                    }
                                )
                                TonalSegChip(
                                    text = "Reset Off",
                                    selected = isAllOff,
                                    modifier = Modifier.weight(0.8f),
                                    onClick = {
                                        videoCasPct = 0; repo.videoCasPercent = 0
                                        videoUnsharpPct = 0; repo.videoUnsharpPercent = 0
                                        videoVibrancePct = 0; repo.videoVibrancePercent = 0
                                        videoContrastPct = 0; repo.videoContrastPercent = 0
                                        videoDenoisePct = 0; repo.videoDenoisePercent = 0
                                    }
                                )
                            }

                            // 1. Slider CAS
                            CompactGpuFilterSlider(
                                title = "CAS (Contrast Adaptive Sharpening)",
                                percent = videoCasPct,
                                detail = if (videoCasPct == 0) "Off" else "$videoCasPct% (cas=${String.format("%.2f", videoCasPct / 100f)})",
                                onPercentChange = {
                                    videoCasPct = it
                                    repo.videoCasPercent = it
                                }
                            )

                            // 2. Slider Unsharp
                            CompactGpuFilterSlider(
                                title = "Unsharp Mask (Detail Halus)",
                                percent = videoUnsharpPct,
                                detail = if (videoUnsharpPct == 0) "Off" else "$videoUnsharpPct% (${String.format("%.2f", (videoUnsharpPct / 100f) * 2.0f)})",
                                onPercentChange = {
                                    videoUnsharpPct = it
                                    repo.videoUnsharpPercent = it
                                }
                            )

                            // 3. Slider Vibrance
                            CompactGpuFilterSlider(
                                title = "Vibrance (Warna Baju Hidup, Kulit Aman)",
                                percent = videoVibrancePct,
                                detail = if (videoVibrancePct == 0) "Off" else "$videoVibrancePct%",
                                onPercentChange = {
                                    videoVibrancePct = it
                                    repo.videoVibrancePercent = it
                                }
                            )

                            // 4. Slider EQ / Curves Contrast
                            CompactGpuFilterSlider(
                                title = "EQ / Curves (Kontras & Clarity)",
                                percent = videoContrastPct,
                                detail = if (videoContrastPct == 0) "Off" else "$videoContrastPct%",
                                onPercentChange = {
                                    videoContrastPct = it
                                    repo.videoContrastPercent = it
                                }
                            )

                            // 5. Slider Smooth Denoise / Deband
                            CompactGpuFilterSlider(
                                title = "Smooth Denoise & Deband (Anti-Bintik)",
                                percent = videoDenoisePct,
                                detail = if (videoDenoisePct == 0) "Off" else "$videoDenoisePct%",
                                onPercentChange = {
                                    videoDenoisePct = it
                                    repo.videoDenoisePercent = it
                                }
                            )
                        }
                    }
                }
            }

            // ==================== KATEGORI 2: KONTROL ====================
            Android16CategorySection(title = "Kontrol") {
                // Item 1 (TOP): Hitung Mundur
                Android16GroupCard(position = GroupItemPosition.TOP) {
                    val countdownLabel = if (countdownSec == 0) "Nonaktif (Langsung rekam)" else "$countdownSec detik sebelum mulai"
                    Android16SettingRowHeader(
                        icon = Icons.Outlined.Timer,
                        title = "Hitung mundur",
                        subtitle = countdownLabel
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        val presets = listOf(
                            Pair("Off", 0),
                            Pair("3s", 3),
                            Pair("5s", 5),
                            Pair("10s", 10)
                        )
                        presets.forEach { (label, sec) ->
                            val isSelected = !isCountdownCustom && countdownSec == sec
                            TonalSegChip(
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

                        TonalSegChip(
                            text = if (isCountdownCustom) "${countdownSec}s" else "Custom",
                            selected = isCountdownCustom,
                            modifier = Modifier.weight(1.2f),
                            onClick = { showCustomCountdownDialog = true }
                        )
                    }
                }

                // Item 2 (BOTTOM): Rekaman Berdurasi
                Android16GroupCard(position = GroupItemPosition.BOTTOM) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Android16TonalIcon(Icons.Outlined.AvTimer)
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Rekaman berdurasi",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            val durSummary = if (timedEnabled) {
                                String.format("Berhenti otomatis pada %02d:%02d:%02d", timedHours, timedMinutes, timedSeconds)
                            } else {
                                "Nonaktif"
                            }
                            Text(
                                text = durSummary,
                                fontSize = 11.5.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        CompactSwitch(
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
                                .padding(top = 10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            SuitcaseLockWheelContainer(
                                columns = listOf(
                                    WheelColumnData("JAM", 0..23, timedHours) {
                                        timedHours = it
                                        repo.timedRecordingHours = it
                                    },
                                    WheelColumnData("MENIT", 0..59, timedMinutes) {
                                        timedMinutes = it
                                        repo.timedRecordingMinutes = it
                                    },
                                    WheelColumnData("DETIK", 0..59, timedSeconds) {
                                        timedSeconds = it
                                        repo.timedRecordingSeconds = it
                                    }
                                )
                            )
                        }
                    }
                }
            }

            // ==================== KATEGORI 3: SPESIAL ====================
            Android16CategorySection(title = "Spesial") {
                Android16GroupCard(
                    position = if (autoClipEnabled) GroupItemPosition.TOP else GroupItemPosition.SINGLE
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Android16TonalIcon(Icons.Outlined.AutoAwesome)
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "AutoClip",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (autoClipEnabled) {
                                    "Otomatis potong klip hook & SLSR setelah selesai rekam"
                                } else {
                                    "Transkrip Groq Whisper Turbo + Qwen + TikTok SLSR"
                                },
                                fontSize = 11.5.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        CompactSwitch(
                            checked = autoClipEnabled,
                            onCheckedChange = {
                                autoClipEnabled = it
                                repo.isAutoClipEnabled = it
                            }
                        )
                    }
                }

                AnimatedVisibility(
                    visible = autoClipEnabled,
                    enter = expandVertically(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        // Sub-item 0: Mode Tunggal (Super Hook) & Pilihan Metode Pemotongan
                        Android16SubGroupCard(position = GroupItemPosition.MIDDLE) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Android16SubTonalIcon(Icons.Outlined.Bolt)
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Mode tunggal (Super Hook)",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = if (autoClipSingleMode) {
                                            "Output 1 klip hook terbaik, bebas multi-cut & tanpa filter kata"
                                        } else {
                                            "Mode standar (2 klip + filter kata terlarang)"
                                        },
                                        fontSize = 10.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                SubCompactSwitch(
                                    checked = autoClipSingleMode,
                                    onCheckedChange = {
                                        autoClipSingleMode = it
                                        repo.isAutoClipSingleModeEnabled = it
                                    }
                                )
                            }

                            Spacer(modifier = Modifier.height(6.dp))
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                            Spacer(modifier = Modifier.height(5.dp))

                            Text(
                                text = "Metode pemotongan video",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(4.dp))

                            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                AutoClipCutMode.entries.forEach { mode ->
                                    val selected = autoClipCutMode == mode
                                    val bg by animateColorAsState(
                                        targetValue = if (selected) MaterialTheme.colorScheme.secondaryContainer
                                        else MaterialTheme.colorScheme.background.copy(alpha = 0.55f),
                                        label = "cutModeBg"
                                    )
                                    val fg by animateColorAsState(
                                        targetValue = if (selected) MaterialTheme.colorScheme.onSecondaryContainer
                                        else MaterialTheme.colorScheme.onSurface,
                                        label = "cutModeFg"
                                    )
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(bg)
                                            .clickable {
                                                autoClipCutMode = mode
                                                repo.autoClipCutMode = mode
                                            }
                                            .padding(horizontal = 8.dp, vertical = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        RadioButton(
                                            selected = selected,
                                            onClick = {
                                                autoClipCutMode = mode
                                                repo.autoClipCutMode = mode
                                            },
                                            modifier = Modifier.size(14.dp).scale(0.8f)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = mode.label,
                                                fontSize = 10.5.sp,
                                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                                color = fg
                                            )
                                            Text(
                                                text = mode.desc,
                                                fontSize = 9.5.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Sub-item 1: Multi API Key Groq
                        Android16SubGroupCard(
                            position = GroupItemPosition.MIDDLE,
                            onClick = { showApiKeyDialog = true }
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Android16SubTonalIcon(Icons.Outlined.Key)
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "API Key Groq (Multi-Key Rolling)",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = if (autoClipKeys.isEmpty()) {
                                            "Belum ada API key"
                                        } else {
                                            "${autoClipKeys.size} key tersimpan • Otomatis rolling jika limit"
                                        },
                                        fontSize = 10.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Outlined.ChevronRight,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }

                        // Sub-item 2: Model LLM Qwen
                        Android16SubGroupCard(
                            position = GroupItemPosition.MIDDLE,
                            onClick = { showQwenModelDialog = true }
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Android16SubTonalIcon(Icons.Outlined.Memory)
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Model AI & Transkrip",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "whisper-large-v3-turbo • $autoClipQwenModel",
                                        fontSize = 10.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Outlined.ChevronRight,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }

                        // Sub-item 3: Auto-Open Log Terminal & Opsi SLSR/Caption
                        Android16SubGroupCard(position = GroupItemPosition.BOTTOM) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Android16SubTonalIcon(Icons.Outlined.Terminal)
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Buka log terminal otomatis",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "Tampilkan proses pasca-rekam (bisa di-minimize)",
                                        fontSize = 10.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                SubCompactSwitch(
                                    checked = autoClipAutoOpenTerm,
                                    onCheckedChange = {
                                        autoClipAutoOpenTerm = it
                                        repo.isAutoClipAutoOpenTerminalEnabled = it
                                    }
                                )
                            }

                            Spacer(modifier = Modifier.height(6.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                TonalSegChip(
                                    text = if (autoClipSlsr) "Injeksi SLSR: Aktif" else "Injeksi SLSR: Off",
                                    selected = autoClipSlsr,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        autoClipSlsr = !autoClipSlsr
                                        repo.isAutoClipSlsrEnabled = autoClipSlsr
                                    }
                                )
                                TonalSegChip(
                                    text = if (autoClipCopyCaption) "Salin Caption: Aktif" else "Salin Caption: Off",
                                    selected = autoClipCopyCaption,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        autoClipCopyCaption = !autoClipCopyCaption
                                        repo.isAutoClipCopyCaptionEnabled = autoClipCopyCaption
                                    }
                                )
                            }
                        }
                    }
                }
            }

            // ==================== KATEGORI 4: LAINNYA ====================
            Android16CategorySection(title = "Lainnya") {
                // Item 1 (TOP): Lokasi Penyimpanan
                Android16GroupCard(
                    position = GroupItemPosition.TOP,
                    onClick = { showStorageDialog = true }
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Android16TonalIcon(Icons.Outlined.Folder)
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Lokasi penyimpanan",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "/Internal Storage/$storageFolder",
                                fontSize = 11.5.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Icon(
                            imageVector = Icons.Outlined.ChevronRight,
                            contentDescription = "Ubah",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                // Item 2 (MIDDLE): Sampah Otomatis
                Android16GroupCard(position = GroupItemPosition.MIDDLE) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Android16TonalIcon(Icons.Outlined.DeleteSweep)
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Sampah",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            val trashDesc = if (trashEnabled) {
                                "Hapus hasil otomatis setelah ${trashDays}h ${trashHours}j ${trashMinutes}m"
                            } else {
                                "Nonaktif (Simpan file permanen)"
                            }
                            Text(
                                text = trashDesc,
                                fontSize = 11.5.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        CompactSwitch(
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
                                .padding(top = 10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            SuitcaseLockWheelContainer(
                                columns = listOf(
                                    WheelColumnData("HARI", 0..30, trashDays) {
                                        trashDays = it
                                        repo.trashRetentionDays = it
                                    },
                                    WheelColumnData("JAM", 0..23, trashHours) {
                                        trashHours = it
                                        repo.trashRetentionHours = it
                                    },
                                    WheelColumnData("MENIT", 0..59, trashMinutes) {
                                        trashMinutes = it
                                        repo.trashRetentionMinutes = it
                                    }
                                )
                            )
                        }
                    }
                }

                // Item 3 (BOTTOM): Tema
                Android16GroupCard(position = GroupItemPosition.BOTTOM) {
                    Android16SettingRowHeader(
                        icon = Icons.Outlined.Palette,
                        title = "Tema",
                        subtitle = currentTheme.label
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val themeItems = listOf(
                            Triple(AppThemeMode.SYSTEM, Icons.Outlined.SettingsBrightness, "Default sistem"),
                            Triple(AppThemeMode.LIGHT, Icons.Outlined.LightMode, "Terang"),
                            Triple(AppThemeMode.DARK, Icons.Outlined.DarkMode, "Gelap")
                        )
                        themeItems.forEach { (mode, _, label) ->
                            TonalSegChip(
                                text = label,
                                selected = currentTheme == mode,
                                modifier = Modifier.weight(1f),
                                onClick = { onThemeChanged(mode) }
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(18.dp))
        }
    }

    // Dialog Custom Hitung Mundur
    if (showCustomCountdownDialog) {
        var customInput by remember { mutableStateOf(countdownSec.coerceAtLeast(1).toString()) }
        AlertDialog(
            onDismissRequest = { showCustomCountdownDialog = false },
            title = { Text("Hitung mundur custom", fontSize = 16.sp, fontWeight = FontWeight.Medium) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Masukkan durasi hitung mundur (1 - 120 detik):",
                        fontSize = 12.sp,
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
                TextButton(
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
            "DCIM/FihaRecord",
            "DCIM",
            "Movies/FihaRecord",
            "Movies/ScreenRecordings"
        )
        AlertDialog(
            onDismissRequest = { showStorageDialog = false },
            title = { Text("Lokasi penyimpanan", fontSize = 16.sp, fontWeight = FontWeight.Medium) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    folderOptions.forEach { folder ->
                        val selected = storageFolder == folder
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    if (selected) MaterialTheme.colorScheme.secondaryContainer
                                    else Color.Transparent
                                )
                                .clickable {
                                    storageFolder = folder
                                    repo.storageSubfolder = folder
                                    showStorageDialog = false
                                }
                                .padding(horizontal = 10.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Folder,
                                contentDescription = null,
                                tint = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = "/Internal Storage/$folder",
                                fontSize = 13.sp,
                                fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                                color = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface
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
                Text("API Key Groq (Multi-Key)", fontSize = 16.sp, fontWeight = FontWeight.Medium)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Otomatis rolling ke key berikutnya jika terkena limit/error.",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (autoClipKeys.isEmpty()) {
                        Text(
                            text = "Belum ada API key tersimpan.",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.error
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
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
                                        .background(MaterialTheme.colorScheme.surfaceVariant)
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "#${idx + 1}",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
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
                                        modifier = Modifier.size(22.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.DeleteOutline,
                                            contentDescription = "Hapus Key",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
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
                        label = { Text("Tambah API Key (gsk_...)", fontSize = 12.sp) },
                        placeholder = { Text("Bisa tempel beberapa key sekaligus", fontSize = 11.sp) },
                        singleLine = false,
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )

                    FilledTonalButton(
                        onClick = {
                            if (newKeyInput.isNotBlank()) {
                                repo.addGroqApiKey(newKeyInput)
                                autoClipKeys = repo.getGroqApiKeys()
                                newKeyInput = ""
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(vertical = 8.dp)
                    ) {
                        Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Tambah Key", fontSize = 12.sp)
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
            title = { Text("Model LLM Qwen (Groq)", fontSize = 16.sp, fontWeight = FontWeight.Medium) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    modelPresets.forEach { preset ->
                        val selected = customModel == preset
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    if (selected) MaterialTheme.colorScheme.secondaryContainer
                                    else Color.Transparent
                                )
                                .clickable { customModel = preset }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = preset,
                                fontSize = 13.sp,
                                fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                                color = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                    OutlinedTextField(
                        value = customModel,
                        onValueChange = { customModel = it },
                        label = { Text("Model ID", fontSize = 12.sp) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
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

@Composable
fun CompactGpuFilterSlider(
    title: String,
    percent: Int,
    detail: String,
    onPercentChange: (Int) -> Unit
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                fontSize = 10.sp,
                fontWeight = FontWeight.Normal,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = detail,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (percent > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Slider(
            value = percent.toFloat(),
            onValueChange = {
                val stepped = (it / 5f).toInt() * 5
                onPercentChange(stepped)
            },
            valueRange = 0f..100f,
            steps = 19,
            modifier = Modifier
                .fillMaxWidth()
                .height(22.dp)
        )
    }
}

@Composable
fun CompactSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = Modifier.scale(0.82f)
    )
}

@Composable
fun SubCompactSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = Modifier.scale(0.70f)
    )
}

@Composable
fun Android16SubGroupCard(
    position: GroupItemPosition,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = groupItemShape(position)
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier),
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 7.dp),
            content = content
        )
    }
}

@Composable
fun Android16SubTonalIcon(icon: ImageVector) {
    Box(
        modifier = Modifier
            .size(24.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.background.copy(alpha = 0.55f)),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(13.dp)
        )
    }
}

@Composable
fun Android16CategorySection(
    title: String,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(
            text = title,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 10.dp)
        )
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(2.dp),
            content = content
        )
    }
}

@Composable
fun Android16GroupCard(
    position: GroupItemPosition,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = groupItemShape(position)
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier),
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceVariant
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 11.dp),
            content = content
        )
    }
}

@Composable
fun Android16TonalIcon(icon: ImageVector) {
    Box(
        modifier = Modifier
            .size(30.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.background.copy(alpha = 0.55f)),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp)
        )
    }
}

@Composable
fun Android16SettingRowHeader(
    icon: ImageVector,
    title: String,
    subtitle: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Android16TonalIcon(icon)
        Spacer(modifier = Modifier.width(12.dp))
        Column {
            Text(
                text = title,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                fontSize = 11.5.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun TonalSegChip(
    text: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val bg by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.secondaryContainer
        else MaterialTheme.colorScheme.background.copy(alpha = 0.55f),
        label = "chipBg"
    )
    val fg by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.onSecondaryContainer
        else MaterialTheme.colorScheme.onSurfaceVariant,
        label = "chipFg"
    )

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .clickable { onClick() }
            .padding(vertical = 4.5.dp, horizontal = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            fontSize = 9.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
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

@Composable
fun SuitcaseLockWheelContainer(
    columns: List<WheelColumnData>
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.background.copy(alpha = 0.55f))
            .padding(vertical = 6.dp, horizontal = 6.dp),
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
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 2.dp)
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
            fontSize = 8.5.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = 0.4.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(3.dp))

        Box(
            modifier = Modifier
                .width(48.dp)
                .height(66.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(22.dp)
                    .padding(horizontal = 3.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(MaterialTheme.colorScheme.secondaryContainer)
            )

            LazyColumn(
                state = listState,
                flingBehavior = flingBehavior,
                contentPadding = PaddingValues(vertical = 22.dp),
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                items(values.size) { index ->
                    val itemVal = values[index]
                    val isCenter = index == centerIndex
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(22.dp)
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
                            fontSize = if (isCenter) 12.sp else 9.5.sp,
                            fontWeight = if (isCenter) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (isCenter) MaterialTheme.colorScheme.onSecondaryContainer
                            else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier.alpha(if (isCenter) 1f else 0.55f)
                        )
                    }
                }
            }
        }
    }
}
