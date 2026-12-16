package com.yhchat.canary.ui.components.htmltext

import org.junit.Assert.assertEquals
import org.junit.Test

class HtmlPageSizeTest {
    @Test fun testPagePreservesContentBeyondFormerSizeLimit() {
        val text = "页".repeat(2 * 1024 * 1024)
        val parsed = parseNativeHtmlDocument(
            "<html><body><p>$text</p><div id='tail'>完整结尾</div></body></html>",
            HtmlParseLimits.TestPage
        )
        assertEquals(text, parsed.document.selectFirst("p")!!.wholeText())
        assertEquals("完整结尾", parsed.document.getElementById("tail")!!.text())
    }

    @Test(expected = IllegalArgumentException::class)
    fun chatMessageStillUsesItsOwnSizeBudget() {
        val limit = requireNotNull(HtmlParseLimits.Message.maxInputLength)
        parseNativeHtmlDocument("x".repeat(limit + 1), HtmlParseLimits.Message)
    }
}
