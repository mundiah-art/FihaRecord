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

enum class BubbleEdge {
    LEFT, RIGHT, TOP, BOTTOM
}

@Composable
fun FloatingBubbleView(
    isRecording: Boolean,
    recordingDurationSeconds: Long,
    currentEdge: BubbleEdge,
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

    // Area sentuh 80x80 dp yang tetap diam posisinya, dengan bulatan tepat di tengah
    Box(
        modifier = Modifier
            .size(80.dp)
            .pointerInput(Unit) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    onDrag(dragAmount.x, dragAmount.y)
                }
            }
    ) {
        // Menu Aksi Melayang di sekitar tombol utama (menggunakan Box Alignment)
        val menuAlignment = when (currentEdge) {
            BubbleEdge.LEFT -> Alignment.CenterEnd
            BubbleEdge.RIGHT -> Alignment.CenterStart
            BubbleEdge.TOP -> Alignment.BottomCenter
            BubbleEdge.BOTTOM -> Alignment.TopCenter
        }

        AnimatedVisibility(
            visible = isExpanded && !isRecording,
            enter = fadeIn() + scaleIn(),
            exit = fadeOut() + scaleOut(),
            modifier = Modifier.align(menuAlignment)
        ) {
            if (isHorizontal) {
                Row(
                    modifier = Modifier
                        .background(Color(0xEE1F1F1F), RoundedCornerShape(16.dp))
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    SmallFloatingActionButton(
                        onClick = {
                            isExpanded = false
                            onToggleAreaSelect()
                        },
                        containerColor = Color(0xFF6750A4),
                        contentColor = Color.White,
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(Icons.Default.Crop, contentDescription = "Pilih Area", modifier = Modifier.size(15.dp))
                    }

                    SmallFloatingActionButton(
                        onClick = {
                            isExpanded = false
                            onClose()
                        },
                        containerColor = Color(0xFFB3261E),
                        contentColor = Color.White,
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Tutup", modifier = Modifier.size(15.dp))
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .background(Color(0xEE1F1F1F), RoundedCornerShape(16.dp))
                        .padding(vertical = 4.dp, horizontal = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    SmallFloatingActionButton(
                        onClick = {
                            isExpanded = false
                            onToggleAreaSelect()
                        },
                        containerColor = Color(0xFF6750A4),
                        contentColor = Color.White,
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(Icons.Default.Crop, contentDescription = "Pilih Area", modifier = Modifier.size(15.dp))
                    }

                    SmallFloatingActionButton(
                        onClick = {
                            isExpanded = false
                            onClose()
                        },
                        containerColor = Color(0xFFB3261E),
                        contentColor = Color.White,
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Tutup", modifier = Modifier.size(15.dp))
                    }
                }
            }
        }

        // Tombol Bulatan Utama: Selalu berada tepat di CENTER Box (100% DIAM dan STABIL)
        Box(
            modifier = Modifier.align(Alignment.Center)
        ) {
            if (isRecording) {
                Surface(
                    modifier = Modifier
                        .height(30.dp)
                        .shadow(4.dp, RoundedCornerShape(15.dp))
                        .clickable { onStopRecording() },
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
                        .clickable { isExpanded = !isExpanded },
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
    }
}
