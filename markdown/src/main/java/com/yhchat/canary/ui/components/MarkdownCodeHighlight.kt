package com.yhchat.canary.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import com.hrm.codehigh.ast.TokenType
import com.hrm.codehigh.lexer.LanguageRegistry
import java.util.Locale

private const val MAX_HIGHLIGHT_CODE_LENGTH = 100_000
private const val MAX_HIGHLIGHT_SPANS = 30_000
private val codeHighLock = Any()

private data class CodeHighlightKey(val code: String, val language: String)
private data class PreparedCodeHighlight(val light: AnnotatedString, val dark: AnnotatedString, val weight: Int)

private object MarkdownCodeHighlightCache {
    private const val MAX_ENTRIES = 48
    private const val MAX_WEIGHT = 1_000_000
    private val entries = LinkedHashMap<CodeHighlightKey, PreparedCodeHighlight>(MAX_ENTRIES, 0.75f, true)
    private var weight = 0

    @Synchronized
    fun get(key: CodeHighlightKey): PreparedCodeHighlight? = entries[key]

    @Synchronized
    fun put(key: CodeHighlightKey, prepared: PreparedCodeHighlight) {
        if (prepared.weight > MAX_WEIGHT) return
        entries.remove(key)?.let { weight -= it.weight }
        entries[key] = prepared
        weight += prepared.weight
        val iterator = entries.entries.iterator()
        while (entries.size > MAX_ENTRIES || weight > MAX_WEIGHT) {
            weight -= iterator.next().value.weight
            iterator.remove()
        }
    }
}

/** Populate both app palettes off the UI thread without caching any composition state. */
internal fun warmMarkdownCodeHighlight(code: String, language: String?) {
    highlightMarkdownCode(code, language, dark = false)
}

/**
 * CodeHigh 1.3.0 parser-only integration. The released Android AAR declares minSdk 23.
 * Tokenize the whole source before line slicing so block comments and multiline strings
 * retain their lexer context. Returned text and offsets are always the original code.
 * VuePress line marks, line numbers, search styling and copy UI remain owned by the host.
 */
internal fun highlightMarkdownCode(code: String, language: String?, dark: Boolean): AnnotatedString {
    if (code.isEmpty() || code.length > MAX_HIGHLIGHT_CODE_LENGTH) return AnnotatedString(code)
    val normalizedLanguage = language.orEmpty().trim().lowercase(Locale.ROOT)
        .takeWhile { !it.isWhitespace() && it != '{' && it != ':' }
    if (normalizedLanguage.isEmpty()) return AnnotatedString(code)
    val key = CodeHighlightKey(code, normalizedLanguage)
    MarkdownCodeHighlightCache.get(key)?.let { return if (dark) it.dark else it.light }
    val plain = AnnotatedString(code)
    val tokens = try {
        // The published registry lazily mutates its defaults without synchronization.
        // Keep lookup and tokenization together for callers on different dispatchers.
        synchronized(codeHighLock) { LanguageRegistry.get(normalizedLanguage)?.tokenize(code) }
    } catch (_: Exception) {
        // Do not retain a transient lexer failure as a successful warmup.
        return plain
    }
    val light = AnnotatedString.Builder(code)
    val darkTheme = AnnotatedString.Builder(code)
    if (tokens != null && tokens.size <= MAX_HIGHLIGHT_SPANS) {
        tokens.forEach { token ->
            val lightColor = codeTokenColor(token.type, false) ?: return@forEach
            val darkColor = codeTokenColor(token.type, true) ?: return@forEach
            val start = token.range.first
            val last = token.range.last
            // A partial/unknown lexer result must never rewrite or index beyond the source.
            if (start >= 0 && last >= start && last < code.length) {
                light.addStyle(SpanStyle(color = lightColor), start, last + 1)
                darkTheme.addStyle(SpanStyle(color = darkColor), start, last + 1)
            }
        }
    }
    val lightText = light.toAnnotatedString()
    val darkText = darkTheme.toAnnotatedString()
    val prepared = PreparedCodeHighlight(
        lightText, darkText, code.length * 2 + lightText.spanStyles.size * 32
    )
    MarkdownCodeHighlightCache.put(key, prepared)
    return if (dark) prepared.dark else prepared.light
}

/** App-owned syntax palette; no duplicate CodeHigh renderer/theme dependency is needed. */
private fun codeTokenColor(type: TokenType, dark: Boolean): Color? = when (type) {
    TokenType.KEYWORD -> if (dark) Color(0xFFC792EA) else Color(0xFF9C2455)
    TokenType.STRING -> if (dark) Color(0xFFC3E88D) else Color(0xFF16613E)
    TokenType.NUMBER, TokenType.CONSTANT -> if (dark) Color(0xFFF78C6C) else Color(0xFF98521B)
    TokenType.COMMENT -> if (dark) Color(0xFF969DAA) else Color(0xFF626C78)
    TokenType.TYPE, TokenType.BUILTIN -> if (dark) Color(0xFFFFCB6B) else Color(0xFF795E26)
    TokenType.FUNCTION -> if (dark) Color(0xFF82AAFF) else Color(0xFF2459A6)
    TokenType.ANNOTATION, TokenType.DECORATOR -> if (dark) Color(0xFFFFCB6B) else Color(0xFF946415)
    TokenType.OPERATOR -> if (dark) Color(0xFF89DDFF) else Color(0xFF286B80)
    TokenType.VARIABLE -> if (dark) Color(0xFFF07178) else Color(0xFFA63D40)
    TokenType.PUNCTUATION, TokenType.IDENTIFIER, TokenType.PLAIN -> null
}
