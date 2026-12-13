package com.yhchat.canary.ui.components.htmltext

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.sp

/** Native equivalents of HTML UA defaults and obsolete presentation hints. Author CSS wins. */
internal fun htmlPresentationStyle(node: HtmlNode.Element): CssStyle {
    val attrs = node.attrs
    val fontSize = if (node.tag == "font") attrs["size"]?.trim()?.let { raw ->
        val n = raw.toIntOrNull() ?: return@let null
        val size = (if (raw.startsWith('+') || raw.startsWith('-')) 3 + n else n).coerceIn(1, 7)
        listOf(10, 13, 16, 18, 24, 32, 48)[size - 1].sp
    } else null
    val defaults = when (node.tag) {
        "center" -> CssStyle(textAlign = TextAlign.Center)
        "font" -> CssStyle(color = attrs["color"]?.let { CssParser.parseColor(it) }, fontSize = fontSize, fontFamily = attrs["face"])
        "b", "strong" -> CssStyle(fontWeight = FontWeight.Bold)
        "i", "em", "cite", "dfn", "var", "address" -> CssStyle(fontStyle = FontStyle.Italic)
        "u", "ins" -> CssStyle(textDecoration = TextDecoration.Underline)
        "s", "strike", "del" -> CssStyle(textDecoration = TextDecoration.LineThrough)
        "tt", "code", "kbd", "samp" -> CssStyle(fontFamily = "monospace")
        "mark" -> CssStyle(backgroundColor = Color(0xFFFFEB3B), color = Color.Black)
        else -> CssStyle()
    }
    return defaults.mergeWith(node.style)
}
