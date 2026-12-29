package com.yhchat.canary.ui.components

/** Only Markdown is passed back to the Markdown/HTML parsers. TeX text is never executable. */
internal sealed interface TexPart {
    data class Markdown(val text: String) : TexPart
    data class Paragraph(val text: String, val role: Role = Role.Body) : TexPart
    enum class Role { Title, Byline, Section, Subsection, Body }
    data class Formula(val source: String, val math: String, val number: Int?) : TexPart
    data class Source(val text: String) : TexPart
    data object Rule : TexPart
}

private val displayStart = Regex(
    """`+|\$\$|\\\[|\\documentclass\b|\\begin\{(document|(?:equation|align|alignat|flalign|gather|multline)\*?|displaymath|aligned|gathered|split|[pbBvV]?matrix|cases)\}"""
)
private val inlineStart = Regex("""`+|\$+|\\\(""")
private val label = Regex("""\\label\s*\{([^{}\n]+)\}""")
private val reference = Regex("""\\(eqref|ref)\s*\{([^{}\n]+)\}""")
private val documentStart = Regex("""\\(?:documentclass\b|begin\{document\})""")
private val whitespace = Regex("""\s+""")

private fun String.escapedAt(at: Int): Boolean {
    var i = at
    while (i > 0 && this[i - 1] == '\\') i--
    return (at - i) % 2 != 0
}

private fun String.closing(token: String, from: Int): Int {
    var i = indexOf(token, from)
    while (i >= 0 && escapedAt(i)) i = indexOf(token, i + token.length)
    return i
}

/** Skip Markdown code spans, including spans containing shorter runs of backticks. */
private fun String.afterCode(start: Int, ticks: Int): Int {
    var i = start + ticks
    while (i < length) {
        val next = indexOf('`', i)
        if (next < 0) break
        i = next + 1
        while (getOrNull(i) == '`') i++
        if (i - next == ticks) return i
    }
    return length
}

/** The outer scanner runs on prose only, after fenced code and before HTML, quotes and hard breaks. */
internal fun splitTexDisplays(text: String): List<TexPart> {
    if ("$$" !in text && "\\[" !in text && "\\begin{" !in text && "\\documentclass" !in text) {
        return listOf(TexPart.Markdown(text))
    }
    val parts = mutableListOf<TexPart>()
    val document = TexDocument(parts)
    scanDisplays(text, document, outer = true)
    return document.finish()
}

private fun scanDisplays(text: String, doc: TexDocument, outer: Boolean) {
    var from = 0
    var cursor = 0
    fun prose(end: Int) {
        if (from < end) doc.prose(text.substring(from, end), outer)
    }
    while (cursor < text.length) {
        val match = displayStart.find(text, cursor) ?: break
        val start = match.range.first
        val token = match.value
        cursor = match.range.last + 1
        if (text.escapedAt(start)) continue
        if (token.startsWith('`')) {
            if (outer) cursor = text.afterCode(start, token.length)
            continue
        }
        val env = match.groups[1]?.value
        val isDocument = env == "document" || token == "\\documentclass"
        if (isDocument && !outer) continue
        val close = when {
            isDocument -> "\\end{document}"
            token == "$$" -> "$$"
            token == "\\[" -> "\\]"
            else -> "\\end{$env}"
        }
        prose(start)
        val end = text.closing(close, cursor)
        val after = if (end < 0) text.length else end + close.length
        val body = text.substring(cursor, if (end < 0) text.length else end)
        val raw = text.substring(start, after)
        when {
            isDocument -> doc.document(raw)
            outer && token == "$$" && (documentStart.containsMatchIn(body) || "\\[" in body) -> doc.document(body)
            end < 0 -> doc.source(raw)
            else -> doc.formula(raw, body, env)
        }
        from = after
        cursor = after
    }
    prose(text.length)
}

/** Return ranges including the delimiters. Single dollars never consume a later display or a new line. */
internal fun inlineTexRanges(text: String): Sequence<IntRange> = sequence {
    var cursor = 0
    while (cursor < text.length) {
        val match = inlineStart.find(text, cursor) ?: break
        val start = match.range.first
        cursor = match.range.last + 1
        if (text.escapedAt(start)) continue
        if (match.value.startsWith('`')) {
            cursor = text.afterCode(start, match.value.length)
            continue
        }
        val dollar = match.value == "$"
        if (!dollar && match.value != "\\(") continue
        val close = if (dollar) "$" else "\\)"
        var i = cursor
        while (i < text.length && text[i] != '\n' && text[i] != '`') {
            if (text.startsWith(close, i) && !text.escapedAt(i)) break
            if (!dollar && text.startsWith("\\(", i)) break
            i++
        }
        if (!text.startsWith(close, i) || i == cursor || text.substring(cursor, i).isBlank()) continue
        if (dollar && (text.getOrNull(i + 1) == '$' || text.getOrNull(i + 1)?.isDigit() == true && text[i - 1].isWhitespace())) continue
        cursor = i + close.length
        yield(start until cursor)
    }
}

internal fun inlineTexBody(source: String): String = if (source.startsWith('$')) {
    source.drop(1).dropLast(1).trim()
} else source.drop(2).dropLast(2).trim()

private fun stripComments(text: String): String = if ('%' !in text) text else
    text.lineSequence().joinToString("\n") { line ->
        val end = line.closing("%", 0)
        if (end < 0) line else line.substring(0, end)
    }

/** Bound work before the native parser sees deeply nested or unfinished chat input. */
internal fun renderableTex(math: String): Boolean {
    if (math.isBlank() || math.length > 8192) return false
    var depth = 0
    var i = 0
    var commands = 0
    while (i < math.length) {
        when (math[i++]) {
            '\\' -> {
                if (++commands > 512 || i == math.length) return false
                i++
            }
            '{' -> if (++depth > 48) return false
            '}' -> if (--depth < 0) return false
        }
    }
    return depth == 0
}

internal data class TexArgument(val value: String, val next: Int)

/** Balanced groups rather than a non-greedy regex: titles, formatting and color arguments nest. */
internal fun texArgument(text: String, offset: Int, open: Char = '{'): TexArgument? {
    var start = offset
    while (text.getOrNull(start)?.isWhitespace() == true) start++
    if (text.getOrNull(start) != open) return null
    val close = if (open == '{') '}' else ']'
    var level = 1
    var i = start + 1
    while (i < text.length && i - start <= 16384) {
        when (text[i]) {
            '\\' -> i++
            open -> if (++level > 48) return null
            close -> if (--level == 0) return TexArgument(text.substring(start + 1, i), i + 1)
        }
        i++
    }
    return null
}

private val structure = Regex(
    """\\(?:documentclass|usepackage|title|author|date|maketitle|section|subsection|subsubsection|begin|end|item|noindent|vspace|rule|par)\b\*?|\n[ \t]*\n+"""
)

private class TexDocument(private val parts: MutableList<TexPart>) {
    private val labels = mutableMapOf<String, Int>()
    private val meta = mutableMapOf<String, String>()
    private val lists = ArrayDeque<Int>()
    private var number = 0

    fun source(text: String) { parts += TexPart.Source(text) }

    fun document(text: String) {
        // A pasted paper has its own numbering, even when two $$ wrappers share one message.
        val child = TexDocument(mutableListOf())
        scanDisplays(stripComments(text), child, outer = false)
        parts += child.finish()
    }

    fun formula(raw: String, body: String, env: String?) {
        val numbered = env == "equation"
        val input = if (env == null || numbered || env == "equation*" || env == "displaymath") body else raw
        val clean = stripComments(input)
        val math = (if (numbered) label.replace(clean, "") else clean).trim()
        if (!renderableTex(math)) return source(raw)
        val index = if (numbered) ++number else null
        if (index != null) label.findAll(clean).forEach { labels[it.groupValues[1]] = index }
        parts += TexPart.Formula(raw, math, index)
    }

    fun finish(): List<TexPart> = if (labels.isEmpty()) parts else parts.map { part ->
        if (part !is TexPart.Paragraph) part else part.copy(text = reference.replace(part.text) { match ->
            val index = labels[match.groupValues[2]] ?: return@replace match.value
            if (match.groupValues[1] == "eqref") "($index)" else index.toString()
        })
    }

    fun prose(text: String, outer: Boolean) {
        if (outer) {
            parts += TexPart.Markdown(text)
            return
        }
        fun paragraph(value: String, role: TexPart.Role = TexPart.Role.Body) {
            val line = whitespace.replace(value, " ").trim()
            if (line.isNotEmpty() && line != "\\\\") parts += TexPart.Paragraph(line, role)
        }
        var cursor = 0
        var prefix = ""
        while (cursor < text.length) {
            val match = structure.find(text, cursor) ?: break
            val cmd = match.value.removePrefix("\\").removeSuffix("*")
            paragraph(prefix + text.substring(cursor, match.range.first))
            prefix = ""
            cursor = match.range.last + 1
            if (match.value.startsWith('\n')) continue
            when (cmd) {
                "maketitle" -> {
                    meta["title"]?.let { paragraph(it, TexPart.Role.Title) }
                    meta["author"]?.let { paragraph(it, TexPart.Role.Byline) }
                    meta["date"]?.let { paragraph(it, TexPart.Role.Byline) }
                }
                "par", "noindent" -> Unit
                "item" -> {
                    val custom = texArgument(text, cursor, '[')
                    prefix = when {
                        custom != null -> { cursor = custom.next; custom.value + " " }
                        lists.isEmpty() || lists.last() < 0 -> "• "
                        else -> { val next = lists.removeLast() + 1; lists.addLast(next); "$next. " }
                    }
                }
                else -> {
                    val options = texArgument(text, cursor, '[')
                    val arg = texArgument(text, options?.next ?: cursor)
                    if (arg == null) { prefix = match.value; continue }
                    cursor = arg.next
                    when (cmd) {
                        "title", "author", "date" -> meta[cmd] = arg.value
                        "section" -> paragraph(arg.value, TexPart.Role.Section)
                        "subsection", "subsubsection" -> paragraph(arg.value, TexPart.Role.Subsection)
                        "rule" -> {
                            val height = texArgument(text, cursor)
                            if (height == null) prefix = text.substring(match.range.first, cursor)
                            else { cursor = height.next; parts += TexPart.Rule }
                        }
                        "begin", "end" -> when (arg.value) {
                            "document" -> Unit
                            "abstract" -> if (cmd == "begin") paragraph("摘要", TexPart.Role.Subsection)
                            "enumerate", "itemize" -> if (cmd == "begin") {
                                lists.addLast(if (arg.value == "enumerate") 0 else -1)
                            } else lists.removeLastOrNull()
                            else -> prefix = text.substring(match.range.first, cursor)
                        }
                        // Document class, package declarations and vertical spacing are layout metadata.
                    }
                }
            }
        }
        paragraph(prefix + text.substring(cursor))
    }
}
