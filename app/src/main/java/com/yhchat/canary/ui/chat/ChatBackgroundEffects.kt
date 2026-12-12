package com.yhchat.canary.ui.chat

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.blur.BlurRadiusSpec
import androidx.compose.ui.graphics.blur.BlurStop
import androidx.compose.ui.unit.dp

/** One wallpaper plane is shared by the list, app bar, boards and composer. */
val LocalChatWallpaper = staticCompositionLocalOf { false }
val LocalChatWallpaperDarkText = staticCompositionLocalOf { false }
val LocalChatWallpaperColors = staticCompositionLocalOf { false }

@androidx.compose.runtime.Composable
fun chatBubbleContentColor(isMyMessage: Boolean): Color = when {
    isMyMessage -> androidx.compose.material3.MaterialTheme.colorScheme.onPrimaryContainer
    LocalChatWallpaperColors.current -> androidx.compose.material3.MaterialTheme.colorScheme.onSecondaryContainer
    else -> androidx.compose.material3.MaterialTheme.colorScheme.onSurface
}

/** A small backing protects labels from mixed bright/dark patches within one image. */
@androidx.compose.runtime.Composable
fun Modifier.chatWallpaperLabel(): Modifier = if (LocalChatWallpaper.current) {
    this.background(
        color = if (LocalChatWallpaperDarkText.current) Color.White.copy(alpha = 0.82f)
            else Color.Black.copy(alpha = 0.72f),
        shape = androidx.compose.foundation.shape.RoundedCornerShape(6.dp)
    ).padding(horizontal = 4.dp, vertical = 2.dp)
} else this

@androidx.compose.runtime.Composable
fun chatWallpaperTextColor(fallback: Color): Color =
    if (!LocalChatWallpaper.current) fallback
    else if (LocalChatWallpaperDarkText.current) Color.Black else Color.White

/** Chrome needs a backing even when its foreground follows the app theme. */
fun chatChromeColor(color: Color, hasWallpaper: Boolean): Color =
    if (hasWallpaper) color.copy(alpha = 0.92f) else color

/** Like Oolong's top edge: chrome floats over full-window content and fades without a seam. */
@androidx.compose.runtime.Composable
fun ChatTopScrim(
    hasWallpaper: Boolean,
    darkText: Boolean,
    modifier: Modifier = Modifier,
    blurred: Boolean = false,
    content: @androidx.compose.runtime.Composable () -> Unit
) {
    val ground = if (hasWallpaper) {
        if (darkText) Color.White else Color.Black
    } else androidx.compose.material3.MaterialTheme.colorScheme.background
    androidx.compose.foundation.layout.Box(
        modifier.drawWithCache {
            val fadeEnd = size.height + 24.dp.toPx()
            val brush = androidx.compose.ui.graphics.Brush.verticalGradient(
                0f to ground.copy(alpha = if (blurred) 0.35f else if (hasWallpaper) 0.92f else 1f),
                size.height / fadeEnd to ground.copy(alpha = if (blurred) 0.12f else if (hasWallpaper) 0.72f else 0.95f),
                1f to ground.copy(alpha = 0f),
                endY = fadeEnd
            )
            onDrawBehind {
                drawRect(brush, size = androidx.compose.ui.geometry.Size(size.width, fadeEnd))
            }
        }
    ) { content() }
}

/** The preview and real chat share a physical top-to-bottom boundary; direction flips the blurred side. */
fun Modifier.chatWallpaperBlur(
    enabled: Boolean,
    progressive: Boolean,
    radius: Float,
    startFraction: Float,
    reverse: Boolean = false
): Modifier {
    if (!enabled || !radius.isFinite() || radius <= 0f) return this
    val amount = radius.coerceIn(0f, 60f).dp
    if (!progressive) {
        return if (Build.VERSION.SDK_INT >= 31) blur(amount) else this
    }
    val start = if (startFraction.isFinite()) startFraction.coerceIn(0.02f, 0.98f) else 0.65f
    if (Build.VERSION.SDK_INT < 33) return this
    return blur {
        blurRadiusSpec = BlurRadiusSpec.verticalGradient(
            stops = if (reverse) listOf(
                BlurStop(fraction = 0f, radius = amount),
                BlurStop(fraction = start, radius = 0.dp),
                BlurStop(fraction = 1f, radius = 0.dp)
            ) else listOf(
                BlurStop(fraction = 0f, radius = 0.dp),
                BlurStop(fraction = start, radius = 0.dp),
                BlurStop(fraction = 1f, radius = amount)
            )
        )
    }
}
