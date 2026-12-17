package com.yhchat.canary.ui.components.htmltext

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HtmlPositionLayoutTest {
    @Test fun oppositeInsetsStretchOnlyAnAutoSizedAxis() {
        assertEquals(HtmlPositionAxis(10, 260), resolveHtmlPositionAxis(300, 10f, 30f, null, 80))
        assertEquals(HtmlPositionAxis(10, 80), resolveHtmlPositionAxis(300, 10f, 30f, 80f, 120))
        assertEquals(HtmlPositionAxis(190, 80), resolveHtmlPositionAxis(300, null, 30f, null, 80))
        assertEquals(HtmlPositionAxis(0, 80), resolveHtmlPositionAxis(300, null, null, null, 80))
    }

    @Test fun directionResolvesOverconstrainedPhysicalInsets() {
        assertEquals(HtmlPositionAxis(190, 80), resolveHtmlPositionAxis(300, 10f, 30f, 80f, 120, reverse = true))
        assertEquals(HtmlPositionAxis(10, 260), resolveHtmlPositionAxis(300, 10f, 30f, null, 120, reverse = true))
    }

    @Test fun negativeOffsetsArePreservedButNegativeSizesAreNot() {
        assertEquals(HtmlPositionAxis(-20, 80), resolveHtmlPositionAxis(300, -20f, null, null, 80))
        assertEquals(HtmlPositionAxis(100, 0), resolveHtmlPositionAxis(200, 100f, 150f, null, 80))
    }

    @Test fun insetShorthandAndLogicalAxesResolveToPhysicalEdges() {
        assertEquals(HtmlPositionInsets("4px", "1px", "2px", "3px"), htmlPositionInsets(mapOf("inset" to "1px 2px 3px 4px")))
        val declarations = mapOf("inset" to "0", "inset-inline" to "10px 20px", "inset-block-start" to "5px")
        assertEquals(HtmlPositionInsets("10px", "5px", "20px", "0"), htmlPositionInsets(declarations))
        assertEquals(HtmlPositionInsets("20px", "5px", "10px", "0"), htmlPositionInsets(declarations, rtl = true))
    }

    @Test fun percentagesAndCalcResolveAgainstContainingBlock() {
        assertEquals(100f, htmlPositionLength("25%", 400f)!!, 0.001f)
        assertEquals(184f, htmlPositionLength("calc(50% - 1rem)", 400f)!!, 0.001f)
        assertEquals(-20f, htmlPositionLength("-5%", 400f)!!, 0.001f)
        assertNull(htmlPositionLength("auto", 400f))
        assertNull(htmlPositionLength("garbage", 400f))
    }

    @Test fun absoluteAndFixedLeaveFlowWhileRelativeAndStickyKeepTheirSlots() {
        fun element(position: String) = HtmlNode.Element("div", cssDeclarations = mapOf("position" to position))
        assertTrue(htmlIsOutOfFlow(element("absolute")))
        assertTrue(htmlIsOutOfFlow(element("fixed")))
        assertFalse(htmlIsOutOfFlow(element("relative")))
        assertFalse(htmlIsOutOfFlow(element("sticky")))
        assertFalse(htmlIsOutOfFlow(HtmlNode.Text("content")))
    }
}
