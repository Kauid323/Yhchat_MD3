package com.yhchat.canary.ui.components.htmltext

import android.content.Intent
import android.net.Uri
import android.util.Base64
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import java.io.ByteArrayOutputStream
import java.net.URI

internal val LocalHtmlMediaBaseUrl = compositionLocalOf<String?> { null }
private val LocalHtmlFrameDepth = compositionLocalOf { 0 }
private const val MAX_DATA_IMAGE_BYTES = 2 * 1024 * 1024
private val imageMimeTypes = setOf("image/svg+xml", "image/png", "image/jpeg", "image/gif", "image/webp", "image/bmp", "image/x-icon", "image/avif")

/** Coil model for an image URL. Decode data URLs as bytes; '+' is literal, never form-space. */
internal fun htmlImageData(src: String): Any? {
    if (!src.startsWith("data:", ignoreCase = true)) return src
    if (src.length > MAX_DATA_IMAGE_BYTES * 4) return null
    val comma = src.indexOf(',')
    if (comma < 0) return null
    val header = src.substring(5, comma).split(';')
    if (header.first().trim().lowercase() !in imageMimeTypes) return null
    return runCatching {
        val payload = decodeDataPayload(src.substring(comma + 1)) ?: return null
        val bytes = if (header.drop(1).any { it.trim().equals("base64", true) }) {
            Base64.decode(payload, Base64.DEFAULT)
        } else payload
        bytes.takeIf { it.size <= MAX_DATA_IMAGE_BYTES && it.isNotEmpty() }
    }.getOrNull()
}

private fun decodeDataPayload(value: String): ByteArray? {
    val out = ByteArrayOutputStream()
    var index = 0
    while (index < value.length) {
        if (value[index] == '%') {
            // Accept raw SVG payloads such as width="100%" as well as escaped data URLs.
            val byte = value.takeIf { index + 2 < it.length }?.substring(index + 1, index + 3)?.toIntOrNull(16)
            if (byte == null) { out.write('%'.code); index++ } else { out.write(byte); index += 3 }
        } else {
            val end = value.indexOf('%', index).let { if (it < 0) value.length else it }
            out.write(value.substring(index, end).toByteArray(Charsets.UTF_8))
            index = end
        }
        if (out.size() > MAX_DATA_IMAGE_BYTES * 2) return null
    }
    return out.toByteArray()
}

internal fun resolveHtmlMediaUrl(value: String, baseUrl: String?): String? {
    val raw = value.trim()
    if (raw.isEmpty()) return null
    if (raw.startsWith("data:", true)) return raw
    return runCatching {
        val uri = URI(raw)
        val resolved = if (uri.isAbsolute) uri else baseUrl?.let { URI(it).resolve(uri) } ?: uri
        if (resolved.isAbsolute && resolved.scheme.lowercase() !in setOf("https", "http", "content")) return null
        resolved.toString()
    }.getOrNull()
}

private data class ImageCandidate(val url: String, val size: Float, val width: Boolean)

/** Bounded srcset subset: w/x descriptors, retaining commas within data URLs. */
private fun imageCandidates(srcset: String): List<ImageCandidate> {
    if (srcset.length > 65536) return emptyList()
    // The supplied static HTML uses a single literal SVG data URI with spaces
    // inside its XML. Preserve this common authoring form as one candidate.
    if (srcset.trimStart().startsWith("data:image/svg+xml,", true) && srcset.trimEnd().endsWith("</svg>", true)) {
        return listOf(ImageCandidate(srcset.trim(), 1f, false))
    }
    val result = mutableListOf<ImageCandidate>()
    var index = 0
    while (index < srcset.length && result.size < 64) {
        while (index < srcset.length && (srcset[index].isWhitespace() || srcset[index] == ',')) index++
        val start = index
        val data = srcset.startsWith("data:", index, true)
        while (index < srcset.length && !srcset[index].isWhitespace() && (data || srcset[index] != ',')) index++
        val token = srcset.substring(start, index)
        val url = token.trimEnd(',')
        if (url.isEmpty()) continue
        if (token.endsWith(',') || (index < srcset.length && srcset[index] == ',')) {
            result.add(ImageCandidate(url, 1f, false))
            if (index < srcset.length && srcset[index] == ',') index++
            continue
        }
        while (index < srcset.length && srcset[index].isWhitespace()) index++
        val descriptorStart = index
        while (index < srcset.length && srcset[index] != ',') index++
        val descriptor = srcset.substring(descriptorStart, index).trim()
        if (descriptor.isEmpty()) result.add(ImageCandidate(url, 1f, false)) else {
            val width = descriptor.endsWith('w')
            if (width || descriptor.endsWith('x')) {
                val size = descriptor.dropLast(1).toFloatOrNull()
                if (size != null && size.isFinite() && size > 0 && ( !width || size % 1f == 0f)) result.add(ImageCandidate(url, size, width))
            }
        }
        if (index < srcset.length) index++
    }
    return result
}

internal fun htmlMediaMatches(media: String?, widthDp: Float): Boolean {
    if (media.isNullOrBlank()) return true
    return media.split(',').any { query ->
        val normalized = query.trim().lowercase().replace(Regex("\\s+"), " ")
        val parts = normalized.split(Regex("\\s+and\\s+"))
        parts.all { part ->
            if (part == "screen" || part == "all") true else {
                val match = Regex("\\(\\s*(min|max)-width\\s*:\\s*([0-9.]+)(px|em|rem)?\\s*\\)").matchEntire(part)
                if (match == null) false else {
                    val value = match.groupValues[2].toFloatOrNull()
                    val threshold = value?.times(if (match.groupValues[3] in setOf("em", "rem")) 16f else 1f)
                    threshold != null && threshold.isFinite() &&
                        (if (match.groupValues[1] == "min") widthDp >= threshold else widthDp <= threshold)
                }
            }
        }
    }
}

private fun selectedImage(attrs: Map<String, String>, widthDp: Float, density: Float): String? {
    val candidates = imageCandidates(attrs["srcset"].orEmpty())
    if (candidates.isEmpty()) return attrs["src"]
    // Mixed descriptor kinds are invalid; prefer the authored fallback URL.
    if (candidates.any { it.width } && candidates.any { !it.width }) return attrs["src"]
    val widths = candidates.first().width
    val target = if (widths) widthDp * density else density
    val sorted = candidates.sortedBy { it.size }
    return (sorted.firstOrNull { it.size >= target } ?: sorted.last()).url
}

/** Native media adapters. srcdoc is static HTML; remote iframe documents are never fetched. */
@Composable
internal fun HtmlMediaCompatNode(
    node: HtmlNode.Element,
    inheritedText: CssStyle,
    onImageClick: ((String) -> Unit)?,
    onLinkClick: ((String) -> Unit)?,
    baseUrl: String? = LocalHtmlMediaBaseUrl.current
) {
    val context = LocalContext.current
    fun open(value: String) {
        val url = resolveHtmlMediaUrl(value, baseUrl) ?: return
        val uri = Uri.parse(url)
        if (uri.scheme?.lowercase() !in setOf("http", "https", "content")) return
        if (onLinkClick != null) onLinkClick(url) else runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
    when (node.tag) {
        "picture" -> BoxWithConstraints(Modifier.fillMaxWidth()) {
            val width = maxWidth.value.takeIf { it.isFinite() && it > 0 } ?: 300f
            val density = LocalDensity.current.density
            val children = node.children.filterIsInstance<HtmlNode.Element>()
            val fallback = children.firstOrNull { it.tag == "img" }
            val source = children.takeWhile { it !== fallback }.firstOrNull {
                it.tag == "source" && it.attrs["srcset"].orEmpty().isNotBlank() &&
                    (it.attrs["type"].isNullOrBlank() || it.attrs["type"]?.substringBefore(';')?.trim()?.lowercase() in imageMimeTypes) &&
                    htmlMediaMatches(it.attrs["media"], width)
            }
            val picked = source?.let { selectedImage(it.attrs, width, density) }
                ?: fallback?.let { selectedImage(it.attrs, width, density) }
            val src = picked?.let { resolveHtmlMediaUrl(it, baseUrl) }
            if (src != null && fallback != null) HtmlImageNode(fallback.copy(attrs = fallback.attrs + ("src" to src)), onImageClick)
        }
        "object", "embed" -> {
            val raw = node.attrs[if (node.tag == "object") "data" else "src"].orEmpty()
            val type = node.attrs["type"]?.substringBefore(';')?.trim()?.lowercase()
            val url = resolveHtmlMediaUrl(raw, baseUrl)
            val extension = raw.substringBefore('?').substringBefore('#').lowercase()
            val image = type in imageMimeTypes || raw.startsWith("data:image/", true) ||
                listOf(".svg", ".png", ".jpg", ".jpeg", ".gif", ".webp", ".bmp", ".avif").any(extension::endsWith)
            if (image && url != null) HtmlImageNode(node.copy(tag = "img", attrs = node.attrs + ("src" to url)), onImageClick)
            else Column {
                if (url != null) TextButton(onClick = { open(raw) }) { Text("打开嵌入资源") }
                val fallback = node.children.filterIsInstance<HtmlNode.Text>().joinToString("") { it.text }
                if (fallback.isNotBlank()) Text(fallback, style = inheritedText.toComposeTextStyle())
            }
        }
        "canvas" -> {
            val width = node.attrs["width"]?.toFloatOrNull()?.takeIf { it.isFinite() && it >= 0 }?.coerceAtMost(4096f) ?: 300f
            val height = node.attrs["height"]?.toFloatOrNull()?.takeIf { it.isFinite() && it >= 0 }?.coerceAtMost(4096f) ?: 150f
            Box(Modifier.htmlBoxModel(node.style.copy(width = node.style.width ?: width.dp, height = node.style.height ?: height.dp)))
        }
        "video", "audio" -> Column(Modifier.fillMaxWidth()) {
            node.attrs["poster"]?.let { resolveHtmlMediaUrl(it, baseUrl) }?.let { poster ->
                HtmlImageNode(node.copy(tag = "img", attrs = node.attrs + ("src" to poster)), onImageClick)
            }
            val candidates = listOfNotNull(node.attrs["src"]) + node.children.filterIsInstance<HtmlNode.Element>()
                .filter { it.tag == "source" }.mapNotNull { it.attrs["src"] }
            val url = candidates.firstOrNull { resolveHtmlMediaUrl(it, baseUrl)?.let { resolved ->
                Uri.parse(resolved).scheme?.lowercase() in setOf("https", "http", "content")
            } == true }
            if (url != null) TextButton(onClick = { open(url) }) { Text(if (node.tag == "video") "在外部播放器打开视频" else "在外部播放器打开音频") }
            else Text("没有可打开的媒体来源", style = inheritedText.toComposeTextStyle())
        }
        "iframe" -> {
            val depth = LocalHtmlFrameDepth.current
            val srcdoc = node.attrs["srcdoc"]
            if (srcdoc != null && depth < 3 && srcdoc.length <= MAX_HTML_INPUT_LENGTH) {
                CompositionLocalProvider(LocalHtmlFrameDepth provides depth + 1, LocalHtmlMediaBaseUrl provides baseUrl) {
                    AdvancedHtmlRenderer(srcdoc, modifier = Modifier.fillMaxWidth().htmlBoxModel(node.style),
                        onImageClick = onImageClick, onLinkClick = onLinkClick,
                        style = inheritedText.toComposeTextStyle(), baseUrl = baseUrl)
                }
            } else if (srcdoc != null) Text("嵌套文档超过显示限制")
            else node.attrs["src"]?.let { source -> TextButton(onClick = { open(source) }) { Text("打开嵌入页面") } }
        }
    }
}
