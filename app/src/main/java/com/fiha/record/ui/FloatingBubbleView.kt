package com.fiha.record.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

enum class BubbleEdge {
    LEFT, RIGHT, TOP, BOTTOM
}

/**
 * Komponen khusus HANYA untuk Bulatan Utama / Timer.
 * Dipasang di WindowManager independen sehingga ukurannya tetap dan 100% mustahil bergeser/melompat!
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
    onStopRecording: () -> Unit,
    onDrag: (Float, Float) -> Unit,
    onDragEnd: () -> Unit
) {
    fun formatMinutes(seconds: Long): String = String.format("%02d", seconds / 60)
    fun formatSeconds(seconds: Long): String = String.format("%02d", seconds % 60)
    fun formatDuration(seconds: Long): String = String.format("%02d:%02d", seconds / 60, seconds % 60)

    val isHorizontalEdge = currentEdge == BubbleEdge.TOP || currentEdge == BubbleEdge.BOTTOM

    if (isProcessingAutoClip) {
        Surface(
            modifier = Modifier
                .height(32.dp)
                .shadow(6.dp, RoundedCornerShape(16.dp))
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDrag = { change, dragAmount ->
                            change.consume()
                            onDrag(dragAmount.x, dragAmount.y)
                        },
                        onDragEnd = { onDragEnd() },
                        onDragCancel = { onDragEnd() }
                    )
                },
            shape = RoundedCornerShape(16.dp),
            color = Color(0xEE6750A4),
            tonalElevation = 6.dp
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                CircularProgressIndicator(
                    color = Color.White,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = autoClipStatusText.ifBlank { "AutoClip..." },
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    } else if (countdownRemaining > 0) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .shadow(6.dp, CircleShape)
                .clip(CircleShape)
                .background(Color(0xFFE53935))
                .clickable { onStopRecording() },
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = countdownRemaining.toString(),
                color = Color.White,
                fontSize = 18.sp,
                fontWeight = FontWeight.ExtraBold
            )
        }
    } else if (isRecording) {
        if (isHorizontalEdge) {
            // Di tepi ATAS / BAWAH: Kapsul Timer HORIZONTAL
            Surface(
                modifier = Modifier
                    .height(28.dp)
                    .shadow(4.dp, RoundedCornerShape(14.dp))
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
                shape = RoundedCornerShape(14.dp),
                color = Color(0xE6B3261E),
                tonalElevation = 4.dp
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Stop,
                        contentDescription = "Stop Record",
                        tint = Color.White,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = formatDuration(recordingDurationSeconds),
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        } else {
            // Di tepi KIRI / KANAN: Kapsul Timer VERTIKAL (Ramping menempel di pinggir layar)
            Surface(
                modifier = Modifier
                    .width(28.dp)
                    .shadow(4.dp, RoundedCornerShape(14.dp))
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
                shape = RoundedCornerShape(14.dp),
                color = Color(0xE6B3261E),
                tonalElevation = 4.dp
            ) {
                Column(
                    modifier = Modifier.padding(vertical = 8.dp, horizontal = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Stop,
                        contentDescription = "Stop Record",
                        tint = Color.White,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = formatMinutes(recordingDurationSeconds),
                        color = Color.White,
                        fontSize = 10.sp,
                        lineHeight = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = formatSeconds(recordingDurationSeconds),
                        color = Color.White,
                        fontSize = 10.sp,
                        lineHeight = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    } else {
        Box(
            modifier = Modifier
                .size(36.dp)
                .shadow(4.dp, CircleShape)
                .clip(CircleShape)
                .background(Color(0xFF2196F3))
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
            Icon(
                imageVector = Icons.Default.Videocam,
                contentDescription = "Menu / Rekam",
                tint = Color.White,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

/**
 * Komponen khusus HANYA untuk Menu Expand.
 * Dipasang di WindowManager terpisah yang muncul di samping bulatan utama.
 */
@Composable
fun ExpandedMenuWindowView(
    currentEdge: BubbleEdge,
    onToggleAreaSelect: () -> Unit,
    onOpenSettings: () -> Unit,
    onClose: () -> Unit
) {
    val isHorizontal = currentEdge == BubbleEdge.TOP || currentEdge == BubbleEdge.BOTTOM

    if (isHorizontal) {
        // Posisi ATAS atau BAWAH -> Menu berjajar HORIZONTAL (ke samping)
        Row(
            modifier = Modifier
                .background(Color(0xEE1E1E1E), RoundedCornerShape(18.dp))
                .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SmallFloatingActionButton(
                onClick = onToggleAreaSelect,
                containerColor = Color(0xFF6750A4),
                contentColor = Color.White,
                modifier = Modifier.size(30.dp)
            ) {
                Icon(Icons.Default.Crop, contentDescription = "Pilih Area", modifier = Modifier.size(16.dp))
            }

            SmallFloatingActionButton(
                onClick = onOpenSettings,
                containerColor = Color(0xFF1976D2),
                contentColor = Color.White,
                modifier = Modifier.size(30.dp)
            ) {
                Icon(Icons.Default.Settings, contentDescription = "Pengaturan", modifier = Modifier.size(16.dp))
            }

            SmallFloatingActionButton(
                onClick = onClose,
                containerColor = Color(0xFFB3261E),
                contentColor = Color.White,
                modifier = Modifier.size(30.dp)
            ) {
                Icon(Icons.Default.Close, contentDescription = "Tutup", modifier = Modifier.size(16.dp))
            }
        }
    } else {
        // Posisi KIRI atau KANAN -> Menu berjajar VERTIKAL (atas-bawah)
        Column(
            modifier = Modifier
                .background(Color(0xEE1E1E1E), RoundedCornerShape(18.dp))
                .padding(vertical = 6.dp, horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SmallFloatingActionButton(
                onClick = onToggleAreaSelect,
                containerColor = Color(0xFF6750A4),
                contentColor = Color.White,
                modifier = Modifier.size(30.dp)
            ) {
                Icon(Icons.Default.Crop, contentDescription = "Pilih Area", modifier = Modifier.size(16.dp))
            }

            SmallFloatingActionButton(
                onClick = onOpenSettings,
                containerColor = Color(0xFF1976D2),
                contentColor = Color.White,
                modifier = Modifier.size(30.dp)
            ) {
                Icon(Icons.Default.Settings, contentDescription = "Pengaturan", modifier = Modifier.size(16.dp))
            }

            SmallFloatingActionButton(
                onClick = onClose,
                containerColor = Color(0xFFB3261E),
                contentColor = Color.White,
                modifier = Modifier.size(30.dp)
            ) {
                Icon(Icons.Default.Close, contentDescription = "Tutup", modifier = Modifier.size(16.dp))
            }
        }
    }
}
