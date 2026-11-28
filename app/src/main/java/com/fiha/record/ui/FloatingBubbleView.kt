package com.fiha.record.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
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
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

enum class BubbleEdge {
    LEFT, RIGHT, TOP, BOTTOM
}

@Composable
fun FullscreenFloatingOverlay(
    bubbleX: Float,
    bubbleY: Float,
    currentEdge: BubbleEdge,
    isRecording: Boolean,
    recordingDurationSeconds: Long,
    onDrag: (Float, Float) -> Unit,
    onStartRecording: () -> Unit,
    onStopRecording: () -> Unit,
    onToggleAreaSelect: () -> Unit,
    onClose: () -> Unit
) {
    var isExpanded by remember { mutableStateOf(false) }

    fun formatDuration(seconds: Long): String {
        val m = seconds / 60
        val s = seconds % 60
        return String.format("%02d:%02d", m, s)
    }

    val isHorizontal = currentEdge == BubbleEdge.TOP || currentEdge == BubbleEdge.BOTTOM

    // Overlay tak terlihat di seluruh layar: TIDAK ADA WINDOW KECIL YANG BISA MELOMPAT!
    Box(
        modifier = Modifier.fillMaxSize()
    ) {
        // Kontainer Floating Bubble yang ditempatkan secara bebas di koordinat (bubbleX, bubbleY)
        Box(
            modifier = Modifier
                .offset { IntOffset(bubbleX.roundToInt(), bubbleY.roundToInt()) }
                .wrapContentSize()
        ) {
            when (currentEdge) {
                BubbleEdge.LEFT -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        BubbleMainButton(
                            isRecording = isRecording,
                            recordingDurationSeconds = recordingDurationSeconds,
                            formatDuration = ::formatDuration,
                            onStop = onStopRecording,
                            onToggleExpand = { isExpanded = !isExpanded },
                            onDrag = onDrag
                        )
                        MenuActions(
                            visible = isExpanded && !isRecording,
                            isHorizontal = isHorizontal,
                            onArea = {
                                isExpanded = false
                                onToggleAreaSelect()
                            },
                            onClose = {
                                isExpanded = false
                                onClose()
                            }
                        )
                    }
                }
                BubbleEdge.TOP -> {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        BubbleMainButton(
                            isRecording = isRecording,
                            recordingDurationSeconds = recordingDurationSeconds,
                            formatDuration = ::formatDuration,
                            onStop = onStopRecording,
                            onToggleExpand = { isExpanded = !isExpanded },
                            onDrag = onDrag
                        )
                        MenuActions(
                            visible = isExpanded && !isRecording,
                            isHorizontal = isHorizontal,
                            onArea = {
                                isExpanded = false
                                onToggleAreaSelect()
                            },
                            onClose = {
                                isExpanded = false
                                onClose()
                            }
                        )
                    }
                }
                BubbleEdge.RIGHT -> {
                    // Di tepi kanan: Menu di kiri, tombol utama tetap di kanan (posisi X tidak berubah!)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        MenuActions(
                            visible = isExpanded && !isRecording,
                            isHorizontal = isHorizontal,
                            onArea = {
                                isExpanded = false
                                onToggleAreaSelect()
                            },
                            onClose = {
                                isExpanded = false
                                onClose()
                            }
                        )
                        BubbleMainButton(
                            isRecording = isRecording,
                            recordingDurationSeconds = recordingDurationSeconds,
                            formatDuration = ::formatDuration,
                            onStop = onStopRecording,
                            onToggleExpand = { isExpanded = !isExpanded },
                            onDrag = onDrag
                        )
                    }
                }
                BubbleEdge.BOTTOM -> {
                    // Di tepi bawah: Menu di atas, tombol utama tetap di bawah
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        MenuActions(
                            visible = isExpanded && !isRecording,
                            isHorizontal = isHorizontal,
                            onArea = {
                                isExpanded = false
                                onToggleAreaSelect()
                            },
                            onClose = {
                                isExpanded = false
                                onClose()
                            }
                        )
                        BubbleMainButton(
                            isRecording = isRecording,
                            recordingDurationSeconds = recordingDurationSeconds,
                            formatDuration = ::formatDuration,
                            onStop = onStopRecording,
                            onToggleExpand = { isExpanded = !isExpanded },
                            onDrag = onDrag
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BubbleMainButton(
    isRecording: Boolean,
    recordingDurationSeconds: Long,
    formatDuration: (Long) -> String,
    onStop: () -> Unit,
    onToggleExpand: () -> Unit,
    onDrag: (Float, Float) -> Unit
) {
    if (isRecording) {
        Surface(
            modifier = Modifier
                .height(30.dp)
                .shadow(4.dp, RoundedCornerShape(15.dp))
                .clickable { onStop() },
            shape = RoundedCornerShape(15.dp),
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
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = formatDuration(recordingDurationSeconds),
                    color = Color.White,
                    fontSize = 11.sp
                )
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
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        onDrag(dragAmount.x, dragAmount.y)
                    }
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

@Composable
private fun MenuActions(
    visible: Boolean,
    isHorizontal: Boolean,
    onArea: () -> Unit,
    onClose: () -> Unit
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + scaleIn(),
        exit = fadeOut() + scaleOut()
    ) {
        if (isHorizontal) {
            Row(
                modifier = Modifier
                    .background(Color(0xEE1E1E1E), RoundedCornerShape(16.dp))
                    .padding(horizontal = 6.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SmallFloatingActionButton(
                    onClick = onArea,
                    containerColor = Color(0xFF6750A4),
                    contentColor = Color.White,
                    modifier = Modifier.size(30.dp)
                ) {
                    Icon(Icons.Default.Crop, contentDescription = "Pilih Area", modifier = Modifier.size(16.dp))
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
            Column(
                modifier = Modifier
                    .background(Color(0xEE1E1E1E), RoundedCornerShape(16.dp))
                    .padding(vertical = 6.dp, horizontal = 3.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SmallFloatingActionButton(
                    onClick = onArea,
                    containerColor = Color(0xFF6750A4),
                    contentColor = Color.White,
                    modifier = Modifier.size(30.dp)
                ) {
                    Icon(Icons.Default.Crop, contentDescription = "Pilih Area", modifier = Modifier.size(16.dp))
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
}
