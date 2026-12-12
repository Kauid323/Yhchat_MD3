package com.yhchat.canary.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.unit.em
import org.intellij.markdown.ast.ASTNode
import org.intellij.markdown.flavours.gfm.GFMFlavourDescriptor
import org.intellij.markdown.parser.CancellationToken
import org.intellij.markdown.parser.MarkdownParser

internal data class MarkdownStyleRange(val start: Int, val end: Int, val delimiter: String) {
    val innerStart get() = start + delimiter.length
    val innerEnd get() = end - delimiter.length
}

/** Source offsets allow a mark to cross whitespace and emphasis tokens without altering code. */
internal fun markdownStyleRanges(source: String): List<MarkdownStyleRange> {
    if (source.length > 256 * 1024) return emptyList()
    val protected = mutableListOf<IntRange>()
    val pending = ArrayDeque<ASTNode>()
    pending.addLast(MarkdownParser(GFMFlavourDescriptor(), cancellationToken = CancellationToken.NonCancellable).buildMarkdownTreeFromString(source as CharSequence))
    while (pending.isNotEmpty()) {
        val node = pending.removeLast()
        if (node.type.toString().removePrefix("Markdown:") in setOf("CODE_SPAN", "CODE_BLOCK", "CODE_FENCE", "HTML_TAG", "HTML_BLOCK", "LINK_DESTINATION", "LINK_TITLE")) {
            protected.add(node.startOffset until node.endOffset)
        } else node.children.forEach(pending::addLast)
    }
    val pattern = Regex("(==|!!)(?=\\S)([^\\n]*?\\S)\\1|(?<![~^])([~^])([^\\s~^]+)\\3(?![~^])")
    return pattern.findAll(source).mapNotNull { match ->
        var before = match.range.first - 1
        while (before >= 0 && source[before] == '\\') before--
        if ((match.range.first - before - 1) % 2 == 1 || protected.any { it.first <= match.range.last && it.last >= match.range.first }) null else
            MarkdownStyleRange(match.range.first, match.range.last + 1, match.groupValues[1].ifEmpty { match.groupValues[3] })
    }.toList()
}

internal fun markdownStyledSlice(source: String, start: Int, end: Int, ranges: List<MarkdownStyleRange>, color: Color, reveal: Boolean): AnnotatedString = buildAnnotatedString {
    var cursor = start
    while (cursor < end) {
        val range = ranges.firstOrNull { cursor >= it.start && cursor < it.end }
        if (range != null && (cursor < range.innerStart || cursor >= range.innerEnd)) { cursor++; continue }
        val outputStart = length
        append(source[cursor++])
        if (range != null) addStyle(markdownRangeStyle(range, color, reveal), outputStart, length)
    }
}

internal fun markdownRangeStyle(range: MarkdownStyleRange, color: Color, reveal: Boolean): SpanStyle = when (range.delimiter) {
    "==" -> SpanStyle(background = color)
    "!!" -> SpanStyle(background = color, color = if (reveal) Color.Unspecified else Color.Transparent)
    "^" -> SpanStyle(baselineShift = BaselineShift.Superscript, fontSize = 0.75.em)
    else -> SpanStyle(baselineShift = BaselineShift.Subscript, fontSize = 0.75.em)
}
