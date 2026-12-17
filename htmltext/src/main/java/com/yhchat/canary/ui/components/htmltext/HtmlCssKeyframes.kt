package com.yhchat.canary.ui.components.htmltext

/**
 * Read animation rules separately from style rules: `from`, `to` and percentages
 * must never become element selectors. Values, including var(), stay unresolved
 * until an animation is attached to an element with its own custom properties.
 */
internal fun readHtmlCssKeyframes(
    stylesheets: List<String>,
    darkTheme: Boolean = false,
    viewportWidthDp: Float? = null
): Map<String, List<HtmlCssKeyframe>> {
    val result = linkedMapOf<String, List<HtmlCssKeyframe>>()
    fun walk(css: String, start: Int, end: Int, depth: Int) {
        if (depth > 32) return
        visitHtmlCssBlocks(css, start, end) { header, bodyStart, bodyEnd ->
            val keyword = KEYFRAME_AT_RULE.find(header)?.value.orEmpty()
            val atName = keyword.lowercase()
            val argument = header.substring(keyword.length).trim()
            when (atName) {
                "@keyframes", "@-webkit-keyframes" -> {
                    val name = htmlCssKeyframeName(argument)
                    if (name != null) {
                        val frames = sortedMapOf<Float, LinkedHashMap<String, String>>()
                        visitHtmlCssBlocks(css, bodyStart, bodyEnd) { selector, declarationsStart, declarationsEnd ->
                            val offsets = splitCssTopLevel(selector, ',').map { htmlCssKeyframeOffset(it) }
                            // An invalid selector invalidates this entire keyframe block.
                            if (offsets.isNotEmpty() && offsets.all { it != null }) {
                                val declarations = readCssDeclarations(css.substring(declarationsStart, declarationsEnd))
                                    .filterNot { (_, value) -> KEYFRAME_IMPORTANT.containsMatchIn(value) }
                                for (offset in offsets.filterNotNull()) {
                                    val values = frames.getOrPut(offset) { linkedMapOf() }
                                    declarations.forEach { (property, value) -> values[property] = value }
                                }
                            }
                        }
                        // A later same-name rule replaces the whole earlier rule, not individual offsets.
                        result[name] = frames.map { (offset, declarations) -> HtmlCssKeyframe(offset, declarations.toMap()) }
                    }
                }
                "@media" -> if (cssMediaMatches(argument, darkTheme, viewportWidthDp)) walk(css, bodyStart, bodyEnd, depth + 1)
                "@supports" -> if (cssSupportsMatches(argument)) walk(css, bodyStart, bodyEnd, depth + 1)
                "@layer" -> walk(css, bodyStart, bodyEnd, depth + 1)
                // Unknown conditions and ordinary rules cannot contribute global animation definitions.
                else -> Unit
            }
        }
    }
    stylesheets.forEach { sheet ->
        val css = stripCssComments(sheet)
        walk(css, 0, css.length, 0)
    }
    return result
}

private val KEYFRAME_IMPORTANT = Regex("!\\s*important\\s*$", RegexOption.IGNORE_CASE)
private val KEYFRAME_PERCENTAGE = Regex("[+-]?(?:\\d+(?:\\.\\d*)?|\\.\\d+)(?:[eE][+-]?\\d+)?%")
private val KEYFRAME_AT_RULE = Regex("^@[-_a-zA-Z]+")

private fun htmlCssKeyframeOffset(raw: String): Float? {
    val selector = raw.trim()
    return when {
        selector.equals("from", true) -> 0f
        selector.equals("to", true) -> 1f
        KEYFRAME_PERCENTAGE.matches(selector) -> selector.dropLast(1).toFloatOrNull()
            ?.takeIf { it.isFinite() && it in 0f..100f }?.div(100f)
        else -> null
    }
}

private fun htmlCssKeyframeName(raw: String): String? {
    if (raw.isEmpty()) return null
    val escapes = maskCssSelectorEscapes(raw) ?: return null
    val name = escapes.text
    if (name.first() == '\'' || name.first() == '"') {
        if (name.length < 2 || name.last() != name.first()) return null
        val content = name.substring(1, name.lastIndex)
        if (content.any { it == name.first() || it in "\n\r\u000c" }) return null
        return escapes.restore(content)
    }
    if (!Regex("(?:--|-?[_a-zA-Z\\u0080-\\uffff])[-_a-zA-Z0-9\\u0080-\\uffff]*").matches(name)) return null
    val decoded = escapes.restore(name)
    if (decoded.lowercase() in setOf("none", "default", "initial", "inherit", "unset", "revert", "revert-layer")) return null
    return decoded
}

/** Visit only complete direct child blocks, preserving braces in strings and functions. */
private fun visitHtmlCssBlocks(css: String, start: Int, end: Int, visit: (String, Int, Int) -> Unit) {
    var cursor = start
    while (cursor < end) {
        while (cursor < end && css[cursor].isWhitespace()) cursor++
        val headerStart = cursor
        var quote: Char? = null
        var parentheses = 0
        var square = 0
        while (cursor < end) {
            val char = css[cursor]
            if (char == '\\') { cursor += 2; continue }
            if (quote != null) { if (char == quote) quote = null }
            else if (char == '\'' || char == '"') quote = char
            else when (char) {
                '(' -> parentheses++
                ')' -> parentheses = (parentheses - 1).coerceAtLeast(0)
                '[' -> square++
                ']' -> square = (square - 1).coerceAtLeast(0)
                '{', ';', '}' -> if (parentheses == 0 && square == 0) break
            }
            cursor++
        }
        if (cursor >= end) return
        if (css[cursor] != '{') { cursor++; continue }
        val header = css.substring(headerStart, cursor).trim()
        val bodyStart = ++cursor
        var braces = 1
        quote = null
        while (cursor < end && braces > 0) {
            val char = css[cursor]
            if (char == '\\') { cursor += 2; continue }
            if (quote != null) { if (char == quote) quote = null }
            else if (char == '\'' || char == '"') quote = char
            else if (char == '{') braces++ else if (char == '}') braces--
            if (braces > 0) cursor++
        }
        if (cursor >= end) return
        val bodyEnd = cursor++
        if (header.isNotEmpty()) visit(header, bodyStart, bodyEnd)
    }
}
