package com.yhchat.canary.ui.components

import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class MtsxResolutionTest {
    private fun syntax(name: String, suffix: String, enabled: Boolean = true): MtsxEntry {
        val source = """{name: ["$name", "$suffix"], contains: [{match: /if/, 0: "keyword"}]}"""
        return MtsxEntry(name, source, enabled, MtsxEngine(source))
    }

    @Test fun matchesNamesAndExtensionsIgnoringCase() {
        val demo = syntax("Example", ".demo")
        val entries = listOf(demo)
        for (label in listOf("example", " EXAMPLE ", ".demo", "DEMO")) {
            assertSame(demo.engine, entries.resolveSyntax(label))
        }
        assertNull(entries.resolveSyntax(""))
        assertNull(entries.resolveSyntax("missing"))
    }

    @Test fun disabledEntriesAreSkippedAndExactNamesWinOverSuffixes() {
        val first = syntax("One", ".demo", enabled = false)
        val second = syntax("Two", ".demo")
        val named = syntax("Demo", ".other")
        val entries = listOf(first, second, named)
        assertSame(named.engine, entries.resolveSyntax("demo"))
        assertSame(second.engine, entries.resolveSyntax(".demo"))
        assertNull(entries.resolveSyntax("One"))
    }
}
