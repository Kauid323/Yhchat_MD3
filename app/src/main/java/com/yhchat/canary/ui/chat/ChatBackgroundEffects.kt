package com.yhchat.canary.ui.chat

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.blur.BlurRadiusSpec
import androidx.compose.ui.graphics.blur.BlurStop
import androidx.compose.ui.unit.dp

/** One wallpaper plane is shared by the list, app bar, boards and composer. */
val LocalChatWallpaper = staticCompositionLocalOf { false }
val LocalChatWallpaperDarkText = staticCompositionLocalOf { false }
val LocalChatWallpaperColors = staticCompositionLocalOf { false }
val LocalChatWallpaperLabelColor = staticCompositionLocalOf { Color.Unspecified }
val LocalChatWallpaperTextAdaptive = staticCompositionLocalOf { true }
val LocalChatWallpaperTextStrength = staticCompositionLocalOf { 1f }
val LocalChatWallpaperLabelEnabled = staticCompositionLocalOf { false }
val LocalChatWallpaperLabelOpacity = staticCompositionLocalOf { 0.3f }

val LocalChatBoardBackgroundMode = staticCompositionLocalOf { "legacy" }

/** Accept RGB and ARGB values without allowing a malformed preference to crash chat. */
internal fun parseChatGradientColor(value: String): Color? {
    val hex = value.trim().removePrefix("#")
    if ((hex.length != 6 && hex.length != 8) || hex.any { it.digitToIntOrNull(16) == null }) return null
    return hex.toLongOrNull(16)?.let {
        Color((if (hex.length == 6) it or 0xFF000000 else it).toInt())
    }
}

@Composable
fun chatBoardBackground(fallback: Color): Color = when (LocalChatBoardBackgroundMode.current) {
    "solid" -> MaterialTheme.colorScheme.background
    "legacy" -> if (LocalChatWallpaper.current) Color.Transparent else fallback
    else -> Color.Transparent
}

internal fun chatRegionBlur(mode: String, legacyEnabled: Boolean): Boolean = when (mode) {
    "blur", "progressive" -> true
    "legacy" -> legacyEnabled
    else -> false
}

internal fun chatRegionProgressive(mode: String, legacyType: String): Boolean =
    mode == "progressive" || (mode == "legacy" && legacyType == "progressive")

internal fun Float.chatEffectFraction(fallback: Float): Float =
    if (isFinite()) coerceIn(0f, 1f) else fallback

@androidx.compose.runtime.Composable
fun chatBubbleContentColor(isMyMessage: Boolean): Color = when {
    isMyMessage -> androidx.compose.material3.MaterialTheme.colorScheme.onPrimaryContainer
    LocalChatWallpaperColors.current -> androidx.compose.material3.MaterialTheme.colorScheme.onSecondaryContainer
    else -> androidx.compose.material3.MaterialTheme.colorScheme.onSurface
}

@Composable
fun chatBubbleBackground(isMyMessage: Boolean): Color = when {
    isMyMessage -> MaterialTheme.colorScheme.primaryContainer
    LocalChatWallpaperColors.current -> MaterialTheme.colorScheme.secondaryContainer
    else -> MaterialTheme.colorScheme.surfaceVariant
}

@Composable
fun chatBubbleLinkColor(isMyMessage: Boolean): Color {
    val accent = MaterialTheme.colorScheme.primary
    val background = chatBubbleBackground(isMyMessage)
    return androidx.compose.runtime.remember(accent, background) {
        val luminance = background.luminance()
        fun contrast(color: Color): Float {
            val value = color.luminance()
            return (maxOf(value, luminance) + 0.05f) / (minOf(value, luminance) + 0.05f)
        }
        if (contrast(accent) >= 4.5f) return@remember accent
        val endpoint = if (contrast(Color.Black) >= contrast(Color.White)) Color.Black else Color.White
        var low = 0f
        var high = 1f
        var readable = endpoint
        repeat(10) {
            val amount = (low + high) / 2f
            val candidate = androidx.compose.ui.graphics.lerp(accent, endpoint, amount)
            if (contrast(candidate) >= 4.5f) {
                readable = candidate
                high = amount
            } else low = amount
        }
        readable
    }
}

/** Optional backing for labels drawn directly over the wallpaper. */
@androidx.compose.runtime.Composable
fun Modifier.chatWallpaperLabel(): Modifier {
    if (!LocalChatWallpaper.current || !LocalChatWallpaperLabelEnabled.current) return this
    val opacity = LocalChatWallpaperLabelOpacity.current.chatEffectFraction(0.3f)
    if (opacity == 0f) return this
    return background(
        color = (if (LocalChatWallpaperDarkText.current) Color.White else Color.Black).copy(alpha = opacity),
        shape = androidx.compose.foundation.shape.RoundedCornerShape(6.dp)
    ).padding(horizontal = 4.dp, vertical = 2.dp)
}

@androidx.compose.runtime.Composable
fun chatWallpaperTextColor(fallback: Color): Color {
    if (!LocalChatWallpaper.current || !LocalChatWallpaperTextAdaptive.current) return fallback
    val target = LocalChatWallpaperLabelColor.current
    if (target == Color.Unspecified) return fallback
    return androidx.compose.ui.graphics.lerp(
        fallback, target, LocalChatWallpaperTextStrength.current.chatEffectFraction(1f)
    )
}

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
    gradientEnabled: Boolean = true,
    gradientStrength: Float = 1f,
    customGradientColor: Color? = null,
    backgroundMode: String = "legacy",
    content: @androidx.compose.runtime.Composable () -> Unit
) {
    val themeGround = if (backgroundMode == "legacy" || backgroundMode == "solid") MaterialTheme.colorScheme.background else MaterialTheme.colorScheme.surfaceContainer
    val ground = customGradientColor ?: if (hasWallpaper) {
        if (darkText) Color.White else Color.Black
    } else themeGround
    val strength = gradientStrength.chatEffectFraction(1f) * ground.alpha
    androidx.compose.foundation.layout.Box(
        modifier.then(if (backgroundMode == "solid") {
            Modifier.background(themeGround)
        } else if (!gradientEnabled && backgroundMode != "legacy") {
            Modifier
        } else if (!gradientEnabled) {
            Modifier.background(ground.copy(alpha = strength * if (blurred) 0.28f else 1f))
        } else Modifier.drawWithCache {
            val fadeEnd = size.height + 24.dp.toPx()
            val brush = androidx.compose.ui.graphics.Brush.verticalGradient(
                0f to ground.copy(alpha = strength * if (blurred) 0.35f else if (hasWallpaper) 0.92f else 1f),
                size.height / fadeEnd to ground.copy(alpha = strength * if (blurred) 0.12f else if (hasWallpaper) 0.72f else 0.95f),
                1f to ground.copy(alpha = 0f),
                endY = fadeEnd
            )
            onDrawBehind {
                drawRect(brush, size = androidx.compose.ui.geometry.Size(size.width, fadeEnd))
            }
        })
    ) { content() }
}

/** Draw the gradient behind the full-width bottom overlay. */
fun Modifier.chatInputGradient(enabled: Boolean, color: Color, strength: Float): Modifier {
    val opacity = strength.chatEffectFraction(1f) * color.alpha
    if (!enabled || opacity == 0f) return this
    return drawWithCache {
        val brush = androidx.compose.ui.graphics.Brush.verticalGradient(
            0f to color.copy(alpha = 0f),
            0.4f to color.copy(alpha = opacity * 0.72f),
            1f to color.copy(alpha = opacity)
        )
        onDrawBehind { drawRect(brush) }
    }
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
