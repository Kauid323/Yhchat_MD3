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
            val atName = header.takeWhile { !it.isWhitespace() }.lowercase()
            val argument = header.dropWhile { !it.isWhitespace() }.trim()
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
                atName == "@scope" -> if (scope == null && argument.startsWith('(') && argument.endsWith(')')) {
                    val root = argument.substring(1, argument.lastIndex).trim()
                    if (root.isNotEmpty()) walk(css, bodyStart, bodyEnd, parent, depth + 1, root)
                }
                header.startsWith('@') -> Unit // @supports/container/keyframes/import/etc are not evaluated.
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

/** A deliberately conservative screen/color-scheme/width media-query subset. */
internal fun cssMediaMatches(query: String, dark: Boolean, widthDp: Float?): Boolean =
    splitCssTopLevel(query, ',').any { raw ->
        val branch = raw.trim().lowercase().replace(Regex("\\s*:\\s*"), ":")
            .replace(Regex("\\(\\s+"), "(").replace(Regex("\\s+\\)"), ")")
        // Unknown queries, including unsupported negations, must not enable hidden styles.
        val terms = branch.removePrefix("only ").split(Regex("\\s+and\\s+"))
        terms.isNotEmpty() && terms.all { term ->
            when (val value = term.trim()) {
                "all", "screen" -> true
                "(prefers-color-scheme: dark)", "(prefers-color-scheme:dark)" -> dark
                "(prefers-color-scheme: light)", "(prefers-color-scheme:light)" -> !dark
                else -> {
                    val feature = Regex("\\(\\s*(min-width|max-width|width)\\s*:\\s*(\\d+(?:\\.\\d+)?)px\\s*\\)").matchEntire(value)
                    val width = widthDp?.takeIf { it.isFinite() && it >= 0f }
                    if (feature == null || width == null) false else {
                        val boundary = feature.groupValues[2].toFloatOrNull()
                        boundary != null && when (feature.groupValues[1]) {
                            "min-width" -> width >= boundary
                            "max-width" -> width <= boundary
                            else -> width == boundary
                        }
                    }
                }
            }
        }
    }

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
