package com.yhchat.canary.ui.chat

import android.os.Build
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.blur.BlurRadiusSpec
import androidx.compose.ui.graphics.blur.BlurStop
import androidx.compose.ui.unit.dp

/** One wallpaper plane is shared by the list, app bar, boards and composer. */
val LocalChatWallpaper = staticCompositionLocalOf { false }

/** Only page chrome uses this tint; messages and semantic action colors stay readable. */
fun chatChromeColor(color: Color, hasWallpaper: Boolean): Color =
    if (hasWallpaper) color.copy(alpha = 0.16f) else color

/** The preview and real chat use the same normalized, top-to-bottom blur distribution. */
fun Modifier.chatWallpaperBlur(
    enabled: Boolean,
    progressive: Boolean,
    radius: Float,
    startFraction: Float
): Modifier {
    if (!enabled || !progressive || !radius.isFinite() || radius <= 0f) return this
    val start = if (startFraction.isFinite()) startFraction.coerceIn(0f, 1f) else 0.65f
    if (start >= 1f) return this
    val amount = radius.coerceIn(0f, 60f).dp
    if (Build.VERSION.SDK_INT < 33) {
        // Spatially varying blur requires Android 13. Older devices keep the wallpaper sharp.
        return this
    }
    return blur {
        blurRadiusSpec = BlurRadiusSpec.verticalGradient(
            stops = if (start == 0f) listOf(
                BlurStop(fraction = 0f, radius = 0.dp),
                BlurStop(fraction = 1f, radius = amount)
            ) else listOf(
                BlurStop(fraction = 0f, radius = 0.dp),
                BlurStop(fraction = start, radius = 0.dp),
                BlurStop(fraction = 1f, radius = amount)
            )
        )
    }
}
