package com.yhchat.canary.ui.components.htmltext

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import java.text.BreakIterator
import java.util.Locale

private fun typographyLength(value: String?, em: Float = 16f): Float? = value?.let {
    parseCssLengthMath(it, CssLengthContext(fontSizeDp = em))?.takeIf { length -> length.isFinite() && length in 0f..4096f }
}

private fun columnSpec(css: Map<String, String>): Pair<Int?, Float?> {
    var count: Int? = null
    var width: Float? = null
    for ((name, value) in css) when (name) {
        "columns" -> {
            val parts = splitCssTopLevel(value, ' ')
            count = parts.firstNotNullOfOrNull { it.toIntOrNull()?.takeIf { n -> n > 0 } }
            width = parts.firstNotNullOfOrNull { typographyLength(it)?.takeIf { n -> n > 0 } }
        }
        "column-count" -> count = value.toIntOrNull()?.takeIf { it > 0 }
        "column-width" -> width = typographyLength(value)?.takeIf { it > 0 }
    }
    return count to width
}

internal fun hasHtmlTypographyColumns(css: Map<String, String>): Boolean =
    columnSpec(css).let { it.first != null || it.second != null }

@Composable
internal fun HtmlTypographyColumns(
    css: Map<String, String>, modifier: Modifier, ruleColor: Color, items: List<HtmlNode>,
    render: @Composable (HtmlNode) -> Unit
) {
    val (requested, preferredWidth) = remember(css) { columnSpec(css) }
    val gap = (typographyLength(css["column-gap"]) ?: 16f).dp
    val rule = parseHtmlBorder(css["column-rule"], ruleColor)
    val visible = items.filterNot { it is HtmlNode.Element && it.isHiddenHtmlNode() }
    BoxWithConstraints(modifier) {
        val count = if (maxWidth == Dp.Infinity || visible.size <= 1) 1 else minOf(
            requested ?: 12, visible.size, 12,
            ((maxWidth.value + gap.value) / ((preferredWidth ?: 1f) + gap.value)).toInt().coerceAtLeast(1)
        )
        if (count == 1) {
            Column { visible.forEach { render(it) } }
        } else {
            Layout(
                modifier = Modifier.fillMaxWidth().drawBehind {
                    val stroke = rule.width.toPx()
                    if (stroke > 0f) {
                        val gapPx = gap.roundToPx().coerceAtMost(size.width.toInt() / (count - 1))
                        val track = (size.width.toInt() - gapPx * (count - 1)) / count
                        for (index in 1 until count) {
                            val line = index * (track + gapPx) - gapPx / 2f
                            val x = if (layoutDirection == LayoutDirection.Rtl) size.width - line else line
                            drawLine(rule.color, Offset(x, 0f), Offset(x, size.height), strokeWidth = stroke, pathEffect = rule.pathEffect(stroke))
                        }
                    }
                },
                content = { visible.forEach { child -> Box(Modifier.fillMaxWidth()) { render(child) } } }
            ) { measurables, constraints ->
                val gapPx = gap.roundToPx().coerceAtMost(constraints.maxWidth / (count - 1))
                val track = (constraints.maxWidth - (count - 1) * gapPx) / count
                val children = measurables.map { it.measure(Constraints(maxWidth = track, maxHeight = constraints.maxHeight)) }
                val target = balancedHeight(children.map { it.height }, count)
                val heights = IntArray(count)
                var column = 0
                val positions = children.map { child ->
                    if (column + 1 < count && heights[column] > 0 && heights[column].toLong() + child.height > target) column++
                    val position = column * (track + gapPx) to heights[column]
                    heights[column] = (heights[column].toLong() + child.height).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                    position
                }
                layout(constraints.maxWidth, heights.max().coerceIn(constraints.minHeight, constraints.maxHeight)) {
                    children.forEachIndexed { index, child ->
                        val (x, y) = positions[index]
                        child.placeRelative(x, y)
                    }
                }
            }
        }
    }
}

private fun balancedHeight(heights: List<Int>, count: Int): Long {
    var low = heights.maxOrNull()?.toLong() ?: 0L
    var high = heights.sumOf { it.toLong() }
    while (low < high) {
        val middle = (low + high) / 2
        var columns = 1
        var used = 0L
        for (height in heights) {
            if (used + height > middle) { columns++; used = 0L }
            used += height
        }
        if (columns <= count) high = middle else low = middle + 1
    }
    return low
}

internal fun hasHtmlTypographyVertical(css: Map<String, String>): Boolean =
    css["writing-mode"]?.lowercase() in setOf("vertical-rl", "vertical-lr")

private const val INLINE_CONTENT_TAG = "androidx.compose.foundation.text.inlineContent"
private data class VerticalGlyph(val layout: TextLayoutResult, val y: Float, val upright: Boolean)

@Composable
internal fun HtmlTypographyVertical(
    css: Map<String, String>, modifier: Modifier, content: AnnotatedString, textStyle: TextStyle
) {
    val reverse = css["writing-mode"].equals("vertical-rl", true)
    val orientation = css["text-orientation"]?.lowercase()
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    BoxWithConstraints(modifier) {
        val limit = with(density) { (maxHeight.takeIf { it != Dp.Infinity } ?: 224.dp).toPx() }.coerceAtLeast(1f)
        val (columns, stride) = remember(content, textStyle, orientation, limit, measurer) {
            val ranges = mutableListOf<IntRange>()
            val iterator = BreakIterator.getCharacterInstance(Locale.ROOT).apply { setText(content.text) }
            var start = iterator.first()
            var end = iterator.next()
            while (end != BreakIterator.DONE) {
                ranges.add(start until end)
                start = end
                end = iterator.next()
            }
            fun upright(index: Int): Boolean {
                val cp = content.text.codePointAt(ranges[index].first)
                return when (orientation) {
                    "upright" -> true
                    "sideways" -> false
                    else -> cp in 0x2E80..0x9FFF || cp in 0xAC00..0xD7FF || cp in 0xF900..0xFAFF ||
                        cp in 0xFE10..0xFE6F || cp in 0xFF01..0xFFEF || cp in 0x1F000..0x3FFFF
                }
            }
            val output = mutableListOf(mutableListOf<VerticalGlyph>())
            var stridePx = measurer.measure("M", textStyle).size.height.coerceAtLeast(1)
            var y = 0f
            var i = 0
            while (i < ranges.size) {
                val range = ranges[i]
                val first = content.text[range.first]
                if (first == '\n' || first == '\r') { output.add(mutableListOf()); y = 0f; i++; continue }
                val keepUpright = upright(i)
                var last = i + 1
                if (!keepUpright && !first.isWhitespace()) {
                    while (last < ranges.size && last - i < 32 && !upright(last) &&
                        !content.text[ranges[last].first].isWhitespace()) last++
                }
                fun measure() = measurer.measure(content.subSequence(range.first, ranges[last - 1].last + 1),
                    textStyle, maxLines = 1, softWrap = false)
                var glyph = measure()
                if (!keepUpright && glyph.size.width > limit && last > i + 1) { last = i + 1; glyph = measure() }
                val advance = if (keepUpright) glyph.size.height else glyph.size.width
                if (y > 0f && y + advance > limit) { output.add(mutableListOf()); y = 0f }
                output.last().add(VerticalGlyph(glyph, y, keepUpright))
                y += advance
                stridePx = maxOf(stridePx, if (keepUpright) glyph.size.width else glyph.size.height)
                i = last
            }
            output to stridePx
        }
        val extent = columns.maxOfOrNull { glyphs ->
            glyphs.lastOrNull()?.let { it.y + if (it.upright) it.layout.size.height else it.layout.size.width } ?: 0f
        } ?: 0f
        val (width, height) = with(density) { (columns.size * stride).toDp() to extent.coerceIn(1f, limit).toDp() }
        Box(Modifier.horizontalScroll(rememberScrollState(), reverseScrolling = reverse != rtl)) {
            Canvas(Modifier.size(width, height).semantics { text = content }) {
                columns.forEachIndexed { index, glyphs ->
                    val x = ((if (reverse) columns.lastIndex - index else index) * stride).toFloat()
                    glyphs.forEach { glyph ->
                        if (glyph.upright) drawText(glyph.layout, topLeft = Offset(x + (stride - glyph.layout.size.width) / 2f, glyph.y))
                        else {
                            val pivot = Offset(x + (stride + glyph.layout.size.height) / 2f, glyph.y)
                            rotate(90f, pivot) { drawText(glyph.layout, topLeft = pivot) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun HtmlTypographyFirstLetter(
    content: AnnotatedString, css: Map<String, String>, textStyle: TextStyle,
    render: @Composable (AnnotatedString) -> Unit
) {
    val start = content.text.indexOfFirst { !it.isWhitespace() }
    if (css.isEmpty() || start < 0) { render(content); return }
    val end = remember(content, start) {
        BreakIterator.getCharacterInstance(Locale.ROOT).apply { setText(content.text) }.following(start)
    }.takeIf { it > start } ?: content.length
    val em = textStyle.fontSize.takeIf { it.isSp }?.value ?: 16f
    val parsed = remember(css, em) {
        CssParser.parseStyle(css.entries.joinToString(";") { (key, value) -> "$key:$value" }, fontSizeDp = em)
    }
    val styled = remember(content, parsed, textStyle, start, end) {
        AnnotatedString.Builder(content).apply {
            addStyle(parsed.toComposeTextStyle(textStyle).toSpanStyle().copy(background = parsed.backgroundColor ?: Color.Unspecified), start, end)
        }.toAnnotatedString()
    }
    val float = css["float"]?.lowercase()
    if (float !in setOf("left", "right", "inline-start", "inline-end") || end == content.length ||
        content.getStringAnnotations(INLINE_CONTENT_TAG, 0, content.length).isNotEmpty()) {
        render(styled)
        return
    }
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val cap = styled.subSequence(0, end)
    val body = styled.subSequence(end, styled.length)
    val gap = (typographyLength(css["padding-inline-end"], em) ?: 4f).dp
    BoxWithConstraints {
        val capLayout = remember(cap, textStyle, measurer) { measurer.measure(cap, textStyle, maxLines = 1, softWrap = false) }
        val capWidth = with(density) { capLayout.size.width.toDp() }
        val bodyWidth = maxWidth - capWidth - gap
        if (maxWidth == Dp.Infinity || bodyWidth < 32.dp || capWidth <= 0.dp) {
            render(styled)
        } else {
            val widthPx = with(density) { bodyWidth.roundToPx() }.coerceAtMost(32_000)
            val split = remember(body, textStyle, measurer, widthPx, capLayout) {
                val layout = measurer.measure(body, textStyle, maxLines = 6, constraints = Constraints(maxWidth = widthPx))
                val lines = (0 until layout.lineCount).count { layout.getLineTop(it) < capLayout.size.height }
                if (layout.lineCount > 0) layout.getLineEnd(lines.coerceIn(1, layout.lineCount) - 1) else body.length
            }
            val capAtEnd = float == "inline-end" || float == "right" && !rtl || float == "left" && rtl
            Column(Modifier.fillMaxWidth()) {
                Row {
                    if (!capAtEnd) Box(Modifier.width(capWidth + gap)) { render(cap) }
                    Box(Modifier.width(bodyWidth)) { render(body.subSequence(0, split)) }
                    if (capAtEnd) Box(Modifier.width(capWidth + gap)) { render(cap) }
                }
                if (split < body.length) render(body.subSequence(split, body.length))
            }
        }
    }
}
