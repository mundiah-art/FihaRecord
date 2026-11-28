package com.fiha.record.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

enum class BubbleEdge {
    LEFT, RIGHT, TOP, BOTTOM
}

/**
 * Komponen khusus HANYA untuk Bulatan Utama / Timer / Kapsul AutoClip.
 * Dipasang di WindowManager independen dengan desain Glassmorphic Studio & Glowing Ring.
 */
@Composable
fun MainBubbleWindowView(
    isRecording: Boolean,
    isProcessingAutoClip: Boolean,
    autoClipStatusText: String,
    countdownRemaining: Int,
    recordingDurationSeconds: Long,
    currentEdge: BubbleEdge,
    onToggleExpand: () -> Unit,
    onToggleTerminalLog: () -> Unit,
    onStopRecording: () -> Unit,
    onDrag: (Float, Float) -> Unit,
    onDragEnd: () -> Unit
) {
    fun formatMinutes(seconds: Long): String = String.format("%02d", seconds / 60)
    fun formatSeconds(seconds: Long): String = String.format("%02d", seconds % 60)
    fun formatDuration(seconds: Long): String = String.format("%02d:%02d", seconds / 60, seconds % 60)

    val isHorizontalEdge = currentEdge == BubbleEdge.TOP || currentEdge == BubbleEdge.BOTTOM

    val infiniteTransition = rememberInfiniteTransition(label = "bubbleAnim")
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseAlpha"
    )

    if (isProcessingAutoClip) {
        Surface(
            modifier = Modifier
                .height(34.dp)
                .shadow(10.dp, RoundedCornerShape(17.dp))
                .border(
                    width = 1.2.dp,
                    brush = Brush.horizontalGradient(
                        listOf(
                            Color(0xFF38BDF8).copy(alpha = pulseAlpha),
                            Color(0xFFA855F7),
                            Color(0xFFF43F5E).copy(alpha = pulseAlpha)
                        )
                    ),
                    shape = RoundedCornerShape(17.dp)
                )
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDrag = { change, dragAmount ->
                            change.consume()
                            onDrag(dragAmount.x, dragAmount.y)
                        },
                        onDragEnd = { onDragEnd() },
                        onDragCancel = { onDragEnd() }
                    )
                }
                .clickable { onToggleTerminalLog() },
            shape = RoundedCornerShape(17.dp),
            color = Color.Transparent
        ) {
            Row(
                modifier = Modifier
                    .background(
                        Brush.horizontalGradient(
                            listOf(
                                Color(0xF01E1B4B),
                                Color(0xF03B0764),
                                Color(0xF04C1D95)
                            )
                        )
                    )
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                CircularProgressIndicator(
                    color = Color(0xFF38BDF8),
                    strokeWidth = 2.2.dp,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = autoClipStatusText.ifBlank { "AutoClip..." },
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(Color(0x33FFFFFF))
                        .clickable { onToggleExpand() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.MoreVert,
                        contentDescription = "Menu",
                        tint = Color.White,
                        modifier = Modifier.size(13.dp)
                    )
                }
            }
        }
    } else if (countdownRemaining > 0) {
        val countScale by infiniteTransition.animateFloat(
            initialValue = 0.94f,
            targetValue = 1.06f,
            animationSpec = infiniteRepeatable(
                animation = tween(500, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "countScale"
        )
        Box(
            modifier = Modifier
                .size(42.dp)
                .scale(countScale)
                .shadow(10.dp, CircleShape)
                .clip(CircleShape)
                .background(
                    Brush.linearGradient(
                        listOf(Color(0xFFFF5E7E), Color(0xFFE11D48))
                    )
                )
                .border(2.dp, Color.White.copy(alpha = 0.8f), CircleShape)
                .clickable { onStopRecording() },
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = countdownRemaining.toString(),
                color = Color.White,
                fontSize = 19.sp,
                fontWeight = FontWeight.ExtraBold
            )
        }
    } else if (isRecording) {
        if (isHorizontalEdge) {
            // Di tepi ATAS / BAWAH: Kapsul Timer HORIZONTAL Glassmorphic
            Surface(
                modifier = Modifier
                    .height(30.dp)
                    .shadow(8.dp, RoundedCornerShape(15.dp))
                    .border(
                        1.dp,
                        Color(0xFFFF5E7E).copy(alpha = 0.7f),
                        RoundedCornerShape(15.dp)
                    )
                    .pointerInput(Unit) {
                        detectDragGestures(
                            onDrag = { change, dragAmount ->
                                change.consume()
                                onDrag(dragAmount.x, dragAmount.y)
                            },
                            onDragEnd = { onDragEnd() },
                            onDragCancel = { onDragEnd() }
                        )
                    }
                    .clickable { onStopRecording() },
                shape = RoundedCornerShape(15.dp),
                color = Color(0xE6181824)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    // Glowing pulsing REC dot
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(Color(0xFFF43F5E).copy(alpha = pulseAlpha))
                    )
                    Text(
                        text = formatDuration(recordingDurationSeconds),
                        color = Color.White,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        } else {
            // Di tepi KIRI / KANAN: Kapsul Timer VERTIKAL Glassmorphic
            Surface(
                modifier = Modifier
                    .width(30.dp)
                    .shadow(8.dp, RoundedCornerShape(15.dp))
                    .border(
                        1.dp,
                        Color(0xFFFF5E7E).copy(alpha = 0.7f),
                        RoundedCornerShape(15.dp)
                    )
                    .pointerInput(Unit) {
                        detectDragGestures(
                            onDrag = { change, dragAmount ->
                                change.consume()
                                onDrag(dragAmount.x, dragAmount.y)
                            },
                            onDragEnd = { onDragEnd() },
                            onDragCancel = { onDragEnd() }
                        )
                    }
                    .clickable { onStopRecording() },
                shape = RoundedCornerShape(15.dp),
                color = Color(0xE6181824)
            ) {
                Column(
                    modifier = Modifier.padding(vertical = 8.dp, horizontal = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    // Glowing pulsing REC dot
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(Color(0xFFF43F5E).copy(alpha = pulseAlpha))
                    )
                    Text(
                        text = formatMinutes(recordingDurationSeconds),
                        color = Color.White,
                        fontSize = 10.sp,
                        lineHeight = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = formatSeconds(recordingDurationSeconds),
                        color = Color(0xFFFF8FA3),
                        fontSize = 10.sp,
                        lineHeight = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    } else {
        // Bulatan Utama Idle: Desain Lensa Kamera Studio (sesuai App Icon baru!)
        Box(
            modifier = Modifier
                .size(38.dp)
                .shadow(8.dp, CircleShape)
                .clip(CircleShape)
                .background(
                    Brush.linearGradient(
                        listOf(
                            Color(0xFF1E1B4B),
                            Color(0xFF31104F),
                            Color(0xFF0F172A)
                        )
                    )
                )
                .border(
                    width = 1.5.dp,
                    brush = Brush.linearGradient(
                        listOf(Color(0xFF38BDF8), Color(0xFFA855F7), Color(0xFFF43F5E))
                    ),
                    shape = CircleShape
                )
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDrag = { change, dragAmount ->
                            change.consume()
                            onDrag(dragAmount.x, dragAmount.y)
                        },
                        onDragEnd = { onDragEnd() },
                        onDragCancel = { onDragEnd() }
                    )
                }
                .clickable { onToggleExpand() },
            contentAlignment = Alignment.Center
        ) {
            // Cincin Lensa Dalam
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .border(1.2.dp, Color.White.copy(alpha = 0.85f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                // Inti Lensa Merah Muda-Merah (Record Core)
                Box(
                    modifier = Modifier
                        .size(14.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(
                                listOf(Color(0xFFFF5E7E), Color(0xFFE11D48))
                            )
                        )
                )
            }
        }
    }
}

/**
 * Komponen khusus HANYA untuk Menu Expand (4 ikon modern dengan kapsul Frosted Dark Glass).
 */
@Composable
fun ExpandedMenuWindowView(
    currentEdge: BubbleEdge,
    onToggleAreaSelect: () -> Unit,
    onToggleTerminalLog: () -> Unit,
    onOpenSettings: () -> Unit,
    onClose: () -> Unit
) {
    val isHorizontal = currentEdge == BubbleEdge.TOP || currentEdge == BubbleEdge.BOTTOM

    val glassModifier = Modifier
        .shadow(10.dp, RoundedCornerShape(20.dp))
        .clip(RoundedCornerShape(20.dp))
        .background(
            Brush.linearGradient(
                listOf(Color(0xF2131622), Color(0xF21E1B38))
            )
        )
        .border(
            width = 1.dp,
            brush = Brush.linearGradient(
                listOf(Color(0x6638BDF8), Color(0x66A855F7), Color(0x44F43F5E))
            ),
            shape = RoundedCornerShape(20.dp)
        )

    @Composable
    fun MenuActionOrb(
        icon: ImageVector,
        desc: String,
        gradientColors: List<Color>,
        onClick: () -> Unit
    ) {
        Box(
            modifier = Modifier
                .size(31.dp)
                .shadow(4.dp, CircleShape)
                .clip(CircleShape)
                .background(Brush.linearGradient(gradientColors))
                .border(0.8.dp, Color.White.copy(alpha = 0.3f), CircleShape)
                .clickable { onClick() },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = desc,
                tint = Color.White,
                modifier = Modifier.size(16.dp)
            )
        }
    }

    if (isHorizontal) {
        Row(
            modifier = glassModifier.padding(horizontal = 7.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MenuActionOrb(
                icon = Icons.Default.CropFree,
                desc = "Pilih Area",
                gradientColors = listOf(Color(0xFF8B5CF6), Color(0xFF6D28D9)),
                onClick = onToggleAreaSelect
            )
            MenuActionOrb(
                icon = Icons.Default.Terminal,
                desc = "Log Terminal",
                gradientColors = listOf(Color(0xFF10B981), Color(0xFF059669)),
                onClick = onToggleTerminalLog
            )
            MenuActionOrb(
                icon = Icons.Default.Tune,
                desc = "Pengaturan",
                gradientColors = listOf(Color(0xFF38BDF8), Color(0xFF2563EB)),
                onClick = onOpenSettings
            )
            MenuActionOrb(
                icon = Icons.Default.PowerSettingsNew,
                desc = "Tutup",
                gradientColors = listOf(Color(0xFFF43F5E), Color(0xFFBE123C)),
                onClick = onClose
            )
        }
    } else {
        Column(
            modifier = glassModifier.padding(vertical = 7.dp, horizontal = 5.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MenuActionOrb(
                icon = Icons.Default.CropFree,
                desc = "Pilih Area",
                gradientColors = listOf(Color(0xFF8B5CF6), Color(0xFF6D28D9)),
                onClick = onToggleAreaSelect
            )
            MenuActionOrb(
                icon = Icons.Default.Terminal,
                desc = "Log Terminal",
                gradientColors = listOf(Color(0xFF10B981), Color(0xFF059669)),
                onClick = onToggleTerminalLog
            )
            MenuActionOrb(
                icon = Icons.Default.Tune,
                desc = "Pengaturan",
                gradientColors = listOf(Color(0xFF38BDF8), Color(0xFF2563EB)),
                onClick = onOpenSettings
            )
            MenuActionOrb(
                icon = Icons.Default.PowerSettingsNew,
                desc = "Tutup",
                gradientColors = listOf(Color(0xFFF43F5E), Color(0xFFBE123C)),
                onClick = onClose
            )
        }
    }
}

/**
 * Jendela Floating Terminal Log Console (Cyberpunk Studio Console) yang bisa digeser, di-clear, dan di-minimize.
 */
@Composable
fun FloatingTerminalLogWindowView(
    logs: List<String>,
    isRunning: Boolean,
    statusText: String,
    onMinimize: () -> Unit,
    onClear: () -> Unit,
    onDrag: (Float, Float) -> Unit
) {
    val listState = rememberLazyListState()

    LaunchedEffect(logs.size) {
        if (logs.isNotEmpty()) {
            listState.animateScrollToItem(logs.lastIndex)
        }
    }

    Surface(
        modifier = Modifier
            .width(336.dp)
            .height(256.dp)
            .shadow(16.dp, RoundedCornerShape(16.dp))
            .border(
                width = 1.2.dp,
                brush = Brush.linearGradient(
                    listOf(Color(0xFF38BDF8), Color(0xFFA855F7), Color(0xFF30363D))
                ),
                shape = RoundedCornerShape(16.dp)
            ),
        shape = RoundedCornerShape(16.dp),
        color = Color(0xF50B0F17)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Header Bar ala Terminal Studio
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.horizontalGradient(
                            listOf(Color(0xFF161B26), Color(0xFF1E1B36))
                        )
                    )
                    .pointerInput(Unit) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            onDrag(dragAmount.x, dragAmount.y)
                        }
                    }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(modifier = Modifier.size(9.dp).clip(CircleShape).background(Color(0xFFFF5F56)))
                Spacer(modifier = Modifier.width(5.dp))
                Box(modifier = Modifier.size(9.dp).clip(CircleShape).background(Color(0xFFFFBD2E)))
                Spacer(modifier = Modifier.width(5.dp))
                Box(modifier = Modifier.size(9.dp).clip(CircleShape).background(Color(0xFF27C93F)))
                Spacer(modifier = Modifier.width(9.dp))

                Text(
                    text = if (isRunning) "autoclip@fiha:~ [$statusText]" else "autoclip@fiha:~ [ready]",
                    color = Color(0xFFE2E8F0),
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )

                if (isRunning) {
                    CircularProgressIndicator(
                        color = Color(0xFF38BDF8),
                        strokeWidth = 1.8.dp,
                        modifier = Modifier.size(12.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }

                // Tombol Clear Log
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0x22FFFFFF))
                        .clickable { onClear() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.DeleteSweep,
                        contentDescription = "Bersihkan Log",
                        tint = Color(0xFF94A3B8),
                        modifier = Modifier.size(14.dp)
                    )
                }

                Spacer(modifier = Modifier.width(6.dp))

                // Tombol Minimize
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0x3338BDF8))
                        .clickable { onMinimize() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Remove,
                        contentDescription = "Minimize",
                        tint = Color(0xFF38BDF8),
                        modifier = Modifier.size(15.dp)
                    )
                }
            }

            HorizontalDivider(color = Color(0xFF262C3A), thickness = 1.dp)

            if (logs.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Default.Terminal,
                            contentDescription = null,
                            tint = Color(0xFF475569),
                            modifier = Modifier.size(26.dp)
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "$ menunggu proses AutoClip selesai rekam...",
                            color = Color(0xFF64748B),
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    itemsIndexed(logs) { _, line ->
                        val lineColor = when {
                            "[ERROR" in line || "[GAGAL" in line -> Color(0xFFFF7B72)
                            "[WARN" in line || "[ROLLING" in line -> Color(0xFFFBBF24)
                            "[OK]" in line || "100% OK" in line || "SELESAI" in line -> Color(0xFF4ADE80)
                            line.startsWith("[1/5]") || line.startsWith("[2/5]") ||
                                    line.startsWith("[3/5]") || line.startsWith("[4/5]") ||
                                    line.startsWith("[5/5]") -> Color(0xFF38BDF8)
                            line.startsWith("===") -> Color(0xFFC084FC)
                            else -> Color(0xFFCBD5E1)
                        }
                        Text(
                            text = line,
                            color = lineColor,
                            fontSize = 10.5.sp,
                            lineHeight = 14.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
            }
        }
    }
}
