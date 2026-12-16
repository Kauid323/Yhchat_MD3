package com.yhchat.canary.htmltext.javascript

import com.google.gson.Gson
import com.google.gson.JsonParser
import kotlinx.coroutines.runBlocking
import org.jsoup.Jsoup
import org.junit.Assert.assertEquals
import org.junit.Test

class BrowserPageSizeTest {
    @Test fun largeDomWritesReadsAndSnapshotsPreserveTheTail() {
        val document = Jsoup.parse("<html><body><p id='content'></p></body></html>")
        val dom = NativeDomBridge(document, {}, {})
        val id = JsonParser.parseString(dom.command("byId", "[\"content\"]")).asString
        val text = "<&页>".repeat(600_000) + "完整结尾"
        val gson = Gson()
        repeat(2) { // Also exceed the former cumulative write budget.
            dom.command("set", gson.toJson(listOf(id, "textContent", text)))
        }
        assertEquals(text, JsonParser.parseString(dom.command("get", gson.toJson(listOf(id, "textContent")))).asString)
        val snapshot = Jsoup.parse(dom.snapshot())
        assertEquals(text, snapshot.getElementById("content")!!.wholeText())
    }

    @Test fun scriptsAfterLargeHtmlInputStillExecute() = runBlocking {
        val html = "<html><body><p id='result'>before</p><!--" + "x".repeat(2 * 1024 * 1024) +
            "--><script>document.getElementById('result').textContent='after';</script></body></html>"
        NativeJavaScriptSession(html).use { session ->
            val result = session.initialize()
            assertEquals("after", Jsoup.parse(result.html).getElementById("result")!!.text())
        }
    }
}
