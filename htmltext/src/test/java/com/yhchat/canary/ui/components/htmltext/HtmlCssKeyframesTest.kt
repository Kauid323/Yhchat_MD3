package com.yhchat.canary.ui.components.htmltext

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HtmlCssKeyframesTest {
    @Test fun percentagesListsAndDuplicateOffsetsCascade() {
        val frames = readHtmlCssKeyframes(listOf("""
            @keyframes enter {
                to { opacity: 1; }
                from, 50% { opacity: 0; transform: translateY(10px); }
                0% { opacity: .2; }
                5e1% { transform: none; }
            }
        """))["enter"]!!
        assertEquals(listOf(0f, .5f, 1f), frames.map { it.offset })
        assertEquals(mapOf("opacity" to ".2", "transform" to "translateY(10px)"), frames[0].declarations)
        assertEquals(mapOf("opacity" to "0", "transform" to "none"), frames[1].declarations)
        assertEquals(mapOf("opacity" to "1"), frames[2].declarations)
    }

    @Test fun laterSameNameReplacesWholeRuleAcrossSheetsAndLayers() {
        val frames = readHtmlCssKeyframes(listOf(
            "@keyframes fade { from { opacity: 0; } to { opacity: 1; } }",
            "@layer effects { @keyframes fade { 50% { opacity: .4; } } }"
        ))["fade"]!!
        assertEquals(listOf(HtmlCssKeyframe(.5f, mapOf("opacity" to ".4"))), frames)
    }

    @Test fun nestedMediaConditionsUseViewportAndColorScheme() {
        val css = """
            @keyframes fade { from { opacity: 0; } }
            @media(min-width: 48rem) {
                @layer theme { @media (prefers-color-scheme: dark) {
                    @keyframes fade { to { opacity: .8; } }
                } }
            }
            @media print { @keyframes printOnly { to { opacity: 1; } } }
            @media (unknown-feature: value) { @keyframes unknown { to { opacity: 1; } } }
        """
        val mobile = readHtmlCssKeyframes(listOf(css), darkTheme = true, viewportWidthDp = 400f)
        val desktop = readHtmlCssKeyframes(listOf(css), darkTheme = true, viewportWidthDp = 900f)
        assertEquals(0f, mobile["fade"]!!.single().offset)
        assertEquals(HtmlCssKeyframe(1f, mapOf("opacity" to ".8")), desktop["fade"]!!.single())
        assertEquals(setOf("fade"), desktop.keys)
    }

    @Test fun unsupportedGroupsAndStyleRulesDoNotLeakKeyframes() {
        val css = """
            .box { @keyframes nested { to { opacity: 1; } } }
            @container (width > 0px) { @keyframes container { to { opacity: 1; } } }
            @supports (unsupported-property: yes) { @keyframes unsupported { to { opacity: 1; } } }
            @supports (display: flex) { @keyframes supported { to { opacity: 1; } } }
            @keyframes real { from { opacity: 0; } }
        """
        assertEquals(setOf("supported", "real"), readHtmlCssKeyframes(listOf(css)).keys)
        val rules = readCssStylesheets(listOf(css), false, 400f)
        assertTrue(rules.none { it.selector == "from" || it.selector == "to" })
    }

    @Test fun invalidOffsetsAndImportantDeclarationsAreIgnored() {
        val frames = readHtmlCssKeyframes(listOf("""
            @keyframes fade {
                -1%, 25% { opacity: .1; }
                101% { opacity: .2; }
                50%, invalid { opacity: .3; }
                from { opacity: 0 !important; transform: none; }
                to { opacity: .8; opacity: 1 ! IMPORTANT; }
            }
        """))["fade"]!!
        assertEquals(listOf(0f, 1f), frames.map { it.offset })
        assertEquals(mapOf("transform" to "none"), frames[0].declarations)
        assertEquals(mapOf("opacity" to ".8"), frames[1].declarations)
    }

    @Test fun commentsQuotedBracesAndVariablesRemainIntact() {
        val frames = readHtmlCssKeyframes(listOf("""
            @charset "UTF-8";
            /* @keyframes fake { to { opacity: 0; } } */
            @keyframes enter {
                from { --label: "};{!important"; transform: translateY(var(--distance, 12px)); }
                to { opacity: var(--final-opacity, 1); }
            }
        """))["enter"]!!
        assertEquals("\"};{!important\"", frames[0].declarations["--label"])
        assertEquals("translateY(var(--distance, 12px))", frames[0].declarations["transform"])
        assertEquals("var(--final-opacity, 1)", frames[1].declarations["opacity"])
    }

    @Test fun keyframeNamesAreCaseSensitiveAndEscapesDecode() {
        val definitions = readHtmlCssKeyframes(listOf("""
            @keyframes Fade { to { opacity: 1; } }
            @keyframes fade { to { opacity: .5; } }
            @-webkit-keyframes \73 pin { to { transform: rotate(360deg); } }
            @keyframes "with space" { to { opacity: 1; } }
            @keyframes none { to { opacity: 1; } }
            @keyframes 123 { to { opacity: 1; } }
        """))
        assertEquals(setOf("Fade", "fade", "spin", "with space"), definitions.keys)
        assertFalse(definitions.containsKey("none"))
    }

    @Test fun incompleteGroupsStayIsolatedAndEmptyReplacementIsPreserved() {
        assertEquals(emptyList<HtmlCssKeyframe>(), readHtmlCssKeyframes(listOf(
            "@keyframes fade { to { opacity: 1; } } @keyframes fade {}"
        ))["fade"])
        assertEquals(setOf("first"), readHtmlCssKeyframes(listOf(
            "@keyframes first { from { opacity: 0; } } @media screen { @keyframes incomplete { to { opacity: 1; }"
        )).keys)
    }
}
