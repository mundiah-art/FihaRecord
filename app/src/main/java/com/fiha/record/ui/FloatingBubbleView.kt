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
    onExpandChanged: (isExpanded: Boolean) -> Unit,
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

    // Tombol Bubble Utama (Pusat jangkar)
    val bubbleMain = @Composable {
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
                    .clickable {
                        isExpanded = !isExpanded
                        onExpandChanged(isExpanded)
                    },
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

    // Menu Aksi Expand
    val menuActions = @Composable {
        AnimatedVisibility(
            visible = isExpanded && !isRecording,
            enter = fadeIn() + scaleIn(),
            exit = fadeOut() + scaleOut()
        ) {
            if (isHorizontal) {
                Row(
                    modifier = Modifier
                        .background(Color(0xDD1F1F1F), RoundedCornerShape(18.dp))
                        .padding(horizontal = 6.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SmallFloatingActionButton(
                        onClick = {
                            isExpanded = false
                            onExpandChanged(false)
                            onToggleAreaSelect()
                        },
                        containerColor = Color(0xFF6750A4),
                        contentColor = Color.White,
                        modifier = Modifier.size(30.dp)
                    ) {
                        Icon(Icons.Default.Crop, contentDescription = "Pilih Area", modifier = Modifier.size(16.dp))
                    }

                    SmallFloatingActionButton(
                        onClick = {
                            isExpanded = false
                            onExpandChanged(false)
                            onClose()
                        },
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
                        .background(Color(0xDD1F1F1F), RoundedCornerShape(18.dp))
                        .padding(vertical = 6.dp, horizontal = 3.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SmallFloatingActionButton(
                        onClick = {
                            isExpanded = false
                            onExpandChanged(false)
                            onToggleAreaSelect()
                        },
                        containerColor = Color(0xFF6750A4),
                        contentColor = Color.White,
                        modifier = Modifier.size(30.dp)
                    ) {
                        Icon(Icons.Default.Crop, contentDescription = "Pilih Area", modifier = Modifier.size(16.dp))
                    }

                    SmallFloatingActionButton(
                        onClick = {
                            isExpanded = false
                            onExpandChanged(false)
                            onClose()
                        },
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

    // Box Utama: Drag gesture ditautkan ke sini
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
        when (currentEdge) {
            BubbleEdge.LEFT -> {
                // Di sisi kiri: Bubble tetap di kiri (posisi tetap), menu expand ke arah kanan
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    bubbleMain()
                    menuActions()
                }
            }
            BubbleEdge.TOP -> {
                // Di sisi atas: Bubble tetap di atas (posisi tetap), menu expand ke arah bawah
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    bubbleMain()
                    menuActions()
                }
            }
            BubbleEdge.RIGHT -> {
                // Di sisi kanan: Bubble tetap di paling kanan, menu expand ke kiri
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    menuActions()
                    bubbleMain()
                }
            }
            BubbleEdge.BOTTOM -> {
                // Di sisi bawah: Bubble tetap di paling bawah, menu expand ke atas
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    menuActions()
                    bubbleMain()
                }
            }
        }
    }
}
