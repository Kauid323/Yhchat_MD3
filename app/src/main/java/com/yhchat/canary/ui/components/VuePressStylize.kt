package com.yhchat.canary.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.unit.em

/**
 * Apply only to rendered prose TEXT nodes, never to code, link targets or HTML.
 * Keeping subsequences preserves annotations/styles supplied by the Markdown renderer.
 * Spoilers are concealed until the host passes revealSpoilers=true.
 */
internal fun stylizeMarkdownText(
    text: AnnotatedString,
    markColor: Color,
    revealSpoilers: Boolean = false
): AnnotatedString {
    if (text.length > 256 * 1024) return text
    val source = text.text
    return buildAnnotatedString {
        var index = 0
        var copied = 0
        while (index < source.length) {
            if (source[index] == '\\' && index + 1 < source.length) { index += 2; continue }
            val delimiter = when {
                source.startsWith("==", index) -> "=="
                source.startsWith("!!", index) -> "!!"
                source[index] == '^' && source.getOrNull(index + 1) != '^' -> "^"
                source[index] == '~' && source.getOrNull(index + 1) != '~' && source.getOrNull(index - 1) != '~' -> "~"
                else -> { index++; continue }
            }
            val innerStart = index + delimiter.length
            var end = innerStart
            while (end < source.length && source[end] != '\n') {
                if (source[end] == '\\') { end += 2; continue }
                if (source.startsWith(delimiter, end)) break
                end++
            }
            if (end >= source.length || !source.startsWith(delimiter, end) || end == innerStart ||
                source[innerStart].isWhitespace() || source[end - 1].isWhitespace() ||
                (delimiter.length == 1 && source.substring(innerStart, end).any { it.isWhitespace() })
            ) { index += delimiter.length; continue }
            append(text.subSequence(copied, index))
            val start = length
            append(text.subSequence(innerStart, end))
            val style = when (delimiter) {
                "==" -> SpanStyle(background = markColor)
                "!!" -> if (revealSpoilers) SpanStyle(background = markColor.copy(alpha = 0.2f))
                    else SpanStyle(color = Color.Transparent, background = markColor)
                "^" -> SpanStyle(baselineShift = BaselineShift.Superscript, fontSize = 0.75.em)
                else -> SpanStyle(baselineShift = BaselineShift.Subscript, fontSize = 0.75.em)
            }
            addStyle(style, start, length)
            if (delimiter == "!!") addStringAnnotation("VUEPRESS_SPOILER", "spoiler", start, length)
            index = end + delimiter.length
            copied = index
        }
        append(text.subSequence(copied, source.length))
    }
}

/** Explicit heading id, shared by anchor extraction and display; unknown attrs remain visible. */
internal data class VuePressHeadingAttributes(val text: String, val id: String?)

internal fun vuePressHeadingAttributes(text: String): VuePressHeadingAttributes {
    val match = Regex("""\s+\{#([A-Za-z_\p{L}][\p{L}\p{N}_:.\-]*)\}\s*$""").find(text)
        ?: return VuePressHeadingAttributes(text, null)
    return VuePressHeadingAttributes(text.substring(0, match.range.first), match.groupValues[1])
}
