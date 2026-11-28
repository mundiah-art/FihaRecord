package com.fiha.record.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fiha.record.model.AspectRatioOption
import kotlin.math.roundToInt

@Composable
fun AreaSelectionOverlayView(
    onDismiss: () -> Unit,
    onStartRecordingArea: (x: Int, y: Int, width: Int, height: Int) -> Unit
) {
    var offsetX by remember { mutableStateOf(100f) }
    var offsetY by remember { mutableStateOf(200f) }
    var boxWidth by remember { mutableStateOf(600f) }
    var boxHeight by remember { mutableStateOf(1066f) } // default ~9:16
    var selectedRatio by remember { mutableStateOf(AspectRatioOption.RATIO_9_16) }

    fun applyRatio(newWidth: Float, ratio: AspectRatioOption) {
        boxWidth = newWidth.coerceIn(200f, 1080f)
        if (ratio.ratio != null) {
            boxHeight = boxWidth / ratio.ratio
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0x33000000)) // Semi-transparan di seluruh layar
    ) {
        // Kotak Area Seleksi yang bisa di-drag
        Box(
            modifier = Modifier
                .offset { IntOffset(offsetX.roundToInt(), offsetY.roundToInt()) }
                .size(width = (boxWidth / 2.5f).dp, height = (boxHeight / 2.5f).dp)
                .border(2.dp, Color(0xFF00FF66), RoundedCornerShape(8.dp))
                .background(Color.Transparent)
                .pointerInput(Unit) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        offsetX += dragAmount.x
                        offsetY += dragAmount.y
                    }
                }
        ) {
            // Resize Handle di pojok kanan bawah
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .align(Alignment.BottomEnd)
                    .background(Color(0xFF00FF66), CircleShape)
                    .pointerInput(selectedRatio) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            val newW = boxWidth + dragAmount.x * 2f
                            if (selectedRatio == AspectRatioOption.FREE) {
                                boxWidth = newW.coerceIn(200f, 1080f)
                                boxHeight = (boxHeight + dragAmount.y * 2f).coerceIn(200f, 1920f)
                            } else {
                                applyRatio(newW, selectedRatio)
                            }
                        }
                    }
            )
        }

        // Toolbar Kontrol Rasio & Tombol Record di bagian atas
        Surface(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 40.dp),
            shape = RoundedCornerShape(16.dp),
            color = Color(0xEE1E1E1E),
            tonalElevation = 6.dp
        ) {
            Column(
                modifier = Modifier.padding(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Baris Pilihan Rasio
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AspectRatioOption.entries.forEach { option ->
                        FilterChip(
                            selected = selectedRatio == option,
                            onClick = {
                                selectedRatio = option
                                if (option != AspectRatioOption.FREE) {
                                    applyRatio(boxWidth, option)
                                }
                            },
                            label = { Text(option.label, fontSize = 12.sp) }
                        )
                    }

                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Tutup Area", tint = Color.White)
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                // Tombol Mulai Rekam Area Terpilih
                Button(
                    onClick = {
                        onStartRecordingArea(
                            offsetX.toInt(),
                            offsetY.toInt(),
                            boxWidth.toInt(),
                            boxHeight.toInt()
                        )
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFB3261E))
                ) {
                    Icon(Icons.Default.FiberManualRecord, contentDescription = null, tint = Color.White)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Rekam Area Ini", color = Color.White)
                }
            }
        }
    }
}
