package com.yhchat.canary.ui.components.htmltext

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.dp
import kotlin.math.max
import kotlin.math.roundToInt

internal data class HtmlGridTrack(val fixed: Float = 0f, val fraction: Float = 0f, val shrinkable: Boolean = false)
internal data class HtmlGridArea(val row: Int, val column: Int, val rowSpan: Int = 1, val columnSpan: Int = 1)
internal data class HtmlGridTemplate(val columns: List<HtmlGridTrack>, val areas: Map<String, HtmlGridArea>, val rowCount: Int)

/** Track syntax used by native grids, including the named-area document-v2 shorthand. */
internal fun htmlGridTracks(raw: String?, width: Float = 0f): List<HtmlGridTrack>? {
    if (raw.isNullOrBlank() || raw.trim() == "none") return listOf(HtmlGridTrack(fraction = 1f))
    if (raw.length > 4096) return null
    fun track(token: String): HtmlGridTrack? {
        val text = token.trim().lowercase()
        if (text in setOf("auto", "min-content", "max-content")) return HtmlGridTrack(fraction = 1f)
        if (text.startsWith("minmax(") && text.endsWith(')')) {
            val parts = splitCssTopLevel(text.substring(7, text.length - 1), ',')
            if (parts.size != 2) return null
            val upper = parts[1].trim()
            if (upper.endsWith("fr")) return upper.dropLast(2).toFloatOrNull()
                ?.takeIf { it > 0f && it.isFinite() }?.let { HtmlGridTrack(fraction = it) }
            return parseCssLengthMath(upper, CssLengthContext(viewportWidthDp = width))
                ?.takeIf { it >= 0f }?.let { HtmlGridTrack(fixed = it, shrinkable = true) }
        }
        if (text.endsWith("fr")) return text.dropLast(2).toFloatOrNull()
            ?.takeIf { it > 0f && it.isFinite() }?.let { HtmlGridTrack(fraction = it) }
        val value = if (text.endsWith('%')) text.dropLast(1).toFloatOrNull()?.times(width / 100f)
            else parseCssLengthMath(text, CssLengthContext(viewportWidthDp = width))
        return value?.takeIf { it.isFinite() && it >= 0f }?.let { HtmlGridTrack(fixed = it) }
    }
    val result = mutableListOf<HtmlGridTrack>()
    for (token in splitCssLengthTokens(raw)) {
        if (token.startsWith('[') && token.endsWith(']')) continue // Named lines do not allocate tracks.
        if (token.startsWith("repeat(") && token.endsWith(')')) {
            val parts = splitCssTopLevel(token.substring(7, token.length - 1), ',')
            if (parts.size != 2) return null
            val count = parts[0].trim().toIntOrNull()?.takeIf { it in 1..64 } ?: return null
            val repeated = splitCssLengthTokens(parts[1]).map { track(it) ?: return null }
            if (repeated.isEmpty() || result.size + count * repeated.size > 64) return null
            repeat(count) { result.addAll(repeated) }
        } else result.add(track(token) ?: return null)
        if (result.size > 64) return null
    }
    return result.takeIf { it.isNotEmpty() }
}

internal fun htmlGridTemplate(css: Map<String, String>, columns: String? = null, width: Float = 0f): HtmlGridTemplate {
    val shorthand = splitCssTopLevel(css["grid-template"].orEmpty(), '/')
    val rows = Regex("[\"']([^\"']*)[\"']").findAll(css["grid-template-areas"] ?: shorthand.firstOrNull().orEmpty())
        .map { it.groupValues[1].trim().split(Regex("\\s+")) }.toList()
    val count = rows.firstOrNull()?.size ?: 0
    val tracks = htmlGridTracks(css["grid-template-columns"] ?: columns ?: shorthand.getOrNull(1), width)
        ?: listOf(HtmlGridTrack(fraction = 1f))
    val areas = linkedMapOf<String, HtmlGridArea>()
    if (count > 0 && rows.all { it.size == count }) {
        rows.forEachIndexed { row, names -> names.forEachIndexed cells@ { column, name ->
            if (name.all { it == '.' }) return@cells
            val old = areas[name]
            areas[name] = if (old == null) HtmlGridArea(row, column)
            else HtmlGridArea(minOf(old.row, row), minOf(old.column, column), row - old.row + 1, max(old.column + old.columnSpan, column + 1) - minOf(old.column, column))
        } }
        // Non-rectangular names invalidate the entire area declaration, as in CSS Grid.
        if (areas.any { (name, area) -> (area.row until area.row + area.rowSpan).any { row ->
                (area.column until area.column + area.columnSpan).any { column -> rows[row][column] != name }
            } }) areas.clear()
    }
    val effectiveTracks = if (areas.isNotEmpty() && tracks.size < count)
        tracks + List(count - tracks.size) { HtmlGridTrack(fraction = 1f) } else tracks
    return HtmlGridTemplate(effectiveTracks, areas, if (areas.isEmpty()) 0 else rows.size)
}

/** Definite tracks retain their width; minmax(0,length) can shrink before fractional allocation. */
internal fun htmlGridWidths(tracks: List<HtmlGridTrack>, width: Float, gap: Float): List<Float> {
    val available = (width - gap * (tracks.size - 1)).coerceAtLeast(0f)
    val definite = tracks.filter { !it.shrinkable }.sumOf { it.fixed.toDouble() }.toFloat()
    val flexible = tracks.filter { it.shrinkable }.sumOf { it.fixed.toDouble() }.toFloat()
    val shrink = if (flexible > 0f) minOf(1f, (available - definite).coerceAtLeast(0f) / flexible) else 1f
    val remaining = (available - definite - flexible * shrink).coerceAtLeast(0f)
    val fractions = tracks.sumOf { it.fraction.toDouble() }.toFloat()
    return tracks.map { if (it.fraction > 0f) remaining * it.fraction / fractions else it.fixed * if (it.shrinkable) shrink else 1f }
}

/** display:contents contributes descendants directly to the grid formatting context. */
internal fun htmlGridItems(children: List<HtmlNode>, whiteSpace: String?): List<HtmlNode> {
    fun flatten(nodes: List<HtmlNode>): List<HtmlNode> = nodes.flatMap { child ->
        if (child is HtmlNode.Element && !child.isHiddenHtmlNode() && child.style.display.equals("contents", true)) flatten(child.children)
        else listOf(child)
    }
    return htmlFlexItems(flatten(children), whiteSpace)
}

private fun htmlGridExplicitArea(node: HtmlNode, template: HtmlGridTemplate): HtmlGridArea? {
    val css = (node as? HtmlNode.Element)?.cssDeclarations ?: return null
    val area = css["grid-area"]?.trim()
    template.areas[area]?.let { return it }
    fun line(raw: String?): Int? = raw?.trim()?.toIntOrNull()?.takeIf { it > 0 }?.minus(1)
    fun span(raw: String?, start: Int): Int = if (raw?.trim()?.startsWith("span ") == true)
        raw.trim().removePrefix("span ").trim().toIntOrNull()?.coerceIn(1, 64) ?: 1
        else line(raw)?.minus(start)?.coerceIn(1, 64) ?: 1
    val parts = area?.let { splitCssTopLevel(it, '/') }.orEmpty()
    val row = splitCssTopLevel(css["grid-row"].orEmpty(), '/')
    val column = splitCssTopLevel(css["grid-column"].orEmpty(), '/')
    val rowStart = line(css["grid-row-start"] ?: row.firstOrNull()?.takeIf { it.isNotBlank() } ?: parts.getOrNull(0))
    val columnStart = line(css["grid-column-start"] ?: column.firstOrNull()?.takeIf { it.isNotBlank() } ?: parts.getOrNull(1))
    if (rowStart == null || columnStart == null || rowStart > 4096 || columnStart >= template.columns.size) return null
    return HtmlGridArea(rowStart, columnStart,
        span(css["grid-row-end"] ?: row.getOrNull(1) ?: parts.getOrNull(2), rowStart),
        span(css["grid-column-end"] ?: column.getOrNull(1) ?: parts.getOrNull(3), columnStart).coerceAtMost(template.columns.size - columnStart))
}

internal fun htmlGridPlacements(items: List<HtmlNode>, template: HtmlGridTemplate): List<HtmlGridArea> {
    val explicit = items.map { htmlGridExplicitArea(it, template) }
    val occupied = mutableSetOf<Long>()
    fun key(row: Int, column: Int) = row.toLong() * template.columns.size + column
    fun occupy(area: HtmlGridArea) {
        for (row in area.row until area.row + area.rowSpan) for (column in area.column until area.column + area.columnSpan) occupied += key(row, column)
    }
    explicit.filterNotNull().forEach(::occupy)
    var cursor = 0
    return explicit.mapIndexed { index, area ->
        area ?: run {
            val css = (items[index] as? HtmlNode.Element)?.cssDeclarations.orEmpty()
            fun autoSpan(property: String) = Regex("(?:^|/)\\s*span\\s+(\\d+)")
                .find(css[property].orEmpty())?.groupValues?.get(1)?.toIntOrNull()?.coerceIn(1, 64) ?: 1
            val columnSpan = maxOf(autoSpan("grid-column"), autoSpan("grid-column-end")).coerceAtMost(template.columns.size)
            val rowSpan = maxOf(autoSpan("grid-row"), autoSpan("grid-row-end"))
            while (true) {
                val row = cursor / template.columns.size
                val column = cursor % template.columns.size
                if (column + columnSpan <= template.columns.size &&
                    (row until row + rowSpan).all { y -> (column until column + columnSpan).all { x -> key(y, x) !in occupied } }) break
                cursor++
            }
            HtmlGridArea(cursor / template.columns.size, cursor % template.columns.size, rowSpan, columnSpan)
                .also { occupy(it); cursor += columnSpan }
        }
    }
}

internal fun htmlGridRowHeights(areas: List<HtmlGridArea>, heights: List<Int>, minimumRows: Int, gap: Int): IntArray {
    val rows = IntArray(max(minimumRows, areas.maxOfOrNull { it.row + it.rowSpan } ?: 0))
    areas.forEachIndexed { index, area -> if (area.rowSpan == 1) rows[area.row] = max(rows[area.row], heights[index]) }
    areas.forEachIndexed { index, area ->
        if (area.rowSpan > 1) {
            val existing = (area.row until area.row + area.rowSpan).sumOf { rows[it] } + gap * (area.rowSpan - 1)
            var deficit = (heights[index] - existing).coerceAtLeast(0)
            for (row in area.row until area.row + area.rowSpan) {
                val extra = (deficit + area.row + area.rowSpan - row - 1) / (area.row + area.rowSpan - row)
                rows[row] += extra; deficit -= extra
            }
        }
    }
    return rows
}

@Composable
internal fun HtmlGridNode(node: HtmlNode.Element, children: List<HtmlNode> = node.children, applyBoxModel: Boolean = true, render: @Composable (HtmlNode) -> Unit) {
    val boxModifier = if (applyBoxModel) Modifier.fillMaxWidth().htmlBoxModel(node.style, node.cssDeclarations, nativeHtmlNodeModifier(node)) else Modifier
    if (children.any(::htmlIsOutOfFlow)) {
        HtmlPositionedContent(node.copy(children = children.toMutableList()), boxModifier,
            renderNormal = { HtmlGridNode(node, it, applyBoxModel = false, render = render) }, renderChild = render)
        return
    }
    val items = htmlGridItems(children, node.style.whiteSpace)
    val columnGap = (node.style.columnGap ?: node.style.gap ?: 0.dp).value.coerceAtLeast(0f)
    val rowGap = (node.style.rowGap ?: node.style.gap ?: 0.dp).value.coerceAtLeast(0f)
    Layout(
        modifier = boxModifier,
        content = { items.forEach { child ->
            val justify = (child as? HtmlNode.Element)?.cssDeclarations?.get("justify-self") ?: node.style.justifyItems
            val alignment = when (justify) { "center" -> Alignment.TopCenter; "end", "right" -> Alignment.TopEnd; else -> Alignment.TopStart }
            Box(contentAlignment = alignment, propagateMinConstraints = justify == null || justify == "stretch") { render(child) }
        } }
    ) { measurables, constraints ->
        val width = if (constraints.hasBoundedWidth) constraints.maxWidth else max(constraints.minWidth, (300f * density).roundToInt())
        val template = htmlGridTemplate(node.cssDeclarations, node.style.gridTemplateColumns, width / density)
        val areas = htmlGridPlacements(items, template)
        val gapX = (columnGap * density).roundToInt()
        val gapY = (rowGap * density).roundToInt()
        val widths = htmlGridWidths(template.columns, width / density, columnGap).map { (it * density).roundToInt() }
        val xs = IntArray(widths.size + 1)
        widths.forEachIndexed { index, value -> xs[index + 1] = xs[index] + value + gapX }
        // Measure each child once. Intrinsics are unsuitable for nested BoxWithConstraints content.
        val placeables = measurables.mapIndexed { index, measurable ->
            val area = areas[index]
            val cellWidth = ((area.column until area.column + area.columnSpan).sumOf { widths[it] } + gapX * (area.columnSpan - 1)).coerceAtLeast(0)
            measurable.measure(Constraints(minWidth = cellWidth, maxWidth = cellWidth))
        }
        val rows = htmlGridRowHeights(areas, placeables.map { it.height }, template.rowCount, gapY)
        val ys = IntArray(rows.size + 1)
        rows.forEachIndexed { index, value -> ys[index + 1] = ys[index] + value + gapY }
        val height = constraints.constrainHeight((ys.last() - if (rows.isEmpty()) 0 else gapY).coerceAtLeast(0))
        layout(width, height) {
            placeables.forEachIndexed { index, placeable ->
                val area = areas[index]
                val cellHeight = (area.row until area.row + area.rowSpan).sumOf { rows[it] } + gapY * (area.rowSpan - 1)
                val align = (items[index] as? HtmlNode.Element)?.cssDeclarations?.get("align-self") ?: node.style.alignItems
                val offset = when (align) { "center" -> (cellHeight - placeable.height) / 2; "end", "flex-end" -> cellHeight - placeable.height; else -> 0 }
                placeable.placeRelative(xs[area.column], ys[area.row] + offset)
            }
        }
    }
}
