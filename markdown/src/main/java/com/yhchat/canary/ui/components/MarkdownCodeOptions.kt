package com.yhchat.canary.ui.components

/** Static VuePress fence metadata; never evaluates v-pre expressions or imports files. */
internal data class MarkdownCodeOptions(
    val language: String?,
    val title: String?,
    val lineNumbers: Boolean,
    val highlightedLines: List<IntRange>,
    val lineStart: Int = 1,
    val collapsedLines: Int? = null
) {
    fun highlights(line: Int): Boolean = highlightedLines.any { line in it }
}

internal fun parseMarkdownCodeOptions(info: String?): MarkdownCodeOptions {
    val raw = info.orEmpty().take(4096)
    val titleMatch = Regex("""(?:^|\s)title=(?:"([^"]*)"|'([^']*)'|([^\s]+))""").find(raw)
    val title = titleMatch?.let { match ->
        (match.groups[1]?.value ?: match.groups[2]?.value ?: match.groups[3]?.value)?.take(256)
    }
    val flags = if (titleMatch == null) raw else raw.removeRange(titleMatch.range)
    val language = Regex("^[A-Za-z0-9_+.-]+").find(flags.trim())?.value
    val ranges = Regex("\\{([0-9, \\-]+)\\}").find(flags)?.groupValues?.get(1)
        ?.split(',')?.take(128)?.mapNotNull { item ->
            val ends = item.trim().split('-', limit = 2)
            val start = ends[0].trim().toIntOrNull() ?: return@mapNotNull null
            val end = if (ends.size == 2) ends[1].trim().toIntOrNull() ?: return@mapNotNull null else start
            if (start <= 0 || end < start) null else start..end
        }.orEmpty()
    val lineStart = Regex(":line-numbers=(\\d+)").find(flags)?.groupValues?.get(1)?.toIntOrNull()?.coerceIn(1, 1000000) ?: 1
    val collapsed = if (":no-collapsed-lines" in flags || ":collapsed-lines" !in flags) null else
        (Regex(":collapsed-lines=(\\d+)").find(flags)?.groupValues?.get(1)?.toIntOrNull() ?: 15).coerceIn(1, 10000)
    return MarkdownCodeOptions(language, title, ":no-line-numbers" !in flags, ranges, lineStart, collapsed)
}
