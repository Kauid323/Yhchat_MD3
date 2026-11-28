package com.yhchat.canary.ui.components

internal data class MarkdownCodeLine(val text: String, val notation: Set<String>)

/** VuePress/Shiki notation comments. Ranges use original one-based code line indices. */
internal fun markdownCodeLines(code: String): List<MarkdownCodeLine> {
    val marker = Regex("\\[!code (\\+\\+|--|focus|highlight|warning|error)(?::(\\d+))?]")
    val source = code.lines()
    val flags = List(source.size) { mutableSetOf<String>() }
    val display = source.mapIndexed { index, line ->
        var quote: Char? = null
        var cursor = 0
        var commentStart = -1
        while (cursor < line.length) {
            val char = line[cursor]
            if (quote != null) {
                if (char == '\\') { cursor += 2; continue }
                if (char == quote) quote = null
            } else if (char == '\'' || char == '"' || char == '`') quote = char
            else if (line.startsWith("//", cursor) || line.startsWith("/*", cursor) ||
                line.startsWith("<!--", cursor) || char == '#') { commentStart = cursor; break }
            cursor++
        }
        val closer = when {
            commentStart < 0 -> null
            line.startsWith("/*", commentStart) -> "*/"
            line.startsWith("<!--", commentStart) -> "-->"
            else -> null
        }
        val commentEnd = if (closer == null) line.length else
            line.indexOf(closer, commentStart + 2).takeIf { it >= 0 }?.plus(closer.length) ?: line.length
        val comment = if (commentStart < 0) "" else line.substring(commentStart, commentEnd)
        val matches = marker.findAll(comment).toList()
        matches.forEach { match ->
            val count = match.groupValues[2].toIntOrNull()?.coerceIn(1, source.size) ?: 1
            for (target in index until minOf(source.size, index + count)) flags[target].add(match.groupValues[1])
        }
        if (matches.isEmpty()) line else {
            val cleaned = (line.substring(0, commentStart) + marker.replace(comment, "") + line.substring(commentEnd)).trimEnd()
            cleaned.replace(Regex("\\s*(?://|#|/\\*\\s*\\*/|<!--\\s*-->)\\s*$"), "")
        }
    }
    return display.mapIndexed { index, text -> MarkdownCodeLine(text, flags[index]) }
}
