package com.yhchat.canary.ui.background

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.ScaleFactor
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import coil.compose.AsyncImage
import com.yhchat.canary.ui.components.rememberStringPreference
import java.security.MessageDigest
import kotlin.math.max
import kotlin.math.roundToInt

internal const val WALLPAPER_CROP_PREFERENCES = "chat_wallpaper_crop"

/** Positions are fractions of the image's overflow, independent of screen resolution. */
internal data class WallpaperCrop(val zoom: Float = 1f, val x: Float = 0.5f, val y: Float = 0.5f) {
    fun sanitized() = WallpaperCrop(
        zoom.takeIf { it.isFinite() }?.coerceIn(1f, 4f) ?: 1f,
        x.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0.5f,
        y.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0.5f
    )

    fun encode(): String = sanitized().let { "${it.zoom},${it.x},${it.y}" }

    companion object {
        fun decode(value: String?): WallpaperCrop {
            val parts = value?.split(',') ?: return WallpaperCrop()
            if (parts.size != 3) return WallpaperCrop()
            return WallpaperCrop(
                parts[0].toFloatOrNull() ?: 1f,
                parts[1].toFloatOrNull() ?: 0.5f,
                parts[2].toFloatOrNull() ?: 0.5f
            ).sanitized()
        }
    }
}

internal fun wallpaperCropKey(url: String): String = MessageDigest.getInstance("SHA-256")
    .digest(url.toByteArray(Charsets.UTF_8))
    .joinToString("") { "%02x".format(it.toInt() and 0xff) }

internal fun loadWallpaperCrop(context: Context, key: String): WallpaperCrop = WallpaperCrop.decode(
    context.getSharedPreferences(WALLPAPER_CROP_PREFERENCES, Context.MODE_PRIVATE).getString(key, null)
)

/** Shared by the chat and editor: no bitmap is cropped or uploaded. */
@Composable
fun ChatWallpaperImage(wallpaperUrl: String, modifier: Modifier = Modifier, animateLoad: Boolean = true) {
    val key = remember(wallpaperUrl) { wallpaperCropKey(wallpaperUrl) }
    val stored by rememberStringPreference(WALLPAPER_CROP_PREFERENCES, key, "1.0,0.5,0.5")
    val crop = remember(stored) { WallpaperCrop.decode(stored) }
    WallpaperImageContent(wallpaperUrl, crop, modifier, fadeOnLoad = animateLoad)
}

@Composable
internal fun WallpaperImageContent(
    wallpaperUrl: String,
    crop: WallpaperCrop,
    modifier: Modifier = Modifier,
    onLoading: () -> Unit = {},
    onSuccess: (Size) -> Unit = {},
    fadeOnLoad: Boolean = false,
    onError: () -> Unit = {}
) {
    val normalized = crop.sanitized()
    val scale = remember(normalized.zoom) {
        object : ContentScale {
            override fun computeScaleFactor(srcSize: Size, dstSize: Size): ScaleFactor {
                if (srcSize.width <= 0f || srcSize.height <= 0f) return ScaleFactor(1f, 1f)
                val factor = max(dstSize.width / srcSize.width, dstSize.height / srcSize.height) * normalized.zoom
                return ScaleFactor(factor, factor)
            }
        }
    }
    val position = remember(normalized.x, normalized.y) {
        object : Alignment {
            override fun align(size: IntSize, space: IntSize, layoutDirection: LayoutDirection): IntOffset =
                IntOffset(
                    ((space.width - size.width) * normalized.x).roundToInt(),
                    ((space.height - size.height) * normalized.y).roundToInt()
                )
        }
    }
    val context = androidx.compose.ui.platform.LocalContext.current
    val model = remember(context, wallpaperUrl, fadeOnLoad) {
        coil.request.ImageRequest.Builder(context)
            .data(wallpaperUrl)
            .crossfade(if (fadeOnLoad) 280 else 0)
            .build()
    }
    AsyncImage(
        model = model,
        contentDescription = null,
        modifier = modifier.clipToBounds(),
        contentScale = scale,
        alignment = position,
        onLoading = { onLoading() },
        onSuccess = { state ->
            val drawable = state.result.drawable
            onSuccess(Size(drawable.intrinsicWidth.toFloat(), drawable.intrinsicHeight.toFloat()))
        },
        onError = { onError() }
    )
}
