package com.yhchat.canary.ui.components.htmltext

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HtmlMessageStyleTest {
    @Test fun shorthandKeepsUrlParametersCoverAndPercentageLimit() {
        val url = "https://example.org/image(a).jpg?dpr=2&pid=ImgDetMain&o=7&rm=3"
        val css = CssParser.parseStyle("background:url('$url') no-repeat; background-size:cover; max-width:80%")
        assertEquals(url, css.backgroundImage)
        assertEquals("cover", css.backgroundImageSize)
        assertEquals(0.8f, css.maxWidthPercent)
        assertNull(css.mergeText(CssStyle()).backgroundImage)
        assertNull(resolveHtmlHttpUrl("file:///local.png", null))
    }

    @Test fun badgeKeepsItsOwnBackgroundBorderAndTextColor() {
        val badge = CssParser.parseStyle("background-color:#FEDB7E;color:#503233;border:2px solid #FD9269;" +
            "font-size:1.1em;padding:2px 6px;border-radius:15px", darkTheme = true)
        assertEquals(Color(0xFFFEDB7E), badge.backgroundColor)
        assertEquals(Color(0xFF503233), badge.color)
        assertEquals(6.dp, badge.paddingLeft)
        assertEquals(15.dp, badge.borderRadius)
        // The parser expands border into individual sides before applying the cascade.
        listOf(badge.borderTop, badge.borderRight, badge.borderBottom, badge.borderLeft).forEach { side ->
            val border = parseHtmlBorder(side, Color.Black)
            assertEquals(2.dp, border.width)
            assertEquals(Color(0xFFFD9269), border.color)
        }
    }

    @Test fun summaryPreservesInlineBadgeAndCustomLink() {
        val label = HtmlNode.Element("span", CssParser.parseStyle(
            "display:inline-block;background:#0099cc;color:#fff;border-radius:99px;padding:2px 6px;margin:0 4px"
        ), children = mutableListOf(HtmlNode.Text("群规")))
        val url = "yunhu://post-detail?id=47263"
        val link = HtmlNode.Element("a", CssParser.parseStyle("color:#0099cc"), mapOf("href" to url),
            mutableListOf(HtmlNode.Text("特色")))
        var boxed: String? = null
        val text = buildHtmlInlineText(listOf(HtmlNode.Text("你好"), label, link), CssStyle(), Color.Blue) { node, value, style ->
            assertEquals(Color.White, style.color)
            assertEquals(Color(0xFF0099CC), node.style.backgroundColor)
            boxed = value
            "badge"
        }
        assertEquals("群规", boxed)
        assertEquals("你好群规特色", text.text)
        assertEquals(url, text.getStringAnnotations("URL", 0, text.length).single().item)
        assertEquals(Color(0xFF0099CC), text.spanStyles.last().item.color)
    }

    @Test fun customRuleSurvivesBorderReset() {
        val css = CssParser.parseStyle("border:none;border-top:1px solid #0099cc;margin:0 0 15px 0;max-width:120px")
        assertEquals(120.dp, css.maxWidth)
        assertEquals(15.dp, css.marginBottom)
        assertEquals(Color(0xFF0099CC), parseHtmlBorder(css.borderTop, Color.Black).color)
    }
}
