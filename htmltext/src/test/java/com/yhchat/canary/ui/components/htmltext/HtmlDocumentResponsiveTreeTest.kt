package com.yhchat.canary.ui.components.htmltext

import androidx.compose.ui.unit.dp
import org.junit.Assert.*
import org.junit.Test

class HtmlDocumentResponsiveTreeTest {
    private fun tree(width: Float): HtmlNode.Element {
        val css = requireNotNull(javaClass.getResource("/document-v2-responsive.css")).readText()
        return parseHtmlTree("""<style>@layer utilities{.layout-defaults{--fd-header-height:0px;--fd-sidebar-width:0px;--fd-toc-width:0px}}$css</style>
            <div id="nd-docs-layout" class="grid layout-defaults" style="--spacing:.25rem">
              <header id="header" class="[grid-area:header] md:hidden max-md:layout:[--fd-header-height:--spacing(14)]" style="height:var(--fd-header-height)">Header</header>
              <aside id="sidebar" class="[grid-area:sidebar] max-md:hidden md:layout:[--fd-sidebar-width:268px]" style="width:var(--fd-sidebar-width)">Sidebar</aside>
              <main class="contents"><article id="article" class="[grid-area:main] inline-flex">Content</article></main>
              <div id="toc" class="[grid-area:toc] max-xl:hidden xl:layout:[--fd-toc-width:268px]" style="width:var(--fd-toc-width)">TOC</div>
            </div>""".trimIndent(), viewportWidthDp = width, viewportHeightDp = 844f)
    }

    private fun HtmlNode.Element.byId(id: String): HtmlNode.Element =
        if (attrs["id"] == id) this else children.filterIsInstance<HtmlNode.Element>().firstNotNullOfOrNull {
            runCatching { it.byId(id) }.getOrNull()
        } ?: error("Missing $id")

    @Test fun mobileUsesRemBreakpointEscapedClassesAndDescendantLayoutVariables() {
        val root = tree(390f)
        assertEquals(56.dp, root.byId("header").style.height)
        assertEquals("header", root.byId("header").cssDeclarations["grid-area"])
        assertTrue(root.byId("sidebar").isHiddenHtmlNode())
        assertTrue(root.byId("toc").isHiddenHtmlNode())
        assertEquals("main", root.byId("article").cssDeclarations["grid-area"])
        assertEquals("inline-flex", root.byId("article").style.display)
    }

    @Test fun desktopRecomputesAncestorVariablesFromMatchedDescendants() {
        val root = tree(1440f)
        assertTrue(root.byId("header").isHiddenHtmlNode())
        assertFalse(root.byId("sidebar").isHiddenHtmlNode())
        assertFalse(root.byId("toc").isHiddenHtmlNode())
        assertEquals(268.dp, root.byId("sidebar").style.width)
        assertEquals(268.dp, root.byId("toc").style.width)
    }

    @Test fun relativeChildHasAndNotDoNotBroadenUnsupportedSiblingSelectors() {
        val root = parseHtmlTree("""<style>
            #a:has(> .flag){width:10px} #b:has(> .flag){width:20px}
            #b:has(.flag):not(.excluded){height:30px} #b:has(+ .flag){height:99px}
            .md\:flex{display:flex} .\31 23{width:40px}
            </style><div id="a"><i class="flag"></i></div>
            <div id="b"><section><i class="flag"></i></section></div>
            <div id="escaped" class="md:flex 123"></div>""")
        assertEquals(10.dp, root.byId("a").style.width)
        assertNull(root.byId("b").style.width)
        assertEquals(30.dp, root.byId("b").style.height)
        assertEquals("flex", root.byId("escaped").style.display)
        assertEquals(40.dp, root.byId("escaped").style.width)
    }

    @Test fun motionAndPositionDeclarationsSurviveNativeTreePreparation() {
        val root = parseHtmlTree("""<style>@keyframes fade{from{opacity:0;transform:translateX(-10px)}to{opacity:1;transform:none}}</style>
            <div id="motion" style="animation:fade 1s ease;opacity:.8;position:absolute;right:10px;grid-area:main;flex-basis:20%;order:2"></div>""")
        assertEquals(2, root.keyframes.getValue("fade").size)
        assertEquals("fade 1s ease", root.byId("motion").cssDeclarations["animation"])
        assertEquals("absolute", root.byId("motion").cssDeclarations["position"])
        assertEquals("20%", root.byId("motion").cssDeclarations["flex-basis"])
        assertEquals(0f, CssParser.parseStyle("flex:initial").flexGrow)
    }
}
