package com.yhchat.canary.ui.discover

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import com.yhchat.canary.data.api.LakesideCard
import com.yhchat.canary.thirdparty.materialcolor.hct.Hct
import com.yhchat.canary.ui.chat.rememberChatWallpaperAppearance

private val MARKDOWN_IMAGE = Regex("""!\[[^]]*]\((https?://[^)\s]+)""")
private val HTML_IMAGE = Regex("""<img\b[^>]*?src=["'](https?://[^"']+)["']""", RegexOption.IGNORE_CASE)

internal data class LakesideArtwork(val cover: String?, val icon: String?, val paletteUrl: String?)

@Composable
internal fun rememberLakesideArtwork(card: LakesideCard): LakesideArtwork = remember(card) {
    val source = card.source
    val content = card.content
    val cover = content?.banner?.takeIf(String::isNotBlank) ?: source?.content?.let { text ->
        MARKDOWN_IMAGE.find(text)?.groupValues?.get(1) ?: HTML_IMAGE.find(text)?.groupValues?.get(1)
    }
    val icon = content?.icon?.takeIf(String::isNotBlank)
        ?: card.group?.avatarUrl?.takeIf(String::isNotBlank)
        ?: source?.avatarUrl?.takeIf(String::isNotBlank)
        ?: source?.avatar?.takeIf(String::isNotBlank)
        ?: source?.senderAvatar?.takeIf(String::isNotBlank)
        ?: card.board?.avatar?.takeIf(String::isNotBlank)
    val publisher = card.publisher?.avatarUrl?.takeIf(String::isNotBlank)
    val paletteUrl = cover ?: icon ?: content?.screenshots?.firstOrNull(String::isNotBlank) ?: publisher
    LakesideArtwork(cover, icon ?: publisher, paletteUrl)
}

@Composable
internal fun Modifier.lakesideGradient(imageUrl: String?): Modifier {
    val colors = MaterialTheme.colorScheme
    val dark = colors.surface.luminance() < 0.5f
    val seed = rememberChatWallpaperAppearance(imageUrl, monetEnabled = true, backdrop = colors.surface).value?.seed
    val targets = remember(seed, colors, dark) {
        if (seed == null) {
            lerp(colors.surfaceContainerLow, colors.primary, 0.18f) to colors.surfaceContainerLow
        } else {
            // Bound both tones so onSurface text stays readable across the entire gradient.
            val hct = Hct.fromInt(seed.toArgb())
            fun tint(chroma: Double, tone: Double) =
                Color(Hct.from(hct.hue, hct.chroma.coerceAtMost(chroma), tone).toInt())
            tint(52.0, if (dark) 30.0 else 85.0) to tint(12.0, if (dark) 14.0 else 97.0)
        }
    }
    return key(dark) {
        val start by animateColorAsState(targets.first, tween(400), label = "Lakeside tint")
        val end by animateColorAsState(targets.second, tween(400), label = "Lakeside surface")
        drawWithCache {
            val brush = Brush.linearGradient(listOf(start, end))
            onDrawBehind { drawRect(brush) }
        }
    }
}

internal fun cardTitle(card: LakesideCard): String = when (card.type) {
    1 -> card.group?.nickname ?: card.source?.nickname ?: card.content?.name
    2 -> card.board?.name ?: card.source?.name ?: card.content?.name
    3 -> card.source?.title ?: card.content?.caption ?: card.content?.name
    4 -> card.content?.name
    else -> card.content?.name ?: card.content?.caption ?: card.source?.title
}?.takeIf(String::isNotBlank) ?: "湖畔分享"

internal fun lakesideTypeLabel(type: Int): String = when (type) {
    1 -> "群聊"
    2 -> "社区"
    3 -> "帖子"
    4 -> "产品"
    else -> "湖畔分享"
}
