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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun FloatingBubbleView(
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

    Box(
        modifier = Modifier
            .wrapContentSize()
            .pointerInput(Unit) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    onDrag(dragAmount.x, dragAmount.y)
                }
            }
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // Menu aksi saat di-expand (hanya muncul jika tidak sedang merekam)
            AnimatedVisibility(
                visible = isExpanded && !isRecording,
                enter = fadeIn() + scaleIn(),
                exit = fadeOut() + scaleOut()
            ) {
                Column(
                    modifier = Modifier
                        .background(Color(0xDD1F1F1F), CircleShape)
                        .padding(vertical = 6.dp, horizontal = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    // Tombol Pilih Area
                    SmallFloatingActionButton(
                        onClick = {
                            isExpanded = false
                            onToggleAreaSelect()
                        },
                        containerColor = Color(0xFF6750A4),
                        contentColor = Color.White,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(Icons.Default.Crop, contentDescription = "Pilih Area", modifier = Modifier.size(20.dp))
                    }

                    // Tombol Tutup / Kill Bubble
                    SmallFloatingActionButton(
                        onClick = {
                            isExpanded = false
                            onClose()
                        },
                        containerColor = Color(0xFFB3261E),
                        contentColor = Color.White,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Tutup", modifier = Modifier.size(20.dp))
                    }
                }
            }

            // Tombol Bubble Utama (Lebih ringkas & dinamis saat merekam)
            if (isRecording) {
                // Tampilan Pill Timer saat merekam: [ 🔴 Stop | 00:15 ]
                Surface(
                    modifier = Modifier
                        .height(38.dp)
                        .shadow(6.dp, RoundedCornerShape(19.dp))
                        .clickable { onStopRecording() },
                    shape = RoundedCornerShape(19.dp),
                    color = Color(0xE6B3261E),
                    tonalElevation = 4.dp
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Stop,
                            contentDescription = "Stop Record",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = formatDuration(recordingDurationSeconds),
                            color = Color.White,
                            fontSize = 13.sp
                        )
                    }
                }
            } else {
                // Tombol Bubble Normal: Ukuran pas (46 dp)
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .shadow(6.dp, CircleShape)
                        .clip(CircleShape)
                        .background(Color(0xFF2196F3))
                        .clickable { isExpanded = !isExpanded },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Videocam,
                        contentDescription = "Menu / Rekam",
                        tint = Color.White,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }
        }
    }
}
