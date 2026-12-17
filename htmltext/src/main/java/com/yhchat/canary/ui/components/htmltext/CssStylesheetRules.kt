package com.yhchat.canary.ui.components.htmltext

/** Author stylesheet rules, with layer identity retained until declaration importance is known. */
internal data class CssStylesheetRule(
    val selector: String,
    val declarations: String,
    val layer: List<Int>,
    val scope: String? = null
)

/**
 * Bounded grouping-rule reader. Layer precedence follows Blink CascadePriority's
 * EncodeLayerOrder: normal layers ascend, important layers descend; unlayered is last.
 * Unknown conditional grammars are skipped, never treated as supported/true.
 */
internal fun readCssStylesheets(
    sheets: List<String>, darkTheme: Boolean, viewportWidthDp: Float? = null
): List<CssStylesheetRule> {
    val result = mutableListOf<CssStylesheetRule>()
    val children = mutableMapOf<List<Int>, LinkedHashMap<String, Int>>()
    var anonymous = 0
    var inputSize = 0
    fun layer(parent: List<Int>, name: String): List<Int>? {
        val names = name.split('.')
        if (names.size > 16 || names.any { !it.matches(Regex("[A-Za-z_][A-Za-z0-9_-]*")) }) return null
        var path = parent
        for (part in names) {
            val siblings = children.getOrPut(path) { linkedMapOf() }
            if (siblings.size >= 256) return null
            path = path + siblings.getOrPut(part) { siblings.size }
        }
        return path
    }
    fun walk(css: String, from: Int, until: Int, parent: List<Int>, depth: Int, scope: String? = null) {
        if (depth > 16 || result.size >= 4096) return
        var cursor = from
        while (cursor < until && result.size < 4096) {
            while (cursor < until && css[cursor].isWhitespace()) cursor++
            val start = cursor
            var quote: Char? = null
            var round = 0
            var square = 0
            while (cursor < until) {
                val c = css[cursor]
                if (c == '\\') { cursor += 2; continue }
                if (quote != null) { if (c == quote) quote = null }
                else if (c == '\'' || c == '"') quote = c
                else when (c) {
                    '(' -> round++
                    ')' -> round--
                    '[' -> square++
                    ']' -> square--
                    '{', ';', '}' -> if (round == 0 && square == 0) break
                }
                cursor++
            }
            if (cursor >= until) return
            val header = css.substring(start, cursor).trim()
            val atKeyword = Regex("^@[-_a-zA-Z]+").find(header)?.value.orEmpty()
            val atName = atKeyword.lowercase()
            val argument = header.drop(atKeyword.length).trim()
            if (css[cursor] == ';') {
                if (atName == "@layer") splitCssTopLevel(argument, ',').forEach { layer(parent, it.trim()) }
                cursor++
                continue
            }
            if (css[cursor] == '}') { cursor++; continue }
            val bodyStart = ++cursor
            var braces = 1
            quote = null
            while (cursor < until && braces > 0) {
                val c = css[cursor]
                if (c == '\\') { cursor += 2; continue }
                if (quote != null) { if (c == quote) quote = null }
                else if (c == '\'' || c == '"') quote = c
                else if (c == '{') braces++ else if (c == '}') braces--
                if (braces > 0) cursor++
            }
            if (cursor >= until) return // Keep malformed/incomplete groups isolated.
            val bodyEnd = cursor++
            when {
                atName == "@layer" -> {
                    val name = argument.ifEmpty { "_anonymous_${anonymous++}" }
                    val path = layer(parent, name)
                    if (path != null) walk(css, bodyStart, bodyEnd, path, depth + 1, scope)
                }
                atName == "@media" -> if (cssMediaMatches(argument, darkTheme, viewportWidthDp)) {
                    walk(css, bodyStart, bodyEnd, parent, depth + 1, scope)
                }
                atName == "@supports" -> if (cssSupportsMatches(argument)) {
                    walk(css, bodyStart, bodyEnd, parent, depth + 1, scope)
                }
                atName == "@scope" -> if (scope == null && argument.startsWith('(') && argument.endsWith(')')) {
                    val root = argument.substring(1, argument.lastIndex).trim()
                    if (root.isNotEmpty()) walk(css, bodyStart, bodyEnd, parent, depth + 1, root)
                }
                header.startsWith('@') -> Unit // Container/keyframes/import/etc are not evaluated here.
                header.isNotEmpty() -> result.add(CssStylesheetRule(header, css.substring(bodyStart, bodyEnd), parent, scope))
            }
        }
    }
    for (sheet in sheets) {
        inputSize += sheet.length
        if (inputSize > 512 * 1024) break
        val css = stripCssComments(sheet)
        walk(css, 0, css.length, emptyList(), 0)
    }
    return result
}

/** Compare layer trees; declarations directly in a parent are its final implicit layer. */
internal fun compareCssLayers(left: List<Int>, right: List<Int>, important: Boolean): Int {
    for (index in 0 until maxOf(left.size, right.size)) {
        val comparison = (left.getOrNull(index) ?: Int.MAX_VALUE).compareTo(right.getOrNull(index) ?: Int.MAX_VALUE)
        if (comparison != 0) return if (important) -comparison else comparison
    }
    return 0
}

/** Split condition operators only outside parenthesized terms and strings. */
private fun cssConditionTerms(value: String, operator: String): List<String> {
    val result = mutableListOf<String>()
    var depth = 0
    var quote: Char? = null
    var start = 0
    var cursor = 0
    while (cursor < value.length) {
        val char = value[cursor]
        if (char == '\\') { cursor += 2; continue }
        if (quote != null) { if (char == quote) quote = null }
        else if (char == '\'' || char == '"') quote = char
        else if (char == '(') depth++
        else if (char == ')') depth--
        else if (depth == 0 && value.regionMatches(cursor, operator, 0, operator.length, true) &&
            (cursor == 0 || value[cursor - 1].isWhitespace()) &&
            (cursor + operator.length == value.length || value[cursor + operator.length].isWhitespace())) {
            result += value.substring(start, cursor).trim()
            cursor += operator.length
            start = cursor
            continue
        }
        cursor++
    }
    result += value.substring(start).trim()
    return result
}

private fun cssConditionInner(value: String): String? {
    if (!value.startsWith('(') || !value.endsWith(')')) return null
    var depth = 0
    var quote: Char? = null
    var cursor = 0
    while (cursor < value.length) {
        val char = value[cursor]
        if (char == '\\') { cursor += 2; continue }
        if (quote != null) { if (char == quote) quote = null }
        else if (char == '\'' || char == '"') quote = char
        else if (char == '(') depth++ else if (char == ')') {
            depth--
            if (depth == 0 && cursor != value.lastIndex) return null
            if (depth < 0) return null
        }
        cursor++
    }
    return if (depth == 0 && quote == null) value.substring(1, value.lastIndex).trim() else null
}

/** null keeps unknown conditions unknown even inside `not`, rather than claiming support. */
private fun cssCondition(value: String, depth: Int = 0, atom: (String) -> Boolean?): Boolean? {
    if (depth > 16 || value.length > 4096) return null
    val text = value.trim()
    if (text.isEmpty()) return null
    val or = cssConditionTerms(text, "or")
    if (or.size > 1) {
        val results = or.map { cssCondition(it, depth + 1, atom) }
        return when { true in results -> true; null in results -> null; else -> false }
    }
    val and = cssConditionTerms(text, "and")
    if (and.size > 1) {
        val results = and.map { cssCondition(it, depth + 1, atom) }
        return when { false in results -> false; null in results -> null; else -> true }
    }
    if (text.startsWith("not ", true)) return cssCondition(text.substring(4), depth + 1, atom)?.not()
    val inner = cssConditionInner(text)
    return atom(inner ?: text) ?: inner?.let { cssCondition(it, depth + 1, atom) }
}

/** Media font-relative units use the initial 16px font, not an author's root font size. */
private fun cssMediaLength(raw: String): Float? {
    val value = Regex("([+]?(?:\\d+(?:\\.\\d*)?|\\.\\d+))(px|rem|em)?", RegexOption.IGNORE_CASE).matchEntire(raw.trim()) ?: return null
    val number = value.groupValues[1].toFloatOrNull()?.takeIf { it.isFinite() && it >= 0f } ?: return null
    return when (value.groupValues[2].lowercase()) {
        "px" -> number
        "em", "rem" -> number * 16f
        "" -> number.takeIf { it == 0f }
        else -> null
    }
}

/** Screen/color-scheme/width queries, including Tailwind's rem breakpoints and negated types. */
internal fun cssMediaMatches(query: String, dark: Boolean, widthDp: Float?): Boolean =
    splitCssTopLevel(query, ',').any { raw ->
        var branch = raw.trim().lowercase().removePrefix("only ")
        // A media-type modifier negates the entire query: `not all and (...)`.
        val negate = Regex("^not\\s+[a-z][a-z-]*(?:\\s|$)").containsMatchIn(branch)
        if (negate) branch = branch.removePrefix("not ").trimStart()
        val result = cssCondition(branch) { feature ->
            val value = feature.trim().lowercase()
            when {
                value == "all" || value == "screen" -> true
                value == "print" || value == "speech" -> false
                Regex("prefers-color-scheme\\s*:\\s*dark").matches(value) -> dark
                Regex("prefers-color-scheme\\s*:\\s*light").matches(value) -> !dark
                else -> {
                    val width = widthDp?.takeIf { it.isFinite() && it >= 0f }
                    if (width == null) null else {
                        val legacy = Regex("(min-width|max-width|width)\\s*:\\s*(.+)").matchEntire(value)
                        if (legacy != null) cssMediaLength(legacy.groupValues[2])?.let { boundary ->
                            when (legacy.groupValues[1]) { "min-width" -> width >= boundary; "max-width" -> width <= boundary; else -> width == boundary }
                        } else {
                            val range = Regex("(.+?)\\s*(<=|>=|<|>|=)\\s*(.+)").matchEntire(value)
                            fun compare(left: Float, op: String, right: Float): Boolean = when (op) {
                                "<" -> left < right; "<=" -> left <= right; ">" -> left > right; ">=" -> left >= right; else -> left == right
                            }
                            if (range == null) null else {
                                val left = range.groupValues[1].trim()
                                val op = range.groupValues[2]
                                val right = range.groupValues[3].trim()
                                when {
                                    left == "width" -> cssMediaLength(right)?.let { compare(width, op, it) }
                                    right == "width" -> cssMediaLength(left)?.let { compare(it, op, width) }
                                    else -> {
                                        val upper = Regex("width\\s*(<=|>=|<|>|=)\\s*(.+)").matchEntire(right)
                                        if (upper == null) null else cssMediaLength(left)?.let { lower ->
                                            cssMediaLength(upper.groupValues[2])?.let { high ->
                                                compare(lower, op, width) && compare(width, upper.groupValues[1], high)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        (if (negate) result?.not() else result) == true
    }

/** Advertise only the declaration subset actually consumed by this native renderer. */
internal fun cssSupportsMatches(query: String): Boolean = cssCondition(query) { raw ->
    val declaration = Regex("([a-z-]+)\\s*:\\s*(.+)", RegexOption.IGNORE_CASE).matchEntire(raw.trim())
        ?: return@cssCondition if (raw.trim().startsWith("selector(", true)) false else null
    val property = declaration.groupValues[1].lowercase()
    val value = declaration.groupValues[2].trim().lowercase()
    when (property) {
        "display" -> value in setOf("none", "block", "inline", "inline-block", "flex", "inline-flex", "grid", "inline-grid", "contents")
        "flex-direction" -> value in setOf("row", "row-reverse", "column", "column-reverse")
        "flex-wrap" -> value in setOf("nowrap", "wrap")
        "width", "height", "min-width", "max-width", "min-height", "max-height", "gap", "row-gap", "column-gap" ->
            cssMediaLength(value) != null || value.matches(Regex("(?:\\d+(?:\\.\\d*)?|\\.\\d+)%"))
        "color", "background-color" -> CssParser.parseColor(value) != null
        else -> false
    }
} == true

/** !important is meaningful only outside strings and balanced groups. */
internal fun cssDeclarationImportant(value: String): Boolean {
    val suffix = Regex("!\\s*important\\s*$", RegexOption.IGNORE_CASE).find(value) ?: return false
    var quote: Char? = null
    var depth = 0
    var index = 0
    while (index < suffix.range.first) {
        val c = value[index]
        if (c == '\\') { index += 2; continue }
        if (quote != null) { if (c == quote) quote = null }
        else if (c == '\'' || c == '"') quote = c
        else if (c == '(' || c == '[' || c == '{') depth++
        else if (c == ')' || c == ']' || c == '}') depth--
        index++
    }
    return quote == null && depth == 0
}
