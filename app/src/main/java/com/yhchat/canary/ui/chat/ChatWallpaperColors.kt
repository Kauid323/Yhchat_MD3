package com.yhchat.canary.ui.chat

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.drawable.toBitmap
import coil.imageLoader
import coil.request.ImageRequest
import coil.size.Precision
import coil.size.Scale
import com.yhchat.canary.ui.components.ImageKind
import com.yhchat.canary.ui.components.imageKind
import com.yhchat.canary.thirdparty.materialcolor.hct.Hct
import com.yhchat.canary.thirdparty.materialcolor.quantize.QuantizerCelebi
import com.yhchat.canary.thirdparty.materialcolor.scheme.SchemeContent
import com.yhchat.canary.thirdparty.materialcolor.score.Score
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private const val WALLPAPER_SAMPLE_SIZE = 112

data class ChatWallpaperAppearance(val seed: Color?, val darkText: Boolean, val labelColor: Color)

/** One bounded decode supplies both the optional accent and wallpaper text contrast. */
@Composable
fun rememberChatWallpaperAppearance(
    wallpaperUrl: String?,
    monetEnabled: Boolean,
    backdrop: Color
): State<ChatWallpaperAppearance?> {
    val context = LocalContext.current
    // produceState alone retains its value when effect keys change. A new state is needed
    // immediately when switching wallpapers, removing one, or disabling this setting.
    return key(context, wallpaperUrl, monetEnabled, backdrop) {
        produceState<ChatWallpaperAppearance?>(initialValue = null) {
            if (wallpaperUrl.isNullOrBlank()) return@produceState
            value = withContext(Dispatchers.IO) {
                try {
                    val request = ImageRequest.Builder(context)
                        .data(wallpaperUrl)
                        .imageKind(ImageKind.WALLPAPER)
                        .size(WALLPAPER_SAMPLE_SIZE)
                        .scale(Scale.FIT)
                        .precision(Precision.EXACT)
                        .allowHardware(false)
                        .build()
                    val drawable = context.imageLoader.execute(request).drawable
                        ?: return@withContext null
                    val width = drawable.intrinsicWidth.coerceAtLeast(1)
                    val height = drawable.intrinsicHeight.coerceAtLeast(1)
                    val scale = (WALLPAPER_SAMPLE_SIZE.toFloat() / maxOf(width, height))
                        .coerceAtMost(1f)
                    // Also handles non-BitmapDrawable images such as SVG wallpapers.
                    val bitmap = drawable.toBitmap(
                        width = (width * scale).roundToInt().coerceAtLeast(1),
                        height = (height * scale).roundToInt().coerceAtLeast(1),
                        config = Bitmap.Config.ARGB_8888
                    )
                    val pixels = IntArray(bitmap.width * bitmap.height)
                    bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
                    var red = 0.0
                    var green = 0.0
                    var blue = 0.0
                    var luminance = 0.0
                    for (pixel in pixels) {
                        val color = Color(pixel)
                        val visible = color.copy(alpha = color.alpha * 0.88f).compositeOver(backdrop)
                        red += visible.red
                        green += visible.green
                        blue += visible.blue
                        luminance += visible.luminance()
                    }
                    val count = pixels.size
                    val mean = luminance / count
                    val seed = if (monetEnabled) extractWallpaperSeed(bitmap) else null
                    val average = Color((red / count).toFloat(), (green / count).toFloat(), (blue / count).toFloat())
                    val palette = Hct.fromInt((seed ?: average).toArgb())
                    val darkText = mean > 0.179
                    // Keep some wallpaper hue, then increase contrast only as far as needed.
                    var tone = if (darkText) 30.0 else 82.0
                    fun atTone() = Color(Hct.from(palette.hue, palette.chroma.coerceAtMost(40.0), tone).toInt())
                    var label = atTone()
                    fun contrast(): Double {
                        val foreground = label.luminance().toDouble()
                        return (maxOf(mean, foreground) + 0.05) / (minOf(mean, foreground) + 0.05)
                    }
                    while (contrast() < 4.5 && tone > 0.0 && tone < 100.0) {
                        tone = (tone + if (darkText) -3.0 else 3.0).coerceIn(0.0, 100.0)
                        label = atTone()
                    }
                    ChatWallpaperAppearance(seed, darkText, label)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    null
                }
            }
        }
    }
}

/**
 * Google's content scheme preserves the source hue/chroma and generates HCT tonal palettes.
 * Use its paired foreground/background roles instead of guessing text contrast from RGB.
 */
fun wallpaperMonetColorScheme(base: ColorScheme, seed: Color): ColorScheme {
    val scheme = SchemeContent(Hct.fromInt(seed.toArgb()), base.background.luminance() < 0.5f, 0.0)
    return base.copy(
        primary = Color(scheme.primary),
        onPrimary = Color(scheme.onPrimary),
        primaryContainer = Color(scheme.primaryContainer),
        onPrimaryContainer = Color(scheme.onPrimaryContainer),
        inversePrimary = Color(scheme.inversePrimary),
        secondary = Color(scheme.secondary),
        onSecondary = Color(scheme.onSecondary),
        secondaryContainer = Color(scheme.secondaryContainer),
        onSecondaryContainer = Color(scheme.onSecondaryContainer),
        tertiary = Color(scheme.tertiary),
        onTertiary = Color(scheme.onTertiary),
        tertiaryContainer = Color(scheme.tertiaryContainer),
        onTertiaryContainer = Color(scheme.onTertiaryContainer),
        background = Color(scheme.background),
        onBackground = Color(scheme.onBackground),
        surface = Color(scheme.surface),
        onSurface = Color(scheme.onSurface),
        surfaceVariant = Color(scheme.surfaceVariant),
        onSurfaceVariant = Color(scheme.onSurfaceVariant),
        surfaceTint = Color(scheme.surfaceTint),
        inverseSurface = Color(scheme.inverseSurface),
        inverseOnSurface = Color(scheme.inverseOnSurface),
        error = Color(scheme.error),
        onError = Color(scheme.onError),
        errorContainer = Color(scheme.errorContainer),
        onErrorContainer = Color(scheme.onErrorContainer),
        outline = Color(scheme.outline),
        outlineVariant = Color(scheme.outlineVariant),
        scrim = Color(scheme.scrim),
        surfaceDim = Color(scheme.surfaceDim),
        surfaceBright = Color(scheme.surfaceBright),
        surfaceContainerLowest = Color(scheme.surfaceContainerLowest),
        surfaceContainerLow = Color(scheme.surfaceContainerLow),
        surfaceContainer = Color(scheme.surfaceContainer),
        surfaceContainerHigh = Color(scheme.surfaceContainerHigh),
        surfaceContainerHighest = Color(scheme.surfaceContainerHighest),
        primaryFixed = Color(scheme.primaryFixed),
        primaryFixedDim = Color(scheme.primaryFixedDim),
        onPrimaryFixed = Color(scheme.onPrimaryFixed),
        onPrimaryFixedVariant = Color(scheme.onPrimaryFixedVariant),
        secondaryFixed = Color(scheme.secondaryFixed),
        secondaryFixedDim = Color(scheme.secondaryFixedDim),
        onSecondaryFixed = Color(scheme.onSecondaryFixed),
        onSecondaryFixedVariant = Color(scheme.onSecondaryFixedVariant),
        tertiaryFixed = Color(scheme.tertiaryFixed),
        tertiaryFixedDim = Color(scheme.tertiaryFixedDim),
        onTertiaryFixed = Color(scheme.onTertiaryFixed),
        onTertiaryFixedVariant = Color(scheme.onTertiaryFixedVariant)
    )
}

private fun extractWallpaperSeed(bitmap: Bitmap): Color? {
    val pixels = IntArray(bitmap.width * bitmap.height)
    bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
    var count = 0
    for (pixel in pixels) {
        // Ignore transparent padding; normalize retained pixels before population counting.
        if (AndroidColor.alpha(pixel) < 128) continue
        pixels[count++] = pixel or (0xFF shl 24)
    }
    if (count == 0) return null
    val populations = QuantizerCelebi.quantize(pixels.copyOf(count), 128)
    // Score's default fallback is Google Blue. For grayscale wallpapers use an actual
    // image color instead, so a neutral image does not unexpectedly produce a blue theme.
    val fallback = populations.maxByOrNull { it.value }?.key ?: return null
    return Color(Score.score(populations, 1, fallback, true).first())
}
