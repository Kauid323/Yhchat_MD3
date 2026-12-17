package com.yhchat.canary.ui.components.htmltext

sealed class HtmlNode {
    data class Element(
        val tag: String,
        val style: CssStyle = CssStyle(),
        val attrs: Map<String, String> = emptyMap(),
        val children: MutableList<HtmlNode> = mutableListOf(),
        val cssDeclarations: Map<String, String> = emptyMap(),
        val firstLetterDeclarations: Map<String, String> = emptyMap(),
        val keyframes: Map<String, List<HtmlCssKeyframe>> = emptyMap()
    ) : HtmlNode()

    data class Text(
        val text: String
    ) : HtmlNode()
}

internal fun isInlineTag(tag: String): Boolean = when (tag) {
    "a", "abbr", "acronym", "b", "code", "em", "i", "mark", "small", "big", "span", "strong", "sub", "sup", "u", "s",
    "cite", "dfn", "var", "kbd", "samp", "tt", "font", "q", "time", "data", "bdi", "bdo", "ruby", "rt", "rp", "wbr", "ins", "del", "strike" -> true
    else -> false
}

internal fun isBlockTag(tag: String): Boolean = when (tag) {
    "html", "body", "main", "section", "article", "header", "footer", "nav", "aside", "figure", "figcaption", "hr",
    "blockquote", "caption", "details", "div", "h1", "h2", "h3", "h4", "h5", "h6",
    "center", "marquee", "address", "hgroup", "search", "menu", "dl", "dt", "dd", "form", "fieldset", "legend", "dialog",
    "li", "ol", "p", "pre", "summary", "table", "tbody", "td", "tfoot", "th", "thead", "tr", "ul" -> true
    else -> false
}
