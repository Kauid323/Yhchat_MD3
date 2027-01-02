package com.yhchat.canary.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MtsxEngineTest {
    private fun engine(body: String) = MtsxEngine("""{name: ["Demo", ".xx"] $body}""")

    @Test fun metadataKeywordsCapturesAndThemes() {
        val language = engine("""
            ignoreCase: true
            styles: ["verb", #123, #abc, @BI "copy" > "verb", @B]
            defines: ["word": keywordsToRegex("go go-to" "jump")]
            contains: [
                {match: /(/ + include("word") + /)(\d*)/, 1: "copy"}
                {match: /\w+/, 0: "error"}
            ]
        """)
        assertEquals("Demo", language.name)
        assertEquals(listOf(".xx"), language.extensions)
        val day = language.highlight("GO-to jump", false)
        assertEquals(listOf(5, 10), day.spanStyles.map { it.end })
        assertEquals(Color(0xff112233), day.spanStyles.first().item.color)
        assertEquals(FontWeight.Bold, day.spanStyles.first().item.fontWeight)
        assertEquals(Color(0xffaabbcc), language.highlight("Go", true).spanStyles.single().item.color)
    }

    @Test fun adjacentColorsAreBackgroundsNotNightColors() {
        val language = engine("""
            styles:["pair", #123#456, #789#abc]
            contains:[{match:/x/, 0:"pair"}]
        """)
        val day = language.highlight("x", false).spanStyles.single().item
        val night = language.highlight("x", true).spanStyles.single().item
        assertEquals(Color(0xff112233), day.color)
        assertEquals(Color(0xff445566), day.background)
        assertEquals(Color(0xff778899), night.color)
        assertEquals(Color(0xffaabbcc), night.background)
    }

    @Test fun commentsNumbersStringsAndEscapesCompete() {
        val language = engine("""
            comment: {startsWith:"//"}
            contains: [
                {builtin: #DOUBLE_QUOTED_STRING#}
                {number:"10|16|_", iSuffixes:"lu|l"}
            ]
        """)
        val code = "\"a\\\"//9\" 0xFFlu 1_2 // 3"
        val result = language.highlight(code, false)
        assertEquals(code, result.text)
        assertEquals(listOf("\"a\\\"//9\"", "\\\"", "0xFFlu", "1_2", "// 3"),
            result.spanStyles.map { code.substring(it.start, it.end) })
    }

    @Test fun nestedDefinitionsAndIsolatedCaptures() {
        val language = engine("""
            defines: ["nest": {
                start:{match:/</} end:{match:/>/} style:"string"
                contains:[{include:"nest"} {match:/(\d+)/, 1:{match:/^\d+$/, 0:"number"}}]
            }]
            contains:[{include:"nest"}]
        """)
        val result = language.highlight("<<42>>", false)
        assertEquals(listOf(0, 1, 2), result.spanStyles.map { it.start })
        assertEquals(listOf(6, 5, 4), result.spanStyles.map { it.end })
    }

    @Test fun failuresRollBackAndLinkAllRequiresAdjacency() {
        val language = engine("""
            contains: [
                {start:{match:/a/} end:{match:/z/} style:"string" mustMatchEnd:true
                 contains:[{match:/b/} => FAIL]}
                {group:linkAll style:"keyword" contains:[{match:/a/} {match:/b/}]}
            ]
        """)
        assertEquals(2, language.highlight("abz a b", false).spanStyles.single().end)
    }

    @Test fun embeddedSyntaxUsesSnapshotWithMissingFallback() {
        val inner = engine("""contains:[{match:/^x$/,0:"type"}]""")
        val outer = engine("""
            contains:[{start:{match:/<(\w+)>/} end:{match:/!/}
                childrenSyntax:{capture:1 ignoreCase:true "abc" => ".xx"}
                missingStyle:"error"}]
        """)
        val result = outer.highlight("<ABC>x!<other>y!", false) { if (it == ".xx") inner else null }
        assertEquals(listOf(Color(0xff808000), Color(0xfff50000)), result.spanStyles.map { it.item.color })
    }

    @Test fun dynamicHexColorsAndFallback() {
        val language = engine("""contains:[{match:/#(\w+)/, 0:"parseColor(1,_,HEX,error)"}]""")
        val rendered = language.highlight("#00f #xyz", false)
        assertEquals(listOf(Color.Blue, Color(0xfff50000)), rendered.spanStyles.map { it.item.color })
    }

    @Test fun invalidRulesFailBeforeRendering() {
        for (body in listOf(
            """contains:[{match:/(/}]""",
            """contains:[{match:/x/, 1:"keyword"}]""",
            """contains:[{match:/x/, 0:"missing"}]""",
            """contains:[{include:"missing"}]""",
            """defines:["a":{include:"a"}] contains:[{include:"a"}]""",
            """contains:[{builtin:#UNKNOWN#}]""",
            """contains:[{match:/x/, recordAllGroups:true}]"""
        )) assertTrue(body, runCatching { engine(body) }.exceptionOrNull() is IllegalArgumentException)
    }

    @Test fun zeroWidthAndOversizedInputAreSafe() {
        val language = engine("""contains:[{match:/^/,0:"meta"} {match:/x/,0:"keyword"}]""")
        assertEquals(1, language.highlight("x", false).spanStyles.size)
        val long = "x".repeat(70000)
        val result = language.highlight(long, false)
        assertEquals(long, result.text)
        assertTrue(result.spanStyles.isEmpty())
    }
}
