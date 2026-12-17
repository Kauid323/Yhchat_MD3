package com.yhchat.canary.ui.components.htmltext

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class HtmlGridLayoutTest {
    private val documentTemplate = """"sidebar sidebar header toc toc"
        "sidebar sidebar toc-popover toc toc"
        "sidebar sidebar main toc toc" 1fr / minmax(min-content,1fr) 0px minmax(0,calc(97rem - 0px - 0px)) 0px minmax(min-content,1fr)""".trimIndent()

    private fun item(area: String) = HtmlNode.Element("div", cssDeclarations = mapOf("grid-area" to area))

    @Test fun documentV2NamedAreasPlaceContentInItsActualRowAndColumn() {
        val template = htmlGridTemplate(mapOf("grid-template" to documentTemplate), width = 390f)
        assertEquals(5, template.columns.size)
        assertEquals(HtmlGridArea(0, 0, 3, 2), template.areas["sidebar"])
        assertEquals(HtmlGridArea(0, 3, 3, 2), template.areas["toc"])
        assertEquals(HtmlGridArea(2, 2), template.areas["main"])
        assertEquals(listOf(HtmlGridArea(2, 2), HtmlGridArea(0, 2), HtmlGridArea(0, 0, 3, 2)),
            htmlGridPlacements(listOf(item("main"), item("header"), item("sidebar")), template))
        assertEquals(listOf(0f, 0f, 390f, 0f, 0f), htmlGridWidths(template.columns, 390f, 0f))
        assertEquals(listOf(124f, 0f, 1552f, 0f, 124f), htmlGridWidths(template.columns, 1800f, 0f))
    }

    @Test fun displayContentsFlattensFormattingBoxesAndHiddenNodesDoNotCreateCells() {
        val main = item("main")
        val contents = HtmlNode.Element("main", style = CssStyle(display = "contents"), children = mutableListOf(
            HtmlNode.Text(" \n "), main,
            HtmlNode.Element("div", style = CssStyle(display = "none"), children = mutableListOf(item("hidden")))
        ))
        assertEquals(listOf(main), htmlGridItems(listOf(contents, HtmlNode.Text("\n")), null))
    }

    @Test fun spanningCellsSkipOccupiedNamedAreasAndKeepRowMajorFlow() {
        val template = htmlGridTemplate(mapOf("grid-template-areas" to "\"nav main main\"", "grid-template-columns" to "repeat(3,1fr)"))
        val twoColumns = HtmlNode.Element("div", cssDeclarations = mapOf("grid-column" to "span 2"))
        assertEquals(listOf(HtmlGridArea(0, 0), HtmlGridArea(0, 1, 1, 2), HtmlGridArea(1, 0, 1, 2), HtmlGridArea(1, 2)),
            htmlGridPlacements(listOf(item("nav"), item("main"), twoColumns, HtmlNode.Text("last")), template))
        assertEquals(listOf(HtmlGridArea(1, 1, 2, 2)), htmlGridPlacements(listOf(item("2 / 2 / span 2 / 4")), template))
    }

    @Test fun rowHeightUsesContentBeforeDistributingOnlySpanDeficits() {
        val areas = listOf(HtmlGridArea(0, 0), HtmlGridArea(1, 0), HtmlGridArea(0, 1, 3, 1), HtmlGridArea(2, 0))
        assertEquals(listOf(20, 10, 100), htmlGridRowHeights(areas, listOf(20, 10, 80, 100), 3, 4).toList())
        val taller = htmlGridRowHeights(areas, listOf(20, 10, 150, 100), 3, 4)
        assertEquals(142, taller.sum()) // Three content rows plus two 4px gaps contain the 150px spanning item.
        assertEquals(listOf(24, 14, 104), taller.toList())
    }

    @Test fun tracksRetainRepeatFractionsCalcAndDefiniteWidths() {
        val tracks = htmlGridTracks("100px repeat(2, minmax(0,1fr)) calc(2rem + 8px)")
        assertNotNull(tracks)
        assertEquals(listOf(100f, 115f, 115f, 40f), htmlGridWidths(requireNotNull(tracks), 400f, 10f))
        assertEquals(listOf(100f, 240f, 40f), htmlGridWidths(requireNotNull(htmlGridTracks("100px minmax(0,500px) 40px")), 400f, 10f))
    }

    @Test fun invalidNonRectangularAreasDoNotCreateMisplacedSpans() {
        val template = htmlGridTemplate(mapOf("grid-template-areas" to "\"a b\" \"b b\"", "grid-template-columns" to "1fr 1fr"))
        assertEquals(emptyMap<String, HtmlGridArea>(), template.areas)
        assertEquals(listOf(HtmlGridArea(0, 0), HtmlGridArea(0, 1), HtmlGridArea(1, 0)),
            htmlGridPlacements(List(3) { HtmlNode.Text("$it") }, template))
    }
}
