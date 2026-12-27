package com.yhchat.canary.ui.components.htmltext

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HtmlFlexLayoutTest {
    @Test fun flexOneUsesZeroBasisAndReservesFixedSidebar() {
        val sizes = resolveHtmlFlexLengths(listOf(
            HtmlFlexLength(240f, shrink = 0f),
            HtmlFlexLength(0f, grow = 1f, minimum = 0)
        ), 1000)
        assertEquals(listOf(240, 760), sizes)
    }

    @Test fun shrinkUsesScaledFlexBasisRatherThanEqualWeights() {
        assertEquals(listOf(100, 200), resolveHtmlFlexLengths(listOf(
            HtmlFlexLength(200f), HtmlFlexLength(400f)
        ), 300))
    }

    @Test fun automaticMinimumFreezesAndRedistributesRemainingShortage() {
        assertEquals(listOf(180, 120), resolveHtmlFlexLengths(listOf(
            HtmlFlexLength(200f, minimum = 180), HtmlFlexLength(400f, minimum = 0)
        ), 300))
    }

    @Test fun maxWidthFreezesGrowingItemAndGivesRestToOtherItem() {
        assertEquals(listOf(120, 380), resolveHtmlFlexLengths(listOf(
            HtmlFlexLength(100f, grow = 1f, maximum = 120), HtmlFlexLength(100f, grow = 1f)
        ), 500))
    }

    @Test fun fractionalGrowFactorsLeaveSpaceForJustification() {
        assertEquals(listOf(50, 50), resolveHtmlFlexLengths(listOf(
            HtmlFlexLength(0f, grow = .25f), HtmlFlexLength(0f, grow = .25f)
        ), 200))
    }

    @Test fun unboundedColumnDoesNotInventInfiniteFreeSpace() {
        assertEquals(listOf(80, 120), resolveHtmlFlexLengths(listOf(
            HtmlFlexLength(80f, grow = 1f), HtmlFlexLength(120f, grow = 1f)
        ), null))
    }

    @Test fun roundingPreservesTotalAndNoShrinkPreservesOverflow() {
        assertEquals(listOf(34, 34, 33), resolveHtmlFlexLengths(List(3) { HtmlFlexLength(0f, grow = 1f) }, 101))
        assertEquals(listOf(80, 80), resolveHtmlFlexLengths(List(2) { HtmlFlexLength(80f, shrink = 0f) }, 100))
    }

    @Test fun wrapCollectsHypotheticalSizesWithRealMainAxisGap() {
        assertEquals(listOf(listOf(0, 1), listOf(2)), htmlFlexLineIndices(listOf(90f, 90f, 90f), 200, 10, true))
        assertEquals(listOf(listOf(0), listOf(1), listOf(2)), htmlFlexLineIndices(listOf(150f, 90f, 90f), 180, 10, true))
        assertEquals(listOf(listOf(0, 1, 2)), htmlFlexLineIndices(listOf(90f, 90f, 90f), null, 10, true))
    }

    @Test fun justifyContentKeepsGapSeparateFromDistributedFreeSpace() {
        assertEquals(0f to 30f, htmlFlexPacking("space-between", 60f, 3))
        assertEquals(10f to 20f, htmlFlexPacking("space-around", 60f, 3))
        assertEquals(15f to 15f, htmlFlexPacking("space-evenly", 60f, 3))
        assertEquals(-10f to 0f, htmlFlexPacking("center", -20f, 2))
        assertEquals(0f to 0f, htmlFlexPacking("space-between", -20f, 2))
    }

    @Test fun minContentFallbackKeepsWordsButAllowsWhitespaceAndCjkBreaks() {
        val font = 16f
        assertEquals(
            estimateHtmlFlexContentWidth(HtmlNode.Text("unbreakable"), font),
            estimateHtmlFlexMinContentWidth(HtmlNode.Text("short unbreakable"), font),
            .01f
        )
        assertEquals(
            estimateHtmlFlexContentWidth(HtmlNode.Text("群"), font),
            estimateHtmlFlexMinContentWidth(HtmlNode.Text("群聊信息"), font),
            .01f
        )
        assertEquals(0f, estimateHtmlFlexMinContentWidth(HtmlNode.Element("span", attrs = mapOf("hidden" to ""))), .01f)
        val children: MutableList<HtmlNode> = mutableListOf(
            HtmlNode.Element("span", children = mutableListOf(HtmlNode.Text("one two"))),
            HtmlNode.Element("span", children = mutableListOf(HtmlNode.Text("three four")))
        )
        val nowrap = HtmlNode.Element("div", style = CssStyle(display = "flex"), children = children)
        val wrap = HtmlNode.Element("div", style = CssStyle(display = "flex", flexWrap = "wrap"), children = children)
        assertEquals(
            estimateHtmlFlexMinContentWidth(children[0]) + estimateHtmlFlexMinContentWidth(children[1]),
            estimateHtmlFlexMinContentWidth(nowrap), .01f
        )
        assertEquals(
            maxOf(estimateHtmlFlexMinContentWidth(children[0]), estimateHtmlFlexMinContentWidth(children[1])),
            estimateHtmlFlexMinContentWidth(wrap), .01f
        )
    }

    @Test fun unsupportedIntrinsicFallbackUsesIconAttributeRatherThanEqualRowShare() {
        assertEquals(24f, estimateHtmlFlexContentWidth(HtmlNode.Element("svg", attrs = mapOf("width" to "24"))), .01f)
        assertEquals(32f, estimateHtmlFlexContentWidth(HtmlNode.Text("菜单"), 16f), .01f)
        assertEquals(8.8f, estimateHtmlFlexContentWidth(HtmlNode.Text("A"), 16f), .01f)
    }

    @Test fun boundedColumnDoesNotCollapseAutoHeightSubcomposeChildren() {
        // A directory/header inside a viewport-bounded column is a real content-height
        // item even when a BoxWithConstraints descendant rejects intrinsic queries.
        assertTrue(htmlFlexMeasureNaturalColumn(row = false, mainBounded = true, missingContentBasis = true, grow = 0f))
        assertFalse(htmlFlexMeasureNaturalColumn(row = false, mainBounded = true, missingContentBasis = true, grow = 1f))
        assertFalse(htmlFlexMeasureNaturalColumn(row = false, mainBounded = true, missingContentBasis = false, grow = 0f))
        assertFalse(htmlFlexMeasureNaturalColumn(row = true, mainBounded = true, missingContentBasis = true, grow = 0f))
        assertTrue(htmlFlexMeasureNaturalColumn(row = false, mainBounded = false, missingContentBasis = false, grow = 1f))
        // Once naturally measured, preserve its real height while allocating the
        // remaining viewport to an explicitly flexible scrolling-content item.
        assertEquals(listOf(72, 408), resolveHtmlFlexLengths(listOf(
            HtmlFlexLength(72f, shrink = 0f, minimum = 72, maximum = 72),
            HtmlFlexLength(0f, grow = 1f)
        ), 480))
    }

    @Test fun growingBoundedColumnFallbackEstimatesDirectoryContentHeight() {
        val toc = HtmlNode.Element("nav", children = mutableListOf(
            HtmlNode.Element("div", children = mutableListOf(HtmlNode.Text("Overview"))),
            HtmlNode.Element("div", children = mutableListOf(HtmlNode.Text("Getting started"))),
            HtmlNode.Element("div", children = mutableListOf(HtmlNode.Text("API reference")))
        ))
        val estimated = estimateHtmlFlexContentHeight(toc, 240f, 16f)
        assertEquals(57.6f, estimated, .01f)
        assertTrue(estimateHtmlFlexContentHeight(HtmlNode.Text("A long heading that wraps"), 48f, 16f) > 19.2f)
        assertEquals(0f, estimateHtmlFlexContentHeight(HtmlNode.Element("div", attrs = mapOf("hidden" to "")), 240f), .01f)
    }

    @Test fun complexFlexChildrenSkipRecursiveIntrinsicQueries() {
        val nested = HtmlNode.Element("div", style = CssStyle(display = "flex"), children = mutableListOf(
            HtmlNode.Element("img", attrs = mapOf("src" to "https://example.invalid/avatar.gif")),
            HtmlNode.Element("details", children = mutableListOf(HtmlNode.Text("summary")))
        ))
        assertFalse(canUseHtmlFlexIntrinsic(nested))
        assertTrue(canUseHtmlFlexIntrinsic(HtmlNode.Element("span", children = mutableListOf(HtmlNode.Text("name")))))
    }
}
