package com.yhchat.canary.htmltext.javascript

import kotlinx.coroutines.runBlocking
import org.jsoup.Jsoup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress
import java.net.ServerSocket
import kotlin.concurrent.thread

class NativeJavaScriptSessionTest {
    @Test
    fun initializationRunsClassicScriptsAndReadyEvents() = runBlocking {
        val session = NativeJavaScriptSession("""
            <p id="result">before</p>
            <script>
              document.getElementById('result').textContent = 'script';
              document.addEventListener('DOMContentLoaded', function() {
                document.getElementById('result').textContent += '-dom';
              });
              window.addEventListener('load', function() {
                document.getElementById('result').textContent += '-load';
              });
            </script>
            <script type="application/json">{"not":"JavaScript"}</script>
        """.trimIndent())
        try {
            val result = session.initialize()
            assertEquals(emptyList<String>(), result.diagnostics)
            assertEquals("script-dom-load", Jsoup.parse(result.html).getElementById("result")?.text())
            assertTrue(Jsoup.parse(result.html).select("script").all { it.data().isEmpty() })
        } finally { session.close() }
    }

    @Test
    fun domCreationClassesAndStylesRoundTrip() = runBlocking {
        val session = NativeJavaScriptSession("""
            <div id="container"></div><script>
              var root = document.querySelector('#container');
              var item = document.createElement('p');
              item.textContent = 'created';
              item.classList.add('active');
              item.classList.toggle('ready', true);
              item.style.color = 'red';
              item.style.setProperty('font-size', '20px');
              root.appendChild(item);
            </script>
        """.trimIndent())
        try {
            val result = session.initialize()
            assertEquals(emptyList<String>(), result.diagnostics)
            val item = Jsoup.parse(result.html).selectFirst("#container > p")!!
            assertEquals("created", item.text())
            assertTrue(item.hasClass("active"))
            assertTrue(item.hasClass("ready"))
            assertTrue(item.attr("style").contains("color:red"))
            assertTrue(item.attr("style").contains("font-size:20px"))
        } finally { session.close() }
    }

    @Test
    fun clickDispatchRetainsStateAndBubbles() = runBlocking {
        val session = NativeJavaScriptSession("""
            <div id="parent"><button id="button">click</button></div><p id="result">0</p>
            <script>
              var count = 0;
              document.getElementById('button').onclick = function() {
                count += 1;
                document.getElementById('result').textContent = String(count);
              };
              document.getElementById('parent').addEventListener('click', function() {
                document.getElementById('result').textContent += '-bubble';
              });
            </script>
        """.trimIndent())
        try {
            val first = session.initialize()
            val link = Jsoup.parse(first.html).selectFirst("#button[data-native-event-href]")!!
            val eventId = link.attr("data-native-event-href").removePrefix("native-html-js:")
            val second = session.dispatch(eventId)
            assertEquals("1-bubble", Jsoup.parse(second.html).getElementById("result")?.text())
            val third = session.dispatch(eventId)
            assertEquals("2-bubble", Jsoup.parse(third.html).getElementById("result")?.text())
        } finally { session.close() }
    }

    @Test
    fun inlineClickRunsWithoutExposingHandlerSourceInSnapshot() = runBlocking {
        val session = NativeJavaScriptSession("""
            <button onclick="document.getElementById('result').textContent='clicked'">go</button>
            <p id="result">before</p>
        """.trimIndent())
        try {
            val first = session.initialize()
            val link = Jsoup.parse(first.html).selectFirst("[data-native-event-href]")!!
            assertEquals("button", link.normalName())
            assertFalse(link.hasAttr("onclick"))
            val next = session.dispatch(link.attr("data-native-event-href").removePrefix("native-html-js:"))
            assertEquals("clicked", Jsoup.parse(next.html).getElementById("result")?.text())
        } finally { session.close() }
    }

    @Test(timeout = 10_000)
    fun loopCannotCatchExecutionStopSignal() = runBlocking {
        val session = NativeJavaScriptSession("""
            <p>still renderable</p>
            <script>while (true) { try { for (;;) {} } catch (ignored) {} }</script>
        """.trimIndent())
        try {
            val result = session.initialize()
            assertTrue(result.diagnostics.any { it.contains("限额") })
            assertTrue(result.html.contains("still renderable"))
        } finally { session.close() }
    }

    @Test
    fun javaPackagesAndHostObjectsAreNotAccessible() = runBlocking {
        val session = NativeJavaScriptSession("""
            <p id="result"></p><script>
              document.getElementById('result').textContent = [
                typeof java, typeof Packages, typeof JavaAdapter,
                typeof document.getClass, typeof __nativeDom,
                typeof Function('return this')().java
              ].join(',');
            </script>
        """.trimIndent())
        try {
            val result = session.initialize()
            assertEquals("undefined,undefined,undefined,undefined,undefined,undefined",
                Jsoup.parse(result.html).getElementById("result")?.text())
            assertEquals(emptyList<String>(), result.diagnostics)
        } finally { session.close() }
    }

    @Test
    fun outputAndInputHaveLimits() = runBlocking {
        val oversized = NativeJavaScriptSession("x".repeat(1024 * 1024 + 1))
        try { assertTrue(oversized.initialize().diagnostics.any { it.contains("1 MiB") }) }
        finally { oversized.close() }
        val session = NativeJavaScriptSession("<p id='a'>ok</p><script>document.getElementById('a').textContent='x'.repeat(140000);</script>")
        try {
            val result = session.initialize()
            assertEquals("ok", Jsoup.parse(result.html).getElementById("a")?.text())
            assertTrue(result.diagnostics.isNotEmpty())
        } finally { session.close() }
    }

    @Test
    fun closedSessionDoesNotExecuteAndUnknownEventDoesNotMutate() = runBlocking {
        val session = NativeJavaScriptSession("<p>content</p>")
        val first = session.initialize()
        val invalid = session.dispatch("unknown")
        assertEquals(first.html, invalid.html)
        assertTrue(invalid.diagnostics.any { it.contains("失效") })
        session.close()
        assertTrue(session.dispatch("unknown").diagnostics.any { it.contains("关闭") })
    }

    @Test(timeout = 10_000)
    fun externalClassicScriptUsesResolvedBaseUrl() = runBlocking {
        ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { server ->
            server.soTimeout = 5_000
            val script = "document.getElementById('result').textContent='external';".toByteArray()
            val worker = thread(isDaemon = true, name = "native-js-test-http") {
                server.accept().use { socket ->
                    socket.soTimeout = 3_000
                    val reader = socket.getInputStream().bufferedReader()
                    while (!reader.readLine().isNullOrEmpty()) { /* consume headers */ }
                    val output = socket.getOutputStream()
                    output.write(("HTTP/1.1 200 OK\r\nContent-Type: text/javascript\r\n" +
                        "Content-Length: ${script.size}\r\nConnection: close\r\n\r\n").toByteArray())
                    output.write(script)
                    output.flush()
                }
            }
            val session = NativeJavaScriptSession(
                "<p id='result'>before</p><script src='a.js'></script>",
                "http://127.0.0.1:${server.localPort}/app/"
            )
            try {
                val result = session.initialize()
                assertEquals(emptyList<String>(), result.diagnostics)
                assertEquals("external", Jsoup.parse(result.html).getElementById("result")?.text())
            } finally {
                session.close()
                worker.join(1_000)
            }
        }
    }

    @Test
    fun externalUrlResolverRejectsCredentialsAndNonHttpSchemes() {
        assertEquals("https://example.com/app/a.js", safeHttpUrl("a.js", "https://example.com/app/"))
        assertEquals(null, safeHttpUrl("file:///etc/passwd", null))
        assertEquals(null, safeHttpUrl("https://user:password@example.com/a.js", null))
        assertEquals(null, safeHttpUrl("data:text/javascript,evil()", null))
        assertNotEquals(null, safeHttpUrl("https://example.com/a.js", null))
    }
}
