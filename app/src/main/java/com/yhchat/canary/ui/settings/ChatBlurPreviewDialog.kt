package com.yhchat.canary.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.yhchat.canary.ui.components.ControlledSlider
import com.yhchat.canary.ui.chat.chatWallpaperBlur

@Composable
internal fun ChatBlurPreviewDialog(
    initialStartFraction: Float,
    blurRadius: Float,
    reverse: Boolean = false,
    onDismiss: () -> Unit,
    onSave: (Float) -> Unit
) {
    var startFraction by remember(initialStartFraction) {
        mutableFloatStateOf(initialStartFraction.coerceIn(0f, 1f))
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("模糊范围") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(if (reverse) "拖动横条设置分界，横条上方逐渐模糊。" else "拖动横条设置分界，横条下方逐渐模糊。")
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(360.dp)
                ) {
                    val fraction = startFraction
                    val lineY = maxHeight * fraction
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .chatWallpaperBlur(true, true, blurRadius, fraction, reverse)
                            .background(
                                Brush.linearGradient(
                                    listOf(Color(0xFF526B96), Color(0xFF78618F), Color(0xFF426E70))
                                )
                            )
                            .drawBehind {
                                // Fine wallpaper detail makes changes in blur radius visible.
                                val spacing = 20.dp.toPx()
                                for (column in 0..(size.width / spacing).toInt()) {
                                    for (row in 0..(size.height / spacing).toInt()) {
                                        drawCircle(Color.White.copy(alpha = 0.5f), 3.dp.toPx(),
                                            androidx.compose.ui.geometry.Offset(column * spacing, row * spacing))
                                    }
                                }
                            }
                    )
                    // Lightweight chat skeleton: these foreground elements deliberately stay sharp.
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Surface(color = Color.White.copy(alpha = 0.78f), shape = RoundedCornerShape(16.dp)) {
                            Box(Modifier.fillMaxWidth().height(38.dp).padding(10.dp))
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            SkeletonBubble(Alignment.Start, 0.72f)
                            SkeletonBubble(Alignment.End, 0.58f)
                            SkeletonBubble(Alignment.Start, 0.62f)
                        }
                        Surface(color = Color.White.copy(alpha = 0.82f), shape = RoundedCornerShape(22.dp)) {
                            Box(Modifier.fillMaxWidth().height(44.dp).padding(10.dp))
                        }
                    }
                    val dragRangePx = with(androidx.compose.ui.platform.LocalDensity.current) { maxHeight.toPx() }
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .offset(y = (lineY - 12.dp).coerceAtLeast(0.dp))
                            .fillMaxWidth()
                            .height(24.dp)
                            .pointerInput(dragRangePx) {
                                detectDragGestures { change, dragAmount ->
                                    change.consume()
                                    startFraction = (startFraction + dragAmount.y / dragRangePx)
                                        .coerceIn(0.02f, 0.98f)
                                }
                            }
                    ) {
                        Box(
                            Modifier
                                .align(Alignment.Center)
                                .fillMaxWidth()
                                .height(3.dp)
                                .background(Color.White, CircleShape)
                        )
                        Surface(
                            modifier = Modifier.align(Alignment.Center).size(28.dp),
                            shape = CircleShape,
                            color = Color.White,
                            shadowElevation = 4.dp
                        ) {
                            Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) {
                                Box(Modifier.width(12.dp).height(4.dp).background(MaterialTheme.colorScheme.primary, CircleShape))
                            }
                        }
                    }
                    Text(
                        text = if (reverse) "模糊区域  ↑" else "清晰区域  ↑",
                        modifier = Modifier.align(Alignment.TopEnd).padding(8.dp),
                        color = Color.White,
                        style = MaterialTheme.typography.labelSmall
                    )
                }
                Text("模糊起点：${(startFraction * 100).toInt()}%")
                ControlledSlider(
                    value = startFraction,
                    onValueChange = { startFraction = it },
                    valueRange = 0.02f..0.98f
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(startFraction) }) { Text("保存") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

@Composable
private fun SkeletonBubble(alignment: Alignment.Horizontal, widthFraction: Float) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = if (alignment == Alignment.End) Arrangement.End else Arrangement.Start) {
        Surface(
            modifier = Modifier.fillMaxWidth(widthFraction),
            color = Color.White.copy(alpha = 0.84f),
            shape = RoundedCornerShape(18.dp)
        ) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Box(Modifier.fillMaxWidth(0.8f).height(7.dp).background(Color(0x55334455), CircleShape))
                Box(Modifier.fillMaxWidth(0.56f).height(7.dp).background(Color(0x44334455), CircleShape))
            }
        }
    }
}
