package com.yhchat.canary.ui.components.htmltext

import androidx.compose.ui.text.AnnotatedString

/** One hit target per text segment: a descendant wins over its delegated ancestor. */
internal fun htmlClickRanges(text: AnnotatedString): List<AnnotatedString.Range<String>> {
    val links = text.getStringAnnotations("URL", 0, text.length).filter { it.start < it.end }
    if (links.size < 2) return links
    val boundaries = links.flatMap { listOf(it.start, it.end) }.distinct().sorted()
    val result = mutableListOf<AnnotatedString.Range<String>>()
    boundaries.zipWithNext().forEach { (start, end) ->
        val link = links.withIndex().filter { it.value.start <= start && it.value.end >= end }
            .minWithOrNull(compareBy<IndexedValue<AnnotatedString.Range<String>>> { it.value.end - it.value.start }
                .thenByDescending { it.index })?.value ?: return@forEach
        val previous = result.lastOrNull()
        if (previous != null && previous.end == start && previous.item == link.item) {
            result[result.lastIndex] = AnnotatedString.Range(link.item, previous.start, end)
        } else result.add(AnnotatedString.Range(link.item, start, end))
    }
    return result
}
