package com.yhchat.canary.ui.components

/**
 * Conservative MDX-to-Markdown adapter. It never evaluates JavaScript, resolves
 * imports or instantiates components. Syntax reference: https://mdxjs.com/docs/what-is-mdx/
 *
 * Markdown code and links take precedence over MDX recognition. Unsupported JSX
 * is shown as code; component wrappers are transparent so their Markdown children
 * remain readable. This is deliberately not an MDX compiler.
 *
 * Inputs over 256 KiB are returned untouched. Lookahead tokens are capped at
 * 16 KiB and nesting at 128. Top-level braces remain ordinary Markdown unless
 * they are JSX comments: expression-only MDX is intentionally not auto-detected.
 * For detected MDX, static layout containers are flattened (their layout/props
 * cannot be reproduced), and the first child line supplies a common space indent.
 * JavaScript regex literals, complex escapes, tabs and irregular indentation are
 * not interpreted; unsupported expression syntax is preserved, never evaluated.
 */
internal fun normalizeMdx(markdown: String): String {
    if (markdown.length > MDX_MAX_INPUT) return markdown
    val scanner = MdxScanner(markdown)
    scanner.normalize()
    return if (scanner.hasMdx) MdxScanner(markdown, unwrapContainers = true).normalize() else markdown
}

private const val MDX_MAX_INPUT = 256 * 1024
private const val MDX_MAX_TOKEN = 16 * 1024
private const val MDX_MAX_DEPTH = 128

private class MdxScanner(private val source: String, private val unwrapContainers: Boolean = false) {
    var hasMdx: Boolean = false
        private set
    private val out = StringBuilder(source.length)
    private val elements = ArrayDeque<String>()
    private val codeDepths = mutableSetOf<Int>()
    private var index = 0
    private var fence: Char? = null
    private var fenceLength = 0
    private var contentIndent: Int? = null

    fun normalize(): String {
        while (index < source.length) {
            if (index == 0 || source[index - 1] == '\n') {
                if (copyFenceLine()) continue
                if (fence != null) {
                    copyLine()
                    continue
                }
                if (copyEsm()) continue
                if (unwrapContainers && elements.any { it.isEmpty() || it.first().isUpperCase() || '.' in it || it in containerTags }) {
                    var afterIndent = index
                    while (source.getOrNull(afterIndent) == ' ') afterIndent++
                    if (source.getOrNull(afterIndent) != '\n' && source.getOrNull(afterIndent) != '\r' && !source.startsWith("</", afterIndent)) {
                        if (contentIndent == null) contentIndent = afterIndent - index
                        index += minOf(contentIndent ?: 0, afterIndent - index)
                    }
                } else if (elements.isEmpty()) contentIndent = null
            }
            if (index >= source.length) break
            val char = source[index]
            when {
                char == '\\' && index + 1 < source.length -> {
                    out.append(source, index, index + 2)
                    index += 2
                }
                char == '`' -> copyCodeSpan()
                // Keep Markdown destinations (including braces and angle brackets) opaque.
                char == ']' && source.getOrNull(index + 1) == '(' -> copyDestination()
                source.startsWith("{/*", index) -> {
                    val end = findBounded("*/}", index + 3, index + MDX_MAX_TOKEN)
                    if (end >= 0 && end - index <= MDX_MAX_TOKEN) { hasMdx = true; index = end + 3 }
                    else out.append(source[index++])
                }
                source.startsWith("<>", index) -> {
                    hasMdx = true
                    if (elements.size < MDX_MAX_DEPTH) elements.addLast("")
                    index += 2
                }
                source.startsWith("</>", index) -> {
                    if (elements.lastOrNull() == "") elements.removeLast()
                    index += 3
                }
                char == '<' -> readTag()?.let { emitTag(it) } ?: run { out.append(source[index++]) }
                char == '{' && elements.isNotEmpty() && (unwrapContainers || hasMdx) -> {
                    val end = expressionEnd(index)
                    if (end == null) out.append(source[index++]) else {
                        out.append(asCode(source.substring(index, end)))
                        index = end
                    }
                }
                else -> out.append(source[index++])
            }
        }
        return out.toString()
    }

    private fun findBounded(needle: String, start: Int, limit: Int): Int {
        val last = minOf(limit, source.length - needle.length)
        for (cursor in start..last) if (source.startsWith(needle, cursor)) return cursor
        return -1
    }

    private fun lineEnd(start: Int): Int = source.indexOf('\n', start).let {
        if (it < 0) source.length else it + 1
    }

    private fun copyLine() {
        val end = lineEnd(index)
        out.append(source, index, end)
        index = end
    }

    private fun copyFenceLine(): Boolean {
        val end = lineEnd(index)
        var marker = index
        // Also preserve fenced examples inside Markdown block quotes.
        while (marker < end && (source[marker] == ' ' || source[marker] == '\t' || source[marker] == '>')) marker++
        val char = source.getOrNull(marker)
        if (char != '`' && char != '~') return false
        var after = marker
        while (after < end && source[after] == char) after++
        val count = after - marker
        if (count < 3) return false
        if (fence == null) {
            fence = char
            fenceLength = count
        } else if (fence == char && count >= fenceLength && source.substring(after, end).isBlank()) {
            fence = null
        }
        out.append(source, index, end)
        index = end
        return true
    }

    private fun copyCodeSpan() {
        val start = index
        while (index < source.length && source[index] == '`') index++
        val count = index - start
        var cursor = index
        while (cursor < source.length) {
            if (source[cursor] != '`') { cursor++; continue }
            val runStart = cursor
            while (cursor < source.length && source[cursor] == '`') cursor++
            if (cursor - runStart == count) {
                out.append(source, start, cursor)
                index = cursor
                return
            }
        }
        // Unclosed backticks are ordinary Markdown; do not reinterpret the remainder.
        out.append(source, start, source.length)
        index = source.length
    }

    private fun copyDestination() {
        val start = index
        var cursor = index + 2
        var depth = 1
        while (cursor < source.length && cursor - start <= MDX_MAX_TOKEN) {
            when (source[cursor]) {
                '\\' -> { cursor = (cursor + 2).coerceAtMost(source.length); continue }
                '(' -> depth++
                ')' -> if (--depth == 0) {
                    out.append(source, start, cursor + 1)
                    index = cursor + 1
                    return
                }
            }
            cursor++
        }
        out.append(source[index++])
    }

    private fun copyEsm(): Boolean {
        var start = index
        while (source.getOrNull(start) == ' ' && start - index < 4) start++
        if (start - index > 3) return false
        val firstEnd = lineEnd(start)
        val first = source.substring(start, firstEnd).trimEnd()
        val esm = first.startsWith("import ") && (
            first.substring(7).trimStart().firstOrNull() in listOf('\'', '"', '{', '*') ||
                first.contains(" from ")
            ) || first.startsWith("export ") && listOf("const ", "let ", "var ", "function ", "class ", "default ", "{", "*")
            .any { first.substring(7).trimStart().startsWith(it) }
        if (!esm) return false
        hasMdx = true
        // ESM blocks are shown verbatim through their blank-line boundary. No JS parsing/evaluation.
        var end = firstEnd
        while (end < source.length && end - start < MDX_MAX_TOKEN) {
            val next = lineEnd(end)
            if (source.substring(end, next).isBlank()) break
            end = next
        }
        val raw = source.substring(index, end).trimEnd('\r', '\n')
        out.append('\n').append(asCodeBlock(raw)).append('\n')
        index = end
        return true
    }

    private data class Tag(val end: Int, val name: String, val closing: Boolean, val selfClosing: Boolean, val attributes: String, val dynamic: Boolean)

    private fun readTag(): Tag? {
        var cursor = index + 1
        val closing = source.getOrNull(cursor) == '/'
        if (closing) cursor++
        val nameStart = cursor
        if (source.getOrNull(cursor)?.isLetter() != true) return null
        while (cursor < source.length && (source[cursor].isLetterOrDigit() || source[cursor] in "-_.:")) cursor++
        val name = source.substring(nameStart, cursor)
        // Markdown autolinks and email addresses are not JSX.
        if (source.getOrNull(cursor) == '@' || name.endsWith(':') || source.startsWith("//", cursor)) return null
        val attributes = StringBuilder()
        var dynamic = false
        while (cursor < source.length && cursor - index <= MDX_MAX_TOKEN) {
            while (cursor - index <= MDX_MAX_TOKEN && source.getOrNull(cursor)?.isWhitespace() == true) cursor++
            if (source.getOrNull(cursor) == '>') return Tag(cursor + 1, name, closing, false, attributes.toString(), dynamic)
            if (source.startsWith("/>", cursor)) return Tag(cursor + 2, name, closing, true, attributes.toString(), dynamic)
            if (closing) return null
            if (source.getOrNull(cursor) == '{') {
                cursor = expressionEnd(cursor) ?: return null
                dynamic = true
                continue
            }
            val attrStart = cursor
            if (source.getOrNull(cursor)?.let { it.isLetter() || it == '_' || it == ':' } != true) return null
            while (cursor < source.length && (source[cursor].isLetterOrDigit() || source[cursor] in "-_:")) cursor++
            val originalName = source.substring(attrStart, cursor)
            val attrName = when (originalName) { "className" -> "class"; "htmlFor" -> "for"; else -> originalName }
            while (cursor - index <= MDX_MAX_TOKEN && source.getOrNull(cursor)?.isWhitespace() == true) cursor++
            if (source.getOrNull(cursor) != '=') {
                attributes.append(' ').append(attrName) // JSX shorthand true.
                continue
            }
            cursor++
            while (cursor - index <= MDX_MAX_TOKEN && source.getOrNull(cursor)?.isWhitespace() == true) cursor++
            val valueStart = cursor
            val value: String?
            when (val quote = source.getOrNull(cursor)) {
                '\'', '"' -> {
                    cursor++
                    while (cursor < source.length && source[cursor] != quote && cursor - index <= MDX_MAX_TOKEN) cursor++
                    if (source.getOrNull(cursor) != quote) return null
                    cursor++
                    // Preserve existing HTML entities in ordinary quoted attributes.
                    attributes.append(' ').append(attrName).append('=').append(source, valueStart, cursor)
                    continue
                }
                '{' -> {
                    val end = expressionEnd(cursor) ?: return null
                    val expression = source.substring(cursor + 1, end - 1).trim()
                    cursor = end
                    if (expression == "true") { attributes.append(' ').append(attrName); continue }
                    if (expression == "false") continue
                    value = staticString(expression)
                    if (value == null) { dynamic = true; continue }
                }
                else -> {
                    // Already-valid HTML unquoted values are kept unchanged.
                    while (cursor < source.length && !source[cursor].isWhitespace() && source[cursor] != '>' && !source.startsWith("/>", cursor)) cursor++
                    if (cursor == valueStart) return null
                    attributes.append(' ').append(attrName).append('=').append(source, valueStart, cursor)
                    continue
                }
            }
            attributes.append(' ').append(attrName).append("=\"").append(escapeAttribute(value)).append('"')
        }
        return null
    }

    private fun emitTag(tag: Tag) {
        val raw = source.substring(index, tag.end)
        val component = (tag.name.first().isUpperCase() && !org.jsoup.parser.Tag.isKnownTag(tag.name.lowercase())) || '.' in tag.name
        if (component || tag.dynamic || raw.contains("className") || raw.contains("htmlFor") || raw.contains('{')) hasMdx = true
        val transparent = component || (unwrapContainers && tag.name.lowercase() in containerTags && !tag.selfClosing)
        if (tag.closing) {
            val matched = elements.lastOrNull() == tag.name
            val codeClosing = matched && codeDepths.remove(elements.size)
            if (matched) elements.removeLast()
            if (codeClosing) out.append(asCode(raw)) else if (!transparent) out.append(raw)
        } else {
            if (!tag.selfClosing && tag.name.lowercase() !in voidTags && elements.size < MDX_MAX_DEPTH) {
                elements.addLast(tag.name)
                if (tag.dynamic) codeDepths.add(elements.size)
            }
            when {
                tag.dynamic || (component && tag.selfClosing) -> out.append(asCode(raw))
                transparent -> Unit
                else -> out.append('<').append(tag.name).append(tag.attributes).append(if (tag.selfClosing) " />" else ">")
            }
        }
        index = tag.end
    }

    /** Balanced braces with quoted strings and JS comments; regex literals stay unsupported. */
    private fun expressionEnd(start: Int): Int? {
        var cursor = start + 1
        var depth = 1
        var quote: Char? = null
        while (cursor < source.length && cursor - start <= MDX_MAX_TOKEN) {
            val char = source[cursor]
            if (quote != null) {
                if (char == '\\') { cursor += 2; continue }
                if (char == quote) quote = null
            } else when {
                char == '\'' || char == '"' || char == '`' -> quote = char
                source.startsWith("/*", cursor) -> {
                    val end = findBounded("*/", cursor + 2, start + MDX_MAX_TOKEN)
                    if (end < 0 || end - start > MDX_MAX_TOKEN) return null
                    cursor = end + 2
                    continue
                }
                source.startsWith("//", cursor) -> { cursor = lineEnd(cursor); continue }
                char == '{' -> { depth++; if (depth > MDX_MAX_DEPTH) return null }
                char == '}' -> if (--depth == 0) return cursor + 1
            }
            cursor++
        }
        return null
    }

    private fun staticString(expression: String): String? {
        val quote = expression.firstOrNull()
        if ((quote != '\'' && quote != '"') || expression.length < 2 || expression.last() != quote) return null
        val value = StringBuilder()
        var cursor = 1
        while (cursor < expression.lastIndex) {
            val char = expression[cursor++]
            if (char == quote || char == '\n' || char == '\r') return null
            if (char != '\\') { value.append(char); continue }
            if (cursor >= expression.lastIndex) return null
            value.append(when (expression[cursor++]) {
                '\\' -> '\\'; '\'' -> '\''; '"' -> '"'; 'n' -> '\n'; 'r' -> '\r'; 't' -> '\t'
                else -> return null // Complex JS escapes remain visible as code.
            })
        }
        return value.toString()
    }

    private fun escapeAttribute(value: String): String = buildString {
        value.forEach { char -> append(when (char) {
            '&' -> "&amp;"; '<' -> "&lt;"; '>' -> "&gt;"; '"' -> "&quot;"; '\'' -> "&#39;"
            '\n' -> "&#10;"; '\r' -> "&#13;"; '\t' -> "&#9;"; else -> char.toString()
        }) }
    }

    private fun asCode(raw: String): String {
        if ('\n' in raw || '\r' in raw || '<' in raw) return "\n\n" + asCodeBlock(raw) + "\n"
        val delimiter = "`".repeat(longestRun(raw, '`') + 1)
        return "$delimiter $raw $delimiter"
    }

    private fun asCodeBlock(raw: String): String {
        val delimiter = "`".repeat(maxOf(3, longestRun(raw, '`') + 1))
        return "$delimiter\n$raw\n$delimiter\n"
    }

    private fun longestRun(value: String, char: Char): Int {
        var longest = 0
        var current = 0
        value.forEach { if (it == char) { current++; longest = maxOf(longest, current) } else current = 0 }
        return longest
    }

    private companion object {
        val containerTags = setOf("div", "section", "article", "main", "header", "footer", "aside", "nav")
        val voidTags = setOf("area", "base", "br", "col", "embed", "hr", "img", "input", "link", "meta", "param", "source", "track", "wbr")
    }
}
