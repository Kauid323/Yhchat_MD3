package com.yhchat.canary.ui.chat

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.graphics.drawable.BitmapDrawable
import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import coil.imageLoader
import coil.request.ImageRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs

/**
 * Loads a small wallpaper sample off the main thread so chat can derive a local Monet palette.
 * The result is intentionally scoped to ChatScreen rather than changing the app-wide theme.
 */
@Composable
fun rememberChatWallpaperMonetSeed(
    wallpaperUrl: String?,
    enabled: Boolean
): androidx.compose.runtime.State<Color?> {
    val context = LocalContext.current
    return produceState<Color?>(initialValue = null, wallpaperUrl, enabled) {
        if (!enabled || wallpaperUrl.isNullOrBlank()) return@produceState
        value = withContext(Dispatchers.IO) {
            runCatching {
                val request = ImageRequest.Builder(context)
                    .data(wallpaperUrl)
                    .size(64)
                    .allowHardware(false)
                    .build()
                val result = context.imageLoader.execute(request)
                val bitmap = (result.drawable as? BitmapDrawable)?.bitmap
                bitmap?.let(::extractWallpaperSeed)
            }.getOrNull()
        }
    }
}

/** Builds a compact, contrast-safe Material palette from a wallpaper seed color. */
fun wallpaperMonetColorScheme(base: ColorScheme, seed: Color): ColorScheme {
    val hsv = FloatArray(3)
    AndroidColor.RGBToHSV(
        (seed.red * 255f).toInt().coerceIn(0, 255),
        (seed.green * 255f).toInt().coerceIn(0, 255),
        (seed.blue * 255f).toInt().coerceIn(0, 255),
        hsv
    )
    val hue = hsv[0]
    val chroma = hsv[1].coerceIn(0f, 1f)
    val dark = base.background.luminance() < 0.5f
    val primary = monetColor(hue, chroma, if (dark) 0.80f else 0.40f, if (dark) 0.70f else 0.72f)
    val primaryContainer = monetColor(hue, chroma, if (dark) 0.30f else 0.90f, if (dark) 0.50f else 0.45f)
    val secondary = monetColor(hue, chroma, if (dark) 0.78f else 0.40f, if (dark) 0.38f else 0.42f)
    val secondaryContainer = monetColor(hue, chroma, if (dark) 0.28f else 0.90f, if (dark) 0.28f else 0.30f)
    val tertiaryHue = (hue + 55f) % 360f
    val tertiary = monetColor(tertiaryHue, chroma, if (dark) 0.78f else 0.40f, if (dark) 0.55f else 0.52f)
    val tertiaryContainer = monetColor(tertiaryHue, chroma, if (dark) 0.28f else 0.90f, if (dark) 0.34f else 0.34f)
    val background = monetColor(hue, chroma, if (dark) 0.08f else 0.98f, if (dark) 0.12f else 0.10f)
    val surface = monetColor(hue, chroma, if (dark) 0.10f else 0.99f, if (dark) 0.10f else 0.07f)
    val surfaceVariant = monetColor(hue, chroma, if (dark) 0.24f else 0.92f, if (dark) 0.16f else 0.12f)
    val outline = monetColor(hue, chroma, if (dark) 0.56f else 0.50f, if (dark) 0.16f else 0.16f)

    return base.copy(
        primary = primary,
        onPrimary = contentColor(primary),
        primaryContainer = primaryContainer,
        onPrimaryContainer = contentColor(primaryContainer),
        inversePrimary = if (dark) monetColor(hue, chroma, 0.40f, 0.72f) else monetColor(hue, chroma, 0.80f, 0.70f),
        secondary = secondary,
        onSecondary = contentColor(secondary),
        secondaryContainer = secondaryContainer,
        onSecondaryContainer = contentColor(secondaryContainer),
        tertiary = tertiary,
        onTertiary = contentColor(tertiary),
        tertiaryContainer = tertiaryContainer,
        onTertiaryContainer = contentColor(tertiaryContainer),
        background = background,
        onBackground = contentColor(background),
        surface = surface,
        onSurface = contentColor(surface),
        surfaceVariant = surfaceVariant,
        onSurfaceVariant = contentColor(surfaceVariant),
        surfaceDim = monetSurface(hue, chroma, dark, 0.06f, 0.93f),
        surfaceBright = monetSurface(hue, chroma, dark, 0.24f, 0.99f),
        surfaceContainerLowest = monetSurface(hue, chroma, dark, 0.04f, 1.00f),
        surfaceContainerLow = monetSurface(hue, chroma, dark, 0.10f, 0.96f),
        surfaceContainer = monetSurface(hue, chroma, dark, 0.12f, 0.94f),
        surfaceContainerHigh = monetSurface(hue, chroma, dark, 0.17f, 0.92f),
        surfaceContainerHighest = monetSurface(hue, chroma, dark, 0.22f, 0.90f),
        inverseSurface = monetSurface(hue, chroma, dark, 0.90f, 0.20f),
        inverseOnSurface = if (dark) Color(0xFF1A1B20) else Color.White,
        outline = outline,
        outlineVariant = monetColor(hue, chroma, if (dark) 0.32f else 0.80f, if (dark) 0.12f else 0.12f)
    )
}

private fun extractWallpaperSeed(bitmap: Bitmap): Color? {
    if (bitmap.width <= 0 || bitmap.height <= 0) return null
    val stepX = (bitmap.width / 32).coerceAtLeast(1)
    val stepY = (bitmap.height / 32).coerceAtLeast(1)
    var red = 0.0
    var green = 0.0
    var blue = 0.0
    var totalWeight = 0.0
    val hsv = FloatArray(3)

    for (y in 0 until bitmap.height step stepY) {
        for (x in 0 until bitmap.width step stepX) {
            val pixel = bitmap.getPixel(x, y)
            val alpha = AndroidColor.alpha(pixel) / 255f
            if (alpha < 0.35f) continue
            AndroidColor.colorToHSV(pixel, hsv)
            val brightnessWeight = (1f - abs(hsv[2] - 0.55f) * 0.7f).coerceIn(0.2f, 1f)
            val saturationWeight = (0.30f + hsv[1]).coerceIn(0.30f, 1.30f)
            val weight = alpha * brightnessWeight * saturationWeight
            red += AndroidColor.red(pixel) * weight
            green += AndroidColor.green(pixel) * weight
            blue += AndroidColor.blue(pixel) * weight
            totalWeight += weight
        }
    }
    if (totalWeight <= 0.0) return null
    return Color(
        red = (red / totalWeight / 255.0).toFloat().coerceIn(0f, 1f),
        green = (green / totalWeight / 255.0).toFloat().coerceIn(0f, 1f),
        blue = (blue / totalWeight / 255.0).toFloat().coerceIn(0f, 1f),
        alpha = 1f
    )
}

private fun monetColor(hue: Float, saturation: Float, lightness: Float, saturationScale: Float): Color {
    val s = (saturation * saturationScale).coerceIn(0f, 1f)
    val l = lightness.coerceIn(0f, 1f)
    val chroma = (1f - abs(2f * l - 1f)) * s
    val segment = ((hue / 60f) % 6f + 6f) % 6f
    val x = chroma * (1f - abs(segment % 2f - 1f))
    val (r1, g1, b1) = when {
        segment < 1f -> Triple(chroma, x, 0f)
        segment < 2f -> Triple(x, chroma, 0f)
        segment < 3f -> Triple(0f, chroma, x)
        segment < 4f -> Triple(0f, x, chroma)
        segment < 5f -> Triple(x, 0f, chroma)
        else -> Triple(chroma, 0f, x)
    }
    val m = l - chroma / 2f
    return Color((r1 + m).coerceIn(0f, 1f), (g1 + m).coerceIn(0f, 1f), (b1 + m).coerceIn(0f, 1f))
}

private fun monetSurface(
    hue: Float,
    saturation: Float,
    dark: Boolean,
    darkLightness: Float,
    lightLightness: Float
): Color = monetColor(
    hue = hue,
    saturation = saturation,
    lightness = if (dark) darkLightness else lightLightness,
    saturationScale = if (dark) 0.10f else 0.07f
)

private fun contentColor(background: Color): Color =
    if (background.luminance() > 0.52f) Color(0xFF1A1B20) else Color.White
