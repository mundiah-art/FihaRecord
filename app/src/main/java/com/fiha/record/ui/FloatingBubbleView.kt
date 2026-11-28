package com.fiha.record.ui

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
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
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
 * Floating Bubble bergaya Android 16 Material You (Clean Tonal Monochrome, tenang & tidak ramai warna).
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

    if (isProcessingAutoClip) {
        Surface(
            modifier = Modifier
                .height(34.dp)
                .shadow(4.dp, RoundedCornerShape(17.dp))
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
            color = Color(0xFF1E2229)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                CircularProgressIndicator(
                    color = Color(0xFFA8C7FA),
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(13.dp)
                )
                Text(
                    text = autoClipStatusText.ifBlank { "AutoClip..." },
                    color = Color(0xFFE3E3E3),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium
                )
                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF2E333D))
                        .clickable { onToggleExpand() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.MoreVert,
                        contentDescription = "Menu",
                        tint = Color(0xFFC4C7C5),
                        modifier = Modifier.size(13.dp)
                    )
                }
            }
        }
    } else if (countdownRemaining > 0) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .shadow(4.dp, CircleShape)
                .clip(CircleShape)
                .background(Color(0xFF1E2229))
                .border(1.5.dp, Color(0xFFA8C7FA), CircleShape)
                .clickable { onStopRecording() },
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = countdownRemaining.toString(),
                color = Color(0xFFE3E3E3),
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold
            )
        }
    } else if (isRecording) {
        if (isHorizontalEdge) {
            Surface(
                modifier = Modifier
                    .height(28.dp)
                    .shadow(3.dp, RoundedCornerShape(14.dp))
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
                color = Color(0xFF1E2229)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(Color(0xFFF28B82))
                    )
                    Text(
                        text = formatDuration(recordingDurationSeconds),
                        color = Color(0xFFE3E3E3),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        } else {
            Surface(
                modifier = Modifier
                    .width(28.dp)
                    .shadow(3.dp, RoundedCornerShape(14.dp))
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
                color = Color(0xFF1E2229)
            ) {
                Column(
                    modifier = Modifier.padding(vertical = 8.dp, horizontal = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(Color(0xFFF28B82))
                    )
                    Text(
                        text = formatMinutes(recordingDurationSeconds),
                        color = Color(0xFFE3E3E3),
                        fontSize = 10.sp,
                        lineHeight = 11.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = formatSeconds(recordingDurationSeconds),
                        color = Color(0xFFC4C7C5),
                        fontSize = 10.sp,
                        lineHeight = 11.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
    } else {
        // Bulatan Utama Android 16: Tonal Dark Surface + Minimalist Accent Dot
        Box(
            modifier = Modifier
                .size(36.dp)
                .shadow(4.dp, CircleShape)
                .clip(CircleShape)
                .background(Color(0xFF1E2229))
                .border(1.dp, Color(0xFF3C4043), CircleShape)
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
            Box(
                modifier = Modifier
                    .size(18.dp)
                    .clip(CircleShape)
                    .border(1.5.dp, Color(0xFFD3E3FD), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFA8C7FA))
                )
            }
        }
    }
}

/**
 * Menu Expand bergaya Android 16 Quick Settings Pill (Seragam, bersih, monokrom tonal).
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

    val containerMod = Modifier
        .shadow(6.dp, RoundedCornerShape(22.dp))
        .clip(RoundedCornerShape(22.dp))
        .background(Color(0xFF1E2229))
        .border(1.dp, Color(0xFF333740), RoundedCornerShape(22.dp))

    @Composable
    fun TonalMenuButton(
        icon: ImageVector,
        desc: String,
        isDestructive: Boolean = false,
        onClick: () -> Unit
    ) {
        val bg = if (isDestructive) Color(0xFF3C2525) else Color(0xFF2B303A)
        val tint = if (isDestructive) Color(0xFFF28B82) else Color(0xFFD3E3FD)
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(bg)
                .clickable { onClick() },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = desc,
                tint = tint,
                modifier = Modifier.size(16.dp)
            )
        }
    }

    if (isHorizontal) {
        Row(
            modifier = containerMod.padding(horizontal = 6.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            TonalMenuButton(Icons.Outlined.CropFree, "Pilih Area", onClick = onToggleAreaSelect)
            TonalMenuButton(Icons.Outlined.Terminal, "Log Terminal", onClick = onToggleTerminalLog)
            TonalMenuButton(Icons.Outlined.Settings, "Pengaturan", onClick = onOpenSettings)
            TonalMenuButton(Icons.Outlined.Close, "Tutup", isDestructive = true, onClick = onClose)
        }
    } else {
        Column(
            modifier = containerMod.padding(vertical = 6.dp, horizontal = 5.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            TonalMenuButton(Icons.Outlined.CropFree, "Pilih Area", onClick = onToggleAreaSelect)
            TonalMenuButton(Icons.Outlined.Terminal, "Log Terminal", onClick = onToggleTerminalLog)
            TonalMenuButton(Icons.Outlined.Settings, "Pengaturan", onClick = onOpenSettings)
            TonalMenuButton(Icons.Outlined.Close, "Tutup", isDestructive = true, onClick = onClose)
        }
    }
}

/**
 * Jendela Floating Terminal Log bergaya Android 16 Surface (Bersih, netral, mudah dibaca).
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
            .width(332.dp)
            .height(248.dp)
            .shadow(8.dp, RoundedCornerShape(20.dp))
            .border(1.dp, Color(0xFF333740), RoundedCornerShape(20.dp)),
        shape = RoundedCornerShape(20.dp),
        color = Color(0xFF15181E)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF1E2229))
                    .pointerInput(Unit) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            onDrag(dragAmount.x, dragAmount.y)
                        }
                    }
                    .padding(horizontal = 14.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Outlined.Terminal,
                    contentDescription = null,
                    tint = Color(0xFFA8C7FA),
                    modifier = Modifier.size(15.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))

                Text(
                    text = if (isRunning) "Log Proses • $statusText" else "Log Proses • Selesai",
                    color = Color(0xFFE3E3E3),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f)
                )

                IconButton(
                    onClick = onClear,
                    modifier = Modifier.size(24.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.DeleteOutline,
                        contentDescription = "Bersihkan Log",
                        tint = Color(0xFF9AA0A6),
                        modifier = Modifier.size(15.dp)
                    )
                }

                Spacer(modifier = Modifier.width(4.dp))

                IconButton(
                    onClick = onMinimize,
                    modifier = Modifier.size(24.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Remove,
                        contentDescription = "Minimize",
                        tint = Color(0xFFE3E3E3),
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            HorizontalDivider(color = Color(0xFF282C34), thickness = 1.dp)

            if (logs.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Belum ada log proses.",
                        color = Color(0xFF8E918F),
                        fontSize = 12.sp
                    )
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    itemsIndexed(logs) { _, line ->
                        val lineColor = when {
                            "[ERROR" in line || "[GAGAL" in line -> Color(0xFFF28B82)
                            "[WARN" in line || "[ROLLING" in line -> Color(0xFFFDD663)
                            "[OK]" in line || "100% OK" in line || "SELESAI" in line -> Color(0xFF81C995)
                            line.startsWith("[1/5]") || line.startsWith("[2/5]") ||
                                    line.startsWith("[3/5]") || line.startsWith("[4/5]") ||
                                    line.startsWith("[5/5]") -> Color(0xFFA8C7FA)
                            else -> Color(0xFFC4C7C5)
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
