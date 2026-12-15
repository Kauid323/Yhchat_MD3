package com.yhchat.canary.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class MarkdownEmbedsTest {
    private fun fragments(source: String) = embeddedHtmlRanges(source).map { source.substring(it) }

    @Test fun nestedMarkupKeepsOriginalSourceAndMarkdownBoundaries() {
        val html = "<section title='a > b'><table><tr><td><div>A</div></td></tr></table></section>"
        assertEquals(listOf(html), fragments("**前** $html [后](https://example.org)"))
    }

    @Test fun adjacentStylesAndElementsRemainInOneDocument() {
        val html = "<style>.a { color:red }</style>\n<article class=a>正文</article><img src='cover.png'>"
        assertEquals(listOf(html), fragments(html))
    }

    @Test fun detailsAndOtherElementsUseTheSameParser() {
        val details = "<details open><summary>标题</summary><b>内容</b></details>"
        assertEquals(listOf(details, "<mark>高亮</mark>"), fragments("$details **Markdown** <mark>高亮</mark>"))
    }

    @Test fun codeEscapesLinksAndAutolinksStayMarkdown() {
        val source = "`<i>code</i>` \\<img src=x> [x](<folder>) <https://example.org> <a@b.org>\n" +
            "```html\n<div>example</div>\n```\n\n    <div>indented</div>\n\n<em>real</em>"
        assertEquals(listOf("<em>real</em>"), fragments(source))
    }

    @Test fun plainTextAndUnclosedTagsDoNotConsumeMarkdown() {
        assertEquals(emptyList<String>(), fragments("1 < 2 > 0, List<T>, <div> **still Markdown**"))
    }

    @Test fun unicodeAndWindowsLineEndingsPreserveOffsets() {
        assertEquals(listOf("<span>🌱</span>"), fragments("🎉\r\n\r\n<span>🌱</span>\r\nend"))
    }
}
