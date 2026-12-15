package com.yhchat.canary.ui.components.htmltext

import org.jsoup.nodes.DocumentType

/** Source spans for embedding HTML in another text format. Offsets refer to LF-normalized input. */
fun htmlFragmentRanges(source: String): List<IntRange> {
    if ('<' !in source || '>' !in source) return emptyList()
    val parsed = try {
        parseNativeHtmlDocument(source, HtmlParseLimits.TestPage, trackSourcePositions = true)
    } catch (_: IllegalArgumentException) {
        // Keep the surrounding text readable when a document exceeds the parser's limits.
        return emptyList()
    }
    val spans = mutableListOf<IntRange>()
    parsed.document.childNodes().filterIsInstance<DocumentType>().forEach { node ->
        val range = node.sourceRange()
        if (range.isTracked && !range.isImplicit) spans += range.startPos() until range.endPos()
    }
    for (element in parsed.activeElements) {
        val start = element.sourceRange()
        if (!start.isTracked || start.isImplicit) continue
        val close = element.endSourceRange()
        val end = when {
            element.tag().isEmpty -> start.endPos()
            close.isTracked && !close.isImplicit -> close.endPos()
            // An implied close at EOF must not swallow the rest of a mixed document.
            else -> continue
        }
        if (end >= start.endPos() && end <= source.length) spans += start.startPos() until end
    }
    // HTML5 tree construction can reorder nodes. Keep the original markup and share styles
    // across adjacent siblings, without rendering descendants a second time.
    val result = mutableListOf<IntRange>()
    for (span in spans.sortedBy { it.first }) {
        val previous = result.lastOrNull()
        if (previous != null && (previous.last + 1 until span.first).all { source[it].isWhitespace() }) {
            result[result.lastIndex] = previous.first..maxOf(previous.last, span.last)
        } else {
            result += span
        }
    }
    return result
}
