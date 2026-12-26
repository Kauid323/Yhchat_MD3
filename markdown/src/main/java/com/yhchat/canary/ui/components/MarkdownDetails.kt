package com.yhchat.canary.ui.components

internal data class ParsedMarkdownDetails(
    val summaryMarkdown: String,
    val contentMarkdown: String,
    val initiallyExpanded: Boolean,
    val endExclusive: Int
)

/**
 * Finds a complete HTML `<details>` block that starts at the first non-space character of a line.
 * The source inside the block is deliberately kept intact so its body can be parsed as Markdown.
 */
internal fun parseMarkdownDetailsBlockAt(
    source: String,
    lineStart: Int,
    lineEnd: Int
): ParsedMarkdownDetails? {
    if (lineStart !in 0..source.length || lineEnd !in lineStart..source.length) return null
    var openingOffset = lineStart
    while (openingOffset < lineEnd && source[openingOffset].isWhitespace()) openingOffset++
    val opening = parseDetailsHtmlTag(source, openingOffset) ?: return null
    if (opening.name != "details" || opening.closing || opening.selfClosing) return null

    val fencedRanges = markdownFenceRanges(source)
    var depth = 1
    var summaryStart: Int? = null
    var summaryEnd: Int? = null
    var summaryContentStart: Int? = null
    var cursor = opening.endExclusive
    var closingStart: Int? = null
    var closingEnd: Int? = null
    var inlineCodeTicks = 0
    var fenceIndex = 0

    while (cursor < source.length) {
        while (fenceIndex < fencedRanges.size && fencedRanges[fenceIndex].last < cursor) fenceIndex++
        val fence = fencedRanges.getOrNull(fenceIndex)
        if (fence != null && cursor >= fence.first && cursor <= fence.last) {
            cursor = fence.last + 1
            inlineCodeTicks = 0
            continue
        }

        val char = source[cursor]
        if (char == '`' && !isEscapedMarkdownCharacter(source, cursor)) {
            var runLength = 1
            while (source.getOrNull(cursor + runLength) == '`') runLength++
            if (inlineCodeTicks == 0) {
                inlineCodeTicks = runLength
            } else if (inlineCodeTicks == runLength) {
                inlineCodeTicks = 0
            }
            cursor += runLength
            continue
        }
        if (inlineCodeTicks > 0 || char != '<' || isEscapedMarkdownCharacter(source, cursor)) {
            cursor++
            continue
        }
        val tagStart = cursor
        val tag = parseDetailsHtmlTag(source, tagStart)
        if (tag == null) {
            cursor++
            continue
        }
        if (tag.name == "details") {
            if (tag.closing) {
                depth--
                if (depth == 0) {
                    closingStart = tagStart
                    closingEnd = tag.endExclusive
                    break
                }
            } else if (!tag.selfClosing) {
                depth++
            }
        } else if (tag.name == "summary" && depth == 1) {
            if (!tag.closing && !tag.selfClosing && summaryStart == null) {
                summaryStart = tagStart
                summaryContentStart = tag.endExclusive
            } else if (tag.closing && summaryStart != null && summaryEnd == null) {
                summaryEnd = tagStart
            }
        }
        cursor = tag.endExclusive
    }

    val blockEnd = closingEnd ?: return null
    if (summaryStart != null && summaryEnd == null) return null
    val contentStart = summaryEnd?.let { summaryClosingStart ->
        val summaryClose = findClosingSummaryEnd(source, summaryClosingStart)
        summaryClose ?: return null
    } ?: opening.endExclusive
    val summary = if (summaryContentStart != null && summaryEnd != null) {
        source.substring(summaryContentStart, summaryEnd).trim()
    } else {
        ""
    }
    val initiallyExpanded = hasOpenAttribute(opening.raw)
    return ParsedMarkdownDetails(
        summaryMarkdown = summary,
        contentMarkdown = source.substring(contentStart, closingStart ?: return null),
        initiallyExpanded = initiallyExpanded,
        endExclusive = blockEnd
    )
}

internal fun normalizeMarkdownDetailsSummary(summary: String): String = summary.trim()
    .replace(Regex("^ {0,3}#{1,6}[ \\t]+"), "")

internal fun isMarkdownDetailsOpeningLine(line: String): Boolean {
    val trimmed = line.trimStart()
    if (!trimmed.startsWith("<details", ignoreCase = true)) return false
    return trimmed.getOrNull("<details".length)?.let { it.isWhitespace() || it == '>' || it == '/' } == true
}

private data class DetailsHtmlTag(
    val name: String,
    val closing: Boolean,
    val selfClosing: Boolean,
    val endExclusive: Int,
    val raw: String
)

private fun parseDetailsHtmlTag(source: String, start: Int): DetailsHtmlTag? {
    if (start !in source.indices || source[start] != '<') return null
    if (source.startsWith("<!--", start)) {
        val commentEnd = source.indexOf("-->", start + 4)
        return if (commentEnd >= 0) DetailsHtmlTag("!comment", false, true, commentEnd + 3, source.substring(start, commentEnd + 3)) else null
    }
    var cursor = start + 1
    var closing = false
    if (source.getOrNull(cursor) == '/') {
        closing = true
        cursor++
    }
    if (source.getOrNull(cursor)?.isLetter() != true) return null
    val nameStart = cursor
    while (source.getOrNull(cursor)?.let { it.isLetterOrDigit() || it == '-' || it == ':' } == true) cursor++
    val name = source.substring(nameStart, cursor).lowercase()
    if (source.getOrNull(cursor)?.let { !it.isWhitespace() && it != '/' && it != '>' } == true) return null

    var quote: Char? = null
    while (cursor < source.length) {
        val char = source[cursor]
        if (quote != null) {
            if (char == quote) quote = null
        } else when (char) {
            '\'', '"' -> quote = char
            '>' -> {
                val end = cursor + 1
                return DetailsHtmlTag(
                    name = name,
                    closing = closing,
                    selfClosing = !closing && source.substring(start, end).dropLast(1).trimEnd().endsWith('/'),
                    endExclusive = end,
                    raw = source.substring(start, end)
                )
            }
        }
        cursor++
    }
    return null
}

private fun findClosingSummaryEnd(source: String, closingStart: Int): Int? {
    val close = parseDetailsHtmlTag(source, closingStart) ?: return null
    return close.endExclusive.takeIf { close.name == "summary" && close.closing }
}

private fun hasOpenAttribute(tag: String): Boolean {
    var cursor = 1
    while (tag.getOrNull(cursor)?.isLetterOrDigit() == true || tag.getOrNull(cursor) == '-') cursor++
    while (cursor < tag.length) {
        while (tag.getOrNull(cursor)?.isWhitespace() == true || tag.getOrNull(cursor) == '/') cursor++
        if (tag.getOrNull(cursor) == '>' || cursor >= tag.length) return false
        val nameStart = cursor
        while (tag.getOrNull(cursor)?.let { it.isLetterOrDigit() || it == '-' || it == ':' || it == '_' } == true) cursor++
        if (cursor == nameStart) {
            cursor++
            continue
        }
        val name = tag.substring(nameStart, cursor)
        while (tag.getOrNull(cursor)?.isWhitespace() == true) cursor++
        if (tag.getOrNull(cursor) == '=') {
            cursor++
            while (tag.getOrNull(cursor)?.isWhitespace() == true) cursor++
            val quote = tag.getOrNull(cursor)?.takeIf { it == '\'' || it == '"' }
            if (quote != null) {
                cursor++
                while (cursor < tag.length && tag[cursor] != quote) cursor++
                if (cursor < tag.length) cursor++
            } else {
                while (tag.getOrNull(cursor)?.let { !it.isWhitespace() && it != '>' } == true) cursor++
            }
        }
        if (name.equals("open", ignoreCase = true)) return true
    }
    return false
}

private fun isEscapedMarkdownCharacter(source: String, index: Int): Boolean {
    var slashes = 0
    var cursor = index - 1
    while (cursor >= 0 && source[cursor] == '\\') {
        slashes++
        cursor--
    }
    return slashes % 2 == 1
}

private fun markdownFenceRanges(source: String): List<IntRange> {
    val ranges = mutableListOf<IntRange>()
    var activeMarker: Char? = null
    var activeLength = 0
    var activeStart = 0
    var lineStart = 0
    while (lineStart <= source.length) {
        val newline = source.indexOf('\n', lineStart)
        val lineEnd = if (newline < 0) source.length else newline
        val line = source.substring(lineStart, lineEnd)
        val marker = Regex("^ {0,3}(`{3,}|~{3,})(.*)$").matchEntire(line)
        val currentMarker = activeMarker
        if (currentMarker == null && marker != null) {
            val run = marker.groupValues[1]
            activeMarker = run.first()
            activeLength = run.length
            activeStart = lineStart
        } else if (currentMarker != null && marker != null) {
            val run = marker.groupValues[1]
            if (run.first() == currentMarker && run.length >= activeLength && marker.groupValues[2].isBlank()) {
                val end = if (newline < 0) source.length else newline + 1
                ranges += activeStart until end
                activeMarker = null
                activeLength = 0
            }
        }
        if (newline < 0) break
        lineStart = newline + 1
    }
    if (activeMarker != null) ranges += activeStart until source.length
    return ranges
}
