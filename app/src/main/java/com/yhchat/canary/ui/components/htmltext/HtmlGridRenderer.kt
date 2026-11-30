package com.yhchat.canary.ui.components.htmltext

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

private data class GridTrack(val fixed: Float = 0f, val fraction: Float = 0f)

/** Bounded row-major grid subset. Unsupported track grammar falls back to one column. */
private fun gridTracks(raw: String?): List<GridTrack>? {
    if (raw.isNullOrBlank() || raw == "none") return listOf(GridTrack(fraction = 1f))
    if (raw.length > 2048) return null
    fun track(token: String): GridTrack? {
        val text = token.trim().lowercase()
        if (text.startsWith("minmax(")) {
            val parts = splitCssTopLevel(text.removePrefix("minmax(").removeSuffix(")"), ',')
            if (parts.size != 2 || parts[0].trim() !in setOf("0", "0px")) return null
            return parts[1].trim().removeSuffix("fr").toFloatOrNull()?.takeIf { text.endsWith("fr)") && it > 0 && it.isFinite() }?.let { GridTrack(fraction = it) }
        }
        if (text.endsWith("fr")) return text.dropLast(2).toFloatOrNull()?.takeIf { it > 0 && it.isFinite() }?.let { GridTrack(fraction = it) }
        val value = when {
            text.endsWith("rem") -> text.dropLast(3).toFloatOrNull()?.times(16)
            text.endsWith("px") || text.endsWith("dp") -> text.dropLast(2).toFloatOrNull()
            text == "0" -> 0f
            else -> null
        }
        return value?.takeIf { it.isFinite() && it >= 0 }?.let { GridTrack(fixed = it) }
    }
    val result = mutableListOf<GridTrack>()
    for (token in splitCssTopLevel(raw, ' ').filter { it.isNotBlank() }) {
        if (token.startsWith("repeat(") && token.endsWith(')')) {
            val parts = splitCssTopLevel(token.substring(7, token.length - 1), ',')
            if (parts.size != 2) return null
            val count = parts[0].trim().toIntOrNull()?.takeIf { it in 1..12 } ?: return null
            val item = track(parts[1]) ?: return null
            repeat(count) { result.add(item) }
        } else result.add(track(token) ?: return null)
        if (result.size > 12) return null
    }
    return result.takeIf { it.isNotEmpty() }
}

@Composable
internal fun HtmlGridNode(node: HtmlNode.Element, render: @Composable (HtmlNode) -> Unit) {
    val tracks = gridTracks(node.style.gridTemplateColumns) ?: listOf(GridTrack(fraction = 1f))
    val items = htmlFlexItems(node.children, node.style.whiteSpace)
    val columnGap = (node.style.columnGap ?: node.style.gap ?: 0.dp).coerceAtLeast(0.dp)
    val rowGap = (node.style.rowGap ?: node.style.gap ?: 0.dp).coerceAtLeast(0.dp)
    BoxWithConstraints(Modifier.fillMaxWidth().htmlBoxModel(node.style, node.cssDeclarations)) {
        val width = maxWidth.value.takeIf { it.isFinite() } ?: 300f
        val available = (width - columnGap.value * (tracks.size - 1)).coerceAtLeast(0f)
        val fixed = tracks.sumOf { it.fixed.toDouble() }.toFloat()
        val fractions = tracks.sumOf { it.fraction.toDouble() }.toFloat()
        val remaining = (available - fixed).coerceAtLeast(0f)
        val widths = tracks.map { if (it.fraction > 0) remaining * it.fraction / fractions else it.fixed }
        val alignment = when (node.style.justifyItems) {
            "center" -> Alignment.TopCenter
            "end", "right" -> Alignment.TopEnd
            else -> Alignment.TopStart
        }
        Column(verticalArrangement = Arrangement.spacedBy(rowGap)) {
            items.chunked(tracks.size).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(columnGap)) {
                    row.forEachIndexed { index, child ->
                        Box(Modifier.width(widths[index].dp), contentAlignment = alignment) { render(child) }
                    }
                }
            }
        }
    }
}
