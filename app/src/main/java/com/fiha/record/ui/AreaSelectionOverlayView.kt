package com.fiha.record.ui

import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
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
    val configuration = LocalConfiguration.current
    val density = LocalDensity.current

    val screenWidthPx = with(density) { configuration.screenWidthDp.dp.toPx() }
    val screenHeightPx = with(density) { configuration.screenHeightDp.dp.toPx() }

    // DEFAULT 9:16 dan langsung selebar layar
    var boxWidthPx by remember { mutableStateOf(screenWidthPx) }
    var selectedRatio by remember { mutableStateOf(AspectRatioOption.RATIO_9_16) }
    var boxHeightPx by remember {
        mutableStateOf(
            (screenWidthPx / (9f / 16f)).coerceAtMost(screenHeightPx)
        )
    }

    var offsetX by remember { mutableStateOf(0f) }
    var offsetY by remember { mutableStateOf(((screenHeightPx - boxHeightPx) / 2f).coerceAtLeast(0f)) }

    fun clampBounds() {
        val maxW = screenWidthPx
        val maxH = screenHeightPx

        boxWidthPx = boxWidthPx.coerceIn(150f, maxW)
        if (selectedRatio.ratio != null) {
            boxHeightPx = (boxWidthPx / selectedRatio.ratio!!).coerceIn(150f, maxH)
            if (boxHeightPx >= maxH) {
                boxWidthPx = boxHeightPx * selectedRatio.ratio!!
            }
        } else {
            boxHeightPx = boxHeightPx.coerceIn(150f, maxH)
        }

        offsetX = offsetX.coerceIn(0f, (screenWidthPx - boxWidthPx).coerceAtLeast(0f))
        offsetY = offsetY.coerceIn(0f, (screenHeightPx - boxHeightPx).coerceAtLeast(0f))
    }

    fun applyRatio(ratio: AspectRatioOption) {
        selectedRatio = ratio
        if (ratio.ratio != null) {
            boxWidthPx = screenWidthPx
            boxHeightPx = (boxWidthPx / ratio.ratio!!).coerceAtMost(screenHeightPx)
            offsetX = 0f
            offsetY = ((screenHeightPx - boxHeightPx) / 2f).coerceAtLeast(0f)
        }
        clampBounds()
    }

    val redColor = Color(0xFFE53935)
    val gridLineColor = Color(0x66E53935) // Garis bantu semi-transparan elegan

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0x33000000))
    ) {
        // Kotak Area Seleksi
        Box(
            modifier = Modifier
                .offset { IntOffset(offsetX.roundToInt(), offsetY.roundToInt()) }
                .size(
                    width = with(density) { boxWidthPx.toDp() },
                    height = with(density) { boxHeightPx.toDp() }
                )
                .border(1.5.dp, redColor, RoundedCornerShape(4.dp)) // Garis merah lebih tipis
                .background(Color.Transparent)
                .pointerInput(Unit) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        offsetX = (offsetX + dragAmount.x).coerceIn(0f, (screenWidthPx - boxWidthPx).coerceAtLeast(0f))
                        offsetY = (offsetY + dragAmount.y).coerceIn(0f, (screenHeightPx - boxHeightPx).coerceAtLeast(0f))
                    }
                }
        ) {
            // Garis Bantu Kamera (Rule of Thirds: 2 Vertikal & 2 Horizontal)
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height

                val strokeWidth = 1.dp.toPx()

                // 2 Garis Vertikal (1/3 dan 2/3)
                drawLine(
                    color = gridLineColor,
                    start = Offset(w / 3f, 0f),
                    end = Offset(w / 3f, h),
                    strokeWidth = strokeWidth
                )
                drawLine(
                    color = gridLineColor,
                    start = Offset(2f * w / 3f, 0f),
                    end = Offset(2f * w / 3f, h),
                    strokeWidth = strokeWidth
                )

                // 2 Garis Horizontal (1/3 dan 2/3)
                drawLine(
                    color = gridLineColor,
                    start = Offset(0f, h / 3f),
                    end = Offset(w, h / 3f),
                    strokeWidth = strokeWidth
                )
                drawLine(
                    color = gridLineColor,
                    start = Offset(0f, 2f * h / 3f),
                    end = Offset(w, 2f * h / 3f),
                    strokeWidth = strokeWidth
                )
            }

            // Handle Resize di sudut kanan bawah (warna merah serasi)
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .align(Alignment.BottomEnd)
                    .background(redColor, CircleShape)
                    .pointerInput(selectedRatio) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            boxWidthPx += dragAmount.x
                            if (selectedRatio == AspectRatioOption.FREE) {
                                boxHeightPx += dragAmount.y
                            } else {
                                boxHeightPx = boxWidthPx / selectedRatio.ratio!!
                            }
                            clampBounds()
                        }
                    }
            )
        }

        // Toolbar Kontrol Rasio & Tombol Record
        Surface(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 48.dp, start = 16.dp, end = 16.dp),
            shape = RoundedCornerShape(16.dp),
            color = Color(0xEE1E1E1E),
            tonalElevation = 6.dp
        ) {
            Column(
                modifier = Modifier.padding(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AspectRatioOption.entries.forEach { option ->
                        FilterChip(
                            selected = selectedRatio == option,
                            onClick = { applyRatio(option) },
                            label = { Text(option.label, fontSize = 11.sp) }
                        )
                    }

                    IconButton(onClick = onDismiss, modifier = Modifier.size(30.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Tutup", tint = Color.White)
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                Button(
                    onClick = {
                        onStartRecordingArea(
                            offsetX.toInt(),
                            offsetY.toInt(),
                            boxWidthPx.toInt(),
                            boxHeightPx.toInt()
                        )
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = redColor),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 5.dp)
                ) {
                    Icon(Icons.Default.FiberManualRecord, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Rekam Area Ini", color = Color.White, fontSize = 12.sp)
                }
            }
        }
    }
}
