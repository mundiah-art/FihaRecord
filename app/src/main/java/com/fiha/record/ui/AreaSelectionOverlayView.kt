package com.fiha.record.ui

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fiha.record.model.AspectRatioOption
import kotlin.math.roundToInt

private const val AREA_PREFS_NAME = "fiha_record_prefs"
private const val KEY_AREA_RATIO = "area_ratio"
private const val KEY_AREA_WIDTH = "area_width"
private const val KEY_AREA_HEIGHT = "area_height"
private const val KEY_AREA_OFFSET_X = "area_offset_x"
private const val KEY_AREA_OFFSET_Y = "area_offset_y"

@Composable
fun AreaSelectionOverlayView(
    onDismiss: () -> Unit,
    onStartRecordingArea: (x: Int, y: Int, width: Int, height: Int) -> Unit
) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences(AREA_PREFS_NAME, Context.MODE_PRIVATE) }
    val configuration = LocalConfiguration.current
    val density = LocalDensity.current

    val screenWidthPx = with(density) { configuration.screenWidthDp.dp.toPx() }
    val screenHeightPx = with(density) { configuration.screenHeightDp.dp.toPx() }

    val defaultHeightPx = (screenWidthPx / (9f / 16f)).coerceAtMost(screenHeightPx)
    val defaultOffsetY = ((screenHeightPx - defaultHeightPx) / 2f).coerceAtLeast(0f)

    var selectedRatio by remember {
        val savedRatioName = prefs.getString(KEY_AREA_RATIO, AspectRatioOption.RATIO_9_16.name)
        val initialRatio = AspectRatioOption.entries.find { it.name == savedRatioName } ?: AspectRatioOption.RATIO_9_16
        mutableStateOf(initialRatio)
    }
    var boxWidthPx by remember {
        val savedW = prefs.getFloat(KEY_AREA_WIDTH, screenWidthPx)
        mutableStateOf(savedW.coerceIn(150f, screenWidthPx))
    }
    var boxHeightPx by remember {
        val savedH = prefs.getFloat(KEY_AREA_HEIGHT, defaultHeightPx)
        mutableStateOf(savedH.coerceIn(150f, screenHeightPx))
    }

    var offsetX by remember {
        val savedX = prefs.getFloat(KEY_AREA_OFFSET_X, 0f)
        mutableStateOf(savedX.coerceIn(0f, (screenWidthPx - boxWidthPx).coerceAtLeast(0f)))
    }
    var offsetY by remember {
        val savedY = prefs.getFloat(KEY_AREA_OFFSET_Y, defaultOffsetY)
        mutableStateOf(savedY.coerceIn(0f, (screenHeightPx - boxHeightPx).coerceAtLeast(0f)))
    }

    fun saveAreaState() {
        prefs.edit()
            .putString(KEY_AREA_RATIO, selectedRatio.name)
            .putFloat(KEY_AREA_WIDTH, boxWidthPx)
            .putFloat(KEY_AREA_HEIGHT, boxHeightPx)
            .putFloat(KEY_AREA_OFFSET_X, offsetX)
            .putFloat(KEY_AREA_OFFSET_Y, offsetY)
            .apply()
    }

    // Menyimpan koordinat fisik layar (termasuk offset status bar) agar crop 100% akurat
    var actualScreenPos by remember { mutableStateOf(Offset.Zero) }
    var actualSizePx by remember { mutableStateOf(IntSize.Zero) }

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
        saveAreaState()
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
    val gridLineColor = Color(0x66E53935)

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
                .onGloballyPositioned { coords ->
                    actualScreenPos = coords.positionOnScreen()
                    actualSizePx = coords.size
                }
                .border(1.5.dp, redColor, RoundedCornerShape(4.dp))
                .background(Color.Transparent)
                // Gesture drag di tengah kotak untuk menggeser posisi
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDrag = { change, dragAmount ->
                            change.consume()
                            offsetX = (offsetX + dragAmount.x).coerceIn(0f, (screenWidthPx - boxWidthPx).coerceAtLeast(0f))
                            offsetY = (offsetY + dragAmount.y).coerceIn(0f, (screenHeightPx - boxHeightPx).coerceAtLeast(0f))
                        },
                        onDragEnd = { saveAreaState() },
                        onDragCancel = { saveAreaState() }
                    )
                }
        ) {
            // Garis Kisi Bantu (2 Vertikal & 2 Horizontal)
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val strokeWidth = 1.dp.toPx()

                drawLine(gridLineColor, Offset(w / 3f, 0f), Offset(w / 3f, h), strokeWidth)
                drawLine(gridLineColor, Offset(2f * w / 3f, 0f), Offset(2f * w / 3f, h), strokeWidth)
                drawLine(gridLineColor, Offset(0f, h / 3f), Offset(w, h / 3f), strokeWidth)
                drawLine(gridLineColor, Offset(0f, 2f * h / 3f), Offset(w, 2f * h / 3f), strokeWidth)
            }

            // ================= 4 KOTAK HANDLE RESIZE DI TIAP SUDUT =================

            // 1. POJOK KIRI ATAS (TOP-START)
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .align(Alignment.TopStart)
                    .background(redColor, RoundedCornerShape(2.dp))
                    .pointerInput(selectedRatio) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            val deltaX = dragAmount.x
                            val newW = boxWidthPx - deltaX
                            if (newW in 150f..screenWidthPx) {
                                boxWidthPx = newW
                                offsetX = (offsetX + deltaX).coerceAtLeast(0f)
                                if (selectedRatio == AspectRatioOption.FREE) {
                                    val deltaY = dragAmount.y
                                    boxHeightPx = (boxHeightPx - deltaY).coerceIn(150f, screenHeightPx)
                                    offsetY = (offsetY + deltaY).coerceAtLeast(0f)
                                } else {
                                    val oldH = boxHeightPx
                                    boxHeightPx = boxWidthPx / selectedRatio.ratio!!
                                    offsetY = (offsetY + (oldH - boxHeightPx)).coerceAtLeast(0f)
                                }
                            }
                            clampBounds()
                        }
                    }
            )

            // 2. POJOK KANAN ATAS (TOP-END)
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .align(Alignment.TopEnd)
                    .background(redColor, RoundedCornerShape(2.dp))
                    .pointerInput(selectedRatio) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            val deltaX = dragAmount.x
                            boxWidthPx = (boxWidthPx + deltaX).coerceIn(150f, screenWidthPx - offsetX)
                            if (selectedRatio == AspectRatioOption.FREE) {
                                val deltaY = dragAmount.y
                                boxHeightPx = (boxHeightPx - deltaY).coerceIn(150f, screenHeightPx)
                                offsetY = (offsetY + deltaY).coerceAtLeast(0f)
                            } else {
                                val oldH = boxHeightPx
                                boxHeightPx = boxWidthPx / selectedRatio.ratio!!
                                offsetY = (offsetY + (oldH - boxHeightPx)).coerceAtLeast(0f)
                            }
                            clampBounds()
                        }
                    }
            )

            // 3. POJOK KIRI BAWAH (BOTTOM-START)
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .align(Alignment.BottomStart)
                    .background(redColor, RoundedCornerShape(2.dp))
                    .pointerInput(selectedRatio) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            val deltaX = dragAmount.x
                            val newW = boxWidthPx - deltaX
                            if (newW in 150f..screenWidthPx) {
                                boxWidthPx = newW
                                offsetX = (offsetX + deltaX).coerceAtLeast(0f)
                                if (selectedRatio == AspectRatioOption.FREE) {
                                    boxHeightPx = (boxHeightPx + dragAmount.y).coerceIn(150f, screenHeightPx - offsetY)
                                } else {
                                    boxHeightPx = boxWidthPx / selectedRatio.ratio!!
                                }
                            }
                            clampBounds()
                        }
                    }
            )

            // 4. POJOK KANAN BAWAH (BOTTOM-END)
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .align(Alignment.BottomEnd)
                    .background(redColor, RoundedCornerShape(2.dp))
                    .pointerInput(selectedRatio) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            boxWidthPx = (boxWidthPx + dragAmount.x).coerceIn(150f, screenWidthPx - offsetX)
                            if (selectedRatio == AspectRatioOption.FREE) {
                                boxHeightPx = (boxHeightPx + dragAmount.y).coerceIn(150f, screenHeightPx - offsetY)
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

                    IconButton(
                        onClick = {
                            saveAreaState()
                            onDismiss()
                        },
                        modifier = Modifier.size(30.dp)
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Tutup", tint = Color.White)
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                Button(
                    onClick = {
                        saveAreaState()
                        val finalX = if (actualSizePx.width > 0) actualScreenPos.x.roundToInt() else offsetX.roundToInt()
                        val finalY = if (actualSizePx.height > 0) actualScreenPos.y.roundToInt() else offsetY.roundToInt()
                        val finalW = if (actualSizePx.width > 0) actualSizePx.width else boxWidthPx.roundToInt()
                        val finalH = if (actualSizePx.height > 0) actualSizePx.height else boxHeightPx.roundToInt()
                        onStartRecordingArea(finalX, finalY, finalW, finalH)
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
