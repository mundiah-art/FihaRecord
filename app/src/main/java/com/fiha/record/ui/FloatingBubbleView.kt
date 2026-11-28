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

@Composable
fun FloatingBubbleView(
    isRecording: Boolean,
    onDrag: (Float, Float) -> Unit,
    onStartRecording: () -> Unit,
    onStopRecording: () -> Unit,
    onToggleAreaSelect: () -> Unit,
    onClose: () -> Unit
) {
    var isExpanded by remember { mutableStateOf(false) }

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
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Menu aksi saat di-expand
            AnimatedVisibility(
                visible = isExpanded,
                enter = fadeIn() + scaleIn(),
                exit = fadeOut() + scaleOut()
            ) {
                Column(
                    modifier = Modifier
                        .background(Color(0xDD1F1F1F), CircleShape)
                        .padding(vertical = 8.dp, horizontal = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Tombol Pilih Area
                    SmallFloatingActionButton(
                        onClick = {
                            isExpanded = false
                            onToggleAreaSelect()
                        },
                        containerColor = Color(0xFF6750A4),
                        contentColor = Color.White
                    ) {
                        Icon(Icons.Default.Crop, contentDescription = "Pilih Area")
                    }

                    // Tombol Tutup / Kill Bubble
                    SmallFloatingActionButton(
                        onClick = {
                            isExpanded = false
                            onClose()
                        },
                        containerColor = Color(0xFFB3261E),
                        contentColor = Color.White
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Tutup")
                    }
                }
            }

            // Tombol Bubble Utama (Perekam / Indikator)
            Box(
                modifier = Modifier
                    .size(60.dp)
                    .shadow(8.dp, CircleShape)
                    .clip(CircleShape)
                    .background(if (isRecording) Color(0xFFB3261E) else Color(0xFF2196F3))
                    .clickable {
                        if (isRecording) {
                            onStopRecording()
                        } else {
                            isExpanded = !isExpanded
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                if (isRecording) {
                    Icon(
                        imageVector = Icons.Default.Stop,
                        contentDescription = "Stop Record",
                        tint = Color.White,
                        modifier = Modifier.size(32.dp)
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.Videocam,
                        contentDescription = "Menu / Rekam",
                        tint = Color.White,
                        modifier = Modifier.size(32.dp)
                    )
                }
            }
        }
    }
}
