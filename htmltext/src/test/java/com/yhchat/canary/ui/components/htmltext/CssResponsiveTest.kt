package com.yhchat.canary.ui.components.htmltext

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CssResponsiveTest {
    @Test fun realDocumentRulesSelectMobileAndDesktopBreakpoints() {
        val css = requireNotNull(javaClass.getResource("/document-v2-responsive.css")).readText()
        val mobile = readCssStylesheets(listOf(css), false, 390f)
        val desktop = readCssStylesheets(listOf(css), false, 1440f)
        assertTrue(mobile.any { it.selector == ".max-xl\\:hidden" })
        assertTrue(mobile.any { it.selector == ".max-md\\:flex" })
        assertFalse(mobile.any { it.selector == ".md\\:hidden" })
        assertFalse(desktop.any { it.selector == ".max-xl\\:hidden" })
        assertTrue(desktop.any { it.selector == ".md\\:hidden" })
        assertTrue(mobile.any { it.declarations == "--fd-header-height:calc(var(--spacing) * 14)" && "max-md" in it.selector })
        assertFalse(mobile.any { it.declarations == "--fd-sidebar-width:268px" })
        assertTrue(desktop.any { it.declarations == "--fd-sidebar-width:268px" })
        assertTrue(desktop.any { it.declarations == "--fd-toc-width:268px" })
    }

    @Test fun tailwindRemBreakpointsAndNegatedMediaTypes() {
        assertFalse(cssMediaMatches("(min-width:48rem)", false, 390f))
        assertTrue(cssMediaMatches("(min-width:48rem)", false, 768f))
        assertTrue(cssMediaMatches("not all and (min-width:48rem)", false, 390f))
        assertFalse(cssMediaMatches("not all and (min-width:48rem)", false, 768f))
        assertTrue(cssMediaMatches("not all and (min-width:80rem)", false, 1024f))
        assertFalse(cssMediaMatches("not all and (min-width:80rem)", false, 1280f))
        assertTrue(cssMediaMatches("screen and (min-width:48em)", false, 768f))
        assertFalse(cssMediaMatches("print and (min-width:1px)", false, 768f))
    }

    @Test fun widthRangesRespectInclusiveAndExclusiveEdges() {
        assertTrue(cssMediaMatches("(width >= 48rem)", false, 768f))
        assertFalse(cssMediaMatches("(width > 48rem)", false, 768f))
        assertTrue(cssMediaMatches("(48rem <= width < 80rem)", false, 768f))
        assertFalse(cssMediaMatches("(48rem <= width < 80rem)", false, 1280f))
        assertTrue(cssMediaMatches("(80rem > width >= 48rem)", false, 768f))
        assertTrue(cssMediaMatches("(768px = width)", false, 768f))
    }

    @Test fun logicalMediaConditionsKeepUnknownFeaturesConservative() {
        assertTrue(cssMediaMatches("((width < 48rem) or (width >= 80rem)) and (prefers-color-scheme:dark)", true, 390f))
        assertFalse(cssMediaMatches("((width < 48rem) or (width >= 80rem)) and (prefers-color-scheme:dark)", false, 390f))
        assertTrue(cssMediaMatches("print, screen and (max-width:48rem)", false, 390f))
        assertFalse(cssMediaMatches("not (unsupported-feature:1)", false, 390f))
        assertFalse(cssMediaMatches("not all and (min-width:48rem)", false, null))
        assertFalse(cssMediaMatches("(min-width:calc(1px + 1rem))", false, 390f))
        assertFalse(cssMediaMatches("(width >= 48rem) trailing", false, 900f))
    }

    @Test fun groupingRulesIncludeOnlySupportedNativeDeclarations() {
        val rules = readCssStylesheets(listOf("""
            @supports (display:grid) { .grid {display:grid} }
            @supports not (display:subgrid) { .fallback {display:block} }
            @supports (display:grid) and (color:#123456) { .both {color:#123456} }
            @supports selector(:has(.example)) { .selector {display:none} }
            @supports (animation-timeline:scroll()) { .scroll {display:none} }
            @media not all and (min-width:48rem) { .mobile {display:flex} }
            @media (min-width:48rem) { .desktop {display:flex} }
        """.trimIndent()), false, 390f)
        assertEquals(listOf(".grid", ".fallback", ".both", ".mobile"), rules.map { it.selector })
    }

    @Test fun cssEscapesPreserveTailwindPunctuationAndUnicodeIdentifiers() {
        val raw = ".md\\:hidden .\\[grid-area\\:main\\] .w-1\\/4 .\\31 23 #\\1f600 "
        val escaped = requireNotNull(maskCssSelectorEscapes(raw))
        assertFalse(escaped.text.contains('\\'))
        assertFalse(escaped.text.contains(':'))
        assertEquals(".md:hidden .[grid-area:main] .w-1/4 .123 #😀", escaped.restore(escaped.text))
        assertEquals("� � �", requireNotNull(maskCssSelectorEscapes("\\0  \\d800  \\110000")).let { it.restore(it.text) })
        assertNull(maskCssSelectorEscapes(".bad\\"))
        assertNull(maskCssSelectorEscapes(".bad\\\nname"))
    }

    @Test fun compactConditionalGroupsDoNotRequireWhitespaceAfterTheAtKeyword() {
        val rules = readCssStylesheets(listOf("@media(min-width:48rem){.wide{display:flex}}@supports(display:grid){.grid{display:grid}}"), false, 900f)
        assertEquals(listOf(".wide", ".grid"), rules.map { it.selector })
    }
}
