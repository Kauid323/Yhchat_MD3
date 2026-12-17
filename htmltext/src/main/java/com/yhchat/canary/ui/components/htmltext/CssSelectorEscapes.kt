package com.yhchat.canary.ui.components.htmltext

/** Escapes stay inert while selectors are tokenized; restore identifier/attribute values after parsing. */
internal data class CssSelectorEscapes(val text: String, private val replacements: Map<String, String>) {
    fun restore(value: String): String {
        if (replacements.isEmpty()) return value
        val tokens = Regex(replacements.keys.joinToString("|") { Regex.escape(it) })
        return tokens.replace(value) { replacements.getValue(it.value) }
    }
}

/**
 * CSS Syntax consume-an-escaped-code-point. Replacing escapes with ordinary identifier
 * characters prevents an escaped colon, bracket, whitespace or combinator being parsed
 * as selector grammar. Never unescape a whole selector before splitting compounds.
 */
internal fun maskCssSelectorEscapes(raw: String): CssSelectorEscapes? {
    var prefix = "CssEscapedIdentifier"
    while (raw.contains(prefix)) prefix += "X"
    val replacements = linkedMapOf<String, String>()
    val result = StringBuilder()
    var cursor = 0
    while (cursor < raw.length) {
        val char = raw[cursor++]
        if (char != '\\') { result.append(char); continue }
        if (cursor >= raw.length || raw[cursor] in "\n\r\u000c") return null
        val start = cursor
        while (cursor < raw.length && cursor - start < 6 && raw[cursor].digitToIntOrNull(16) != null) cursor++
        val decoded = if (cursor > start) {
            val code = raw.substring(start, cursor).toInt(16)
            if (cursor < raw.length && raw[cursor] in " \t\n\r\u000c") {
                val whitespace = raw[cursor++]
                if (whitespace == '\r' && raw.getOrNull(cursor) == '\n') cursor++
            }
            String(Character.toChars(if (code == 0 || code > 0x10ffff || code in 0xd800..0xdfff) 0xfffd else code))
        } else raw[cursor++].let { if (it == '\u0000') "\ufffd" else it.toString() }
        val placeholder = prefix + replacements.size + "End"
        replacements[placeholder] = decoded
        result.append(placeholder)
    }
    return CssSelectorEscapes(result.toString(), replacements)
}
