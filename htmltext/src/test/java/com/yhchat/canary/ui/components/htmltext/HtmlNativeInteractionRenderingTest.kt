package com.yhchat.canary.ui.components.htmltext

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Test

class HtmlNativeInteractionRenderingTest {
    @Test fun delegatedInlineDescendantsKeepTheDeepestTargetWithoutOverlappingLinks() {
        val child = HtmlNode.Element("span", attrs = mapOf("data-native-event-href" to "native-html-js:child"),
            children = mutableListOf(HtmlNode.Text("child")))
        val parent = HtmlNode.Element("span", attrs = mapOf("data-native-event-href" to "native-html-js:parent"),
            children = mutableListOf(HtmlNode.Text("A"), child, HtmlNode.Text("Z")))
        val text = buildHtmlInlineText(listOf(parent), CssStyle(), Color.Blue)
        assertEquals("AchildZ", text.text)
        assertEquals(listOf("native-html-js:parent", "native-html-js:child", "native-html-js:parent"), htmlClickRanges(text).map { it.item })
        assertEquals(listOf(0 to 1, 1 to 6, 6 to 7), htmlClickRanges(text).map { it.start to it.end })
    }

    @Test fun identicalParentAndChildRangesPreferTheChild() {
        val child = HtmlNode.Element("span", attrs = mapOf("data-native-event-href" to "native-html-js:child"),
            children = mutableListOf(HtmlNode.Text("click")))
        val parent = HtmlNode.Element("a", attrs = mapOf("href" to "https://example.test", "data-native-event-href" to "native-html-js:parent"),
            children = mutableListOf(child))
        val text = buildHtmlInlineText(listOf(parent), CssStyle(), Color.Blue)
        assertEquals("native-html-js:child", htmlClickRanges(text).single().item)
    }
}
