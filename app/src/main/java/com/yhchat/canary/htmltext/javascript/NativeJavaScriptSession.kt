package com.yhchat.canary.htmltext.javascript

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import com.yhchat.canary.ui.components.htmltext.HtmlParseLimits
import com.yhchat.canary.ui.components.htmltext.parseNativeHtmlDocument
import com.yhchat.canary.ui.components.htmltext.resolveHtmlHttpUrl
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Node
import org.mozilla.javascript.BaseFunction
import org.mozilla.javascript.Context
import org.mozilla.javascript.ContextFactory
import org.mozilla.javascript.Function
import org.mozilla.javascript.RhinoException
import org.mozilla.javascript.Scriptable
import org.mozilla.javascript.ScriptableObject
import org.mozilla.javascript.Undefined
import org.mozilla.javascript.TopLevel
import org.mozilla.javascript.VarScope
import org.mozilla.javascript.lc.type.TypeInfo
import org.mozilla.javascript.WrapFactory
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicBoolean

/** A snapshot for the native renderer; diagnostics never include script bodies or remote error bodies. */
data class JavaScriptRenderResult(
    val html: String,
    val diagnostics: List<String>,
    val navigationUrl: String? = null
)

/**
 * Small classic-script runtime for native HTML rendering, not a browser or a JIT.
 *
 * Rhino runs in interpreted mode (-1), with no Java/Android objects, modules, network APIs,
 * timers or persistent storage exposed to scripts. Execution is serialized and cancellable.
 * Instruction/deadline checks stop interpreted loops; this in-process runtime does not offer
 * an OS-enforced heap limit or preempt arbitrary native built-in operations.
 */
class NativeJavaScriptSession(html: String, private val baseUrl: String? = null) : AutoCloseable {
    private val source = html.take(MAX_HTML_CHARS)
    private val sourceTruncated = html.length > MAX_HTML_CHARS
    private val mutex = Mutex()
    private val closed = AtomicBoolean(false)
    private val messages = mutableListOf<String>()
    private var initialized = false
    private var scope: TopLevel? = null
    // Re-enter the same context under mutex: Promise reactions retain their originating context.
    // Never leave it associated with a coroutine thread across suspension.
    private var sessionContext: Context? = null
    private var runtime: Scriptable? = null
    private var bridge: NativeDomBridge? = null
    private var lastHtml = ""
    private var budget: ExecutionBudget? = null
    private val connections = java.util.concurrent.ConcurrentHashMap.newKeySet<HttpURLConnection>()

    private val factory = object : ContextFactory() {
        override fun makeContext(): Context = super.makeContext().apply {
            setInterpretedMode(true)
            setTrackUnhandledPromiseRejections(true)
            languageVersion = Context.VERSION_ES6
            instructionObserverThreshold = 1_000
            maximumInterpreterStackDepth = 128
            setClassShutter { false }
            // Android has no JavaBeans introspector. Never select Rhino's optional
            // JavaToJSONConverters.BEAN (or initialize its converter class here).
            // This hook only handles Java host objects; plain JS JSON is unaffected.
            setJavaToJSONConverter { throw SecurityException("Java JSON conversion is disabled") }
            wrapFactory = object : WrapFactory() {
                override fun wrapAsJavaObject(
                    cx: Context, scope: VarScope, javaObject: Any, staticType: TypeInfo
                ): Scriptable = throw SecurityException("Java access is disabled")
            }
        }

        override fun observeInstructionCount(cx: Context, instructionCount: Int) {
            budget?.check(instructionCount)
        }
    }

    suspend fun initialize(): JavaScriptRenderResult = withContext(Dispatchers.IO) {
        mutex.withLock {
            currentCoroutineContext().ensureActive()
            if (closed.get()) return@withLock result("JavaScript 会话已关闭")
            if (initialized) return@withLock result()
            initialized = true
            if (sourceTruncated) {
                note("HTML 超过 1 MiB，保留截断静态内容并停止脚本")
                val fallback = Jsoup.parse(source, safeHttpUrl(baseUrl, null).orEmpty())
                pruneStaticDocument(fallback)
                lastHtml = fallback.outerHtml().take(HtmlParseLimits.TestPage.maxInputLength)
                updateSnapshot(NativeDomBridge(fallback, {}, ::note))
                return@withLock result()
            }
            val parsed = try {
                parseNativeHtmlDocument(source, HtmlParseLimits.TestPage, baseUrl)
            } catch (_: IllegalArgumentException) {
                note("HTML 超过节点或深度限额，保留受限静态内容并停止脚本")
                val fallback = Jsoup.parse(source, safeHttpUrl(baseUrl, null).orEmpty())
                pruneStaticDocument(fallback)
                lastHtml = fallback.outerHtml().take(HtmlParseLimits.TestPage.maxInputLength)
                updateSnapshot(NativeDomBridge(fallback, {}, ::note))
                return@withLock result()
            }
            val document = parsed.document
            document.outputSettings().prettyPrint(false)
            val dom = NativeDomBridge(document, ::checkBudget, ::note)
            bridge = dom
            lastHtml = source
            updateSnapshot(dom)
            val scripts = parsed.activeElements.filter { element ->
                element.normalName() == "script" &&
                    element.attr("type").trim().lowercase() in CLASSIC_SCRIPT_TYPES
            }
            if (parsed.activeElements.any { it.normalName() == "script" && it.attr("type") == "module" }) {
                note("当前仅支持 classic scripts，module 脚本已跳过")
            }
            val staticHtml = lastHtml
            var runtimeReady = false
            val job = currentCoroutineContext()[Job]
            fun resetExecutionBudget() {
                budget = ExecutionBudget(job, closed, System.nanoTime() + SCRIPT_TIMEOUT_NS)
            }
            resetExecutionBudget()
            try {
                inContext { cx ->
                    val global = cx.initSafeStandardObjects()
                    // Safe standard objects omit LiveConnect; block familiar aliases as defense in depth.
                    for (name in JAVA_GLOBALS) {
                        global.defineProperty(name, Undefined.instance,
                            ScriptableObject.READONLY or ScriptableObject.PERMANENT)
                    }
                    val native = object : BaseFunction(global) {
                        override fun call(
                            cx: Context, scope: VarScope, thisObj: Any?, args: Array<out Any>
                        ): Any {
                            checkBudget()
                            val operation = args.getOrNull(0) as? String
                                ?: throw IllegalArgumentException("Invalid DOM operation")
                            val payload = args.getOrNull(1) as? CharSequence
                                ?: throw IllegalArgumentException("Invalid DOM arguments")
                            return dom.command(operation, payload.toString())
                        }
                    }.apply {
                        parentScope = global
                        prototype = ScriptableObject.getFunctionPrototype(global)
                    }
                    global.defineProperty("__nativeDom", native, ScriptableObject.DONTENUM)
                    scope = global
                    runtime = cx.evaluateString(global, NATIVE_DOM_BOOTSTRAP, "native-dom", 1, null) as Scriptable
                    global.delete("__nativeDom")
                    runtimeReady = true
                }
                // Fetch every external classic script concurrently. Only this coroutine
                // enters Rhino: a Context must never remain entered across suspension.
                coroutineScope {
                    val readyAsync = Channel<Int>(Channel.UNLIMITED)
                    val downloads = scripts.mapIndexed { index, element ->
                        if (!element.hasAttr("src")) null else async(Dispatchers.IO) {
                            val url = safeHttpUrl(element.attr("src"), document.baseUri())
                            val text = if (url == null) {
                                note("外部脚本地址无效或不是 HTTP(S)，已跳过")
                                null
                            } else fetchScript(url, currentCoroutineContext()[Job])
                            if (element.hasAttr("async")) readyAsync.send(index)
                            text
                        }
                    }
                    val pendingAsync = scripts.indices.filterTo(mutableSetOf()) {
                        downloads[it] != null && scripts[it].hasAttr("async")
                    }
                    fun execute(index: Int, text: String?) {
                        if (text == null) return
                        job?.ensureActive()
                        if (closed.get()) throw ExecutionLimit()
                        resetExecutionBudget()
                        dom.currentScript = scripts[index]
                        try {
                            inContext { cx -> executeSafely("脚本 ${index + 1}") {
                                cx.evaluateString(scope, text, "script-${index + 1}", 1, null)
                            } }
                        } finally {
                            dom.currentScript = null
                            budget = null
                        }
                    }
                    var parserIndex = -1
                    val readyAhead = mutableListOf<Int>()
                    suspend fun executeAsync(index: Int) {
                        if (index > parserIndex) {
                            readyAhead.add(index)
                        } else if (pendingAsync.remove(index)) execute(index, downloads[index]?.await())
                    }
                    suspend fun drainAsync() {
                        val eligible = readyAhead.filter { it <= parserIndex }
                        readyAhead.removeAll(eligible.toSet())
                        for (index in eligible) executeAsync(index)
                        while (true) {
                            val index = readyAsync.tryReceive().getOrNull() ?: break
                            executeAsync(index)
                        }
                    }
                    suspend fun awaitScript(index: Int): String? {
                        val download = downloads[index] ?: return scripts[index].data()
                        // A slow blocking/defer download must not hold up a ready async script.
                        while (!download.isCompleted) {
                            select<Unit> {
                                readyAsync.onReceive { executeAsync(it) }
                                download.onAwait { }
                            }
                        }
                        drainAsync()
                        return download.await()
                    }
                    for (index in scripts.indices) {
                        parserIndex = index
                        val element = scripts[index]
                        drainAsync()
                        if (element.hasAttr("src") && (element.hasAttr("async") || element.hasAttr("defer"))) continue
                        execute(index, awaitScript(index))
                    }
                    dom.readyState = "interactive"
                    for (index in scripts.indices) {
                        val element = scripts[index]
                        if (element.hasAttr("src") && element.hasAttr("defer") && !element.hasAttr("async")) {
                            execute(index, awaitScript(index))
                        }
                    }
                    resetExecutionBudget()
                    inContext { cx -> executeSafely("DOMContentLoaded") { invokeRuntime(cx, "ready", "DOMContentLoaded") } }
                    budget = null
                    while (pendingAsync.isNotEmpty()) executeAsync(readyAsync.receive())
                    dom.readyState = "complete"
                    resetExecutionBudget()
                    inContext { cx -> executeSafely("load") { invokeRuntime(cx, "ready", "load") } }
                    readyAsync.close()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: ExecutionLimit) {
                scope = null
                runtime = null
                sessionContext = null
                note("JavaScript 已达到时间、指令或操作限额，后续脚本已停止")
            } catch (failure: LinkageError) {
                noteFailure("JavaScript 运行时加载失败，显示静态 HTML", failure, first = true)
                runtimeReady = false
            } catch (failure: Exception) {
                noteFailure("JavaScript 初始化失败，显示已生成的 HTML", failure, first = true)
            } finally {
                budget = null
                connections.forEach { it.disconnect() }
                connections.clear()
            }
            currentCoroutineContext().ensureActive()
            if (!runtimeReady) {
                lastHtml = staticHtml
                scope = null
                runtime = null
                sessionContext = null
                bridge = null
            } else if (!closed.get()) updateSnapshot(dom)
            result()
        }
    }

    suspend fun dispatch(eventId: String): JavaScriptRenderResult = withContext(Dispatchers.Default) {
        mutex.withLock {
            currentCoroutineContext().ensureActive()
            if (closed.get()) return@withLock result("JavaScript 会话已关闭")
            val dom = bridge ?: return@withLock result("请先初始化 JavaScript 会话")
            val nodeId = dom.eventNodeId(eventId)
                ?: return@withLock result("该点击事件已失效")
            budget = ExecutionBudget(currentCoroutineContext()[Job], closed,
                System.nanoTime() + EVENT_TIMEOUT_NS)
            var navigationUrl: String? = null
            try {
                inContext { cx -> executeSafely("click") {
                    val prevented = invokeRuntime(cx, "click", nodeId) == true
                    if (!prevented) navigationUrl = dom.defaultNavigation(nodeId)
                } }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: ExecutionLimit) {
                scope = null
                runtime = null
                sessionContext = null
                note("点击脚本达到执行限额，已停止")
            } catch (failure: LinkageError) {
                noteFailure("点击脚本运行时加载失败", failure, first = true)
            } catch (failure: Exception) {
                noteFailure("点击脚本执行失败", failure)
            } finally {
                budget = null
            }
            currentCoroutineContext().ensureActive()
            if (!closed.get()) updateSnapshot(dom)
            result().copy(navigationUrl = navigationUrl)
        }
    }

    /** May be called from any thread; the next interpreter/DOM check aborts running code. */
    override fun close() {
        closed.set(true)
        connections.forEach { it.disconnect() }
    }

    private fun invokeRuntime(cx: Context, name: String, argument: String): Any? {
        val objectScope = runtime ?: return null
        val function = ScriptableObject.getProperty(objectScope, name) as? Function ?: return null
        return function.call(cx, scope, objectScope, arrayOf(argument))
    }

    private fun updateSnapshot(dom: NativeDomBridge) {
        try { lastHtml = dom.snapshot() }
        catch (_: Exception) { note("DOM 快照超过限额或生成失败，保留上次可渲染内容") }
    }

    private fun pruneStaticDocument(document: Document) {
        data class Pending(val node: Node, val depth: Int)
        val stack = java.util.ArrayDeque<Pending>()
        stack.add(Pending(document, 0))
        var count = 0
        while (stack.isNotEmpty()) {
            val (node, depth) = stack.removeLast()
            if (++count > HtmlParseLimits.TestPage.maxNodeCount || depth > HtmlParseLimits.TestPage.maxNestingDepth) {
                node.remove()
            } else {
                for (index in node.childNodeSize() - 1 downTo 0) {
                    stack.add(Pending(node.childNode(index), depth + 1))
                }
            }
        }
    }

    private inline fun inContext(block: (Context) -> Unit) {
        val cx = factory.enterContext(sessionContext)
        sessionContext = cx
        try {
            block(cx)
            // Direct Function.call (click/load) does not perform Rhino's script checkpoint.
            // Drain observers and async continuations before taking the DOM snapshot.
            executeSafely("异步任务") { cx.processMicrotasks() }
        } finally {
            try {
                // Do not stringify script-supplied rejection objects: that could execute code
                // after a budget failure or expose remote error bodies in diagnostics.
                cx.unhandledPromiseTracker.process { note("JavaScript Promise 未处理的拒绝") }
            } finally {
                Context.exit()
            }
        }
    }

    private inline fun executeSafely(label: String, block: () -> Any?) {
        try { block() }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (limit: ExecutionLimit) { throw limit }
        catch (failure: Exception) { noteFailure("$label 执行失败", failure) }
    }

    private fun checkBudget() { budget?.check(0) }

    private fun fetchScript(initialUrl: String, job: Job?): String? {
        fun checkDownload() {
            job?.ensureActive()
            if (closed.get()) throw CancellationException("JavaScript session closed")
        }
        var address = initialUrl
        repeat(5) {
            checkDownload()
            val http = URL(address).openConnection() as HttpURLConnection
            connections.add(http)
            try {
                checkDownload()
                http.instanceFollowRedirects = false
                http.connectTimeout = 10_000
                http.readTimeout = 10_000
                http.setRequestProperty("Accept", "text/javascript,application/javascript;q=0.9,*/*;q=0.1")
                http.setRequestProperty("User-Agent", "Yhchat-NativeHTML/1.0")
                val status = http.responseCode
                checkDownload()
                if (status in setOf(301, 302, 303, 307, 308)) {
                    address = safeHttpUrl(http.getHeaderField("Location"), address) ?: return null
                } else if (status in 200..299) {
                    if (http.contentLengthLong > MAX_SCRIPT_BYTES) {
                        note("单个外部脚本超过 8 MiB，已跳过")
                        return null
                    }
                    val bytes = ByteArrayOutputStream()
                    http.inputStream.use { input ->
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            checkDownload()
                            val count = input.read(buffer)
                            if (count < 0) break
                            if (bytes.size() + count > MAX_SCRIPT_BYTES) {
                                note("单个外部脚本超过 8 MiB，已跳过")
                                return null
                            }
                            bytes.write(buffer, 0, count)
                        }
                    }
                    checkDownload()
                    return bytes.toByteArray().toString(Charsets.UTF_8)
                } else {
                    note("外部脚本加载失败（HTTP $status）")
                    return null
                }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) {
                checkDownload()
                note("外部脚本加载失败或超时")
                return null
            } finally {
                http.disconnect()
                connections.remove(http)
            }
        }
        note("外部脚本重定向次数超过限额")
        return null
    }

    @Synchronized
    private fun noteFailure(label: String, failure: Throwable, first: Boolean = false) {
        val text = describeJavaScriptFailure(label, failure)
        if (text in messages) return
        if (first) {
            messages.add(0, text)
            if (messages.size > 24) messages.removeAt(messages.lastIndex)
        } else if (messages.size < 24) messages.add(text)
    }

    @Synchronized
    private fun note(text: String) { if (messages.size < 24 && text !in messages) messages += text.take(200) }
    @Synchronized
    private fun result(extra: String? = null): JavaScriptRenderResult {
        if (extra != null) note(extra)
        return JavaScriptRenderResult(lastHtml, messages.toList())
    }

    private class ExecutionBudget(
        private val job: Job?, private val closed: AtomicBoolean, private val deadline: Long
    ) {
        private var instructions = 0L
        private var operations = 0
        fun check(count: Int) {
            // Throw an uncatchable stop signal inside Rhino; the suspend caller rechecks its
            // coroutine immediately afterwards and receives the original cancellation.
            if (job?.isActive == false || closed.get()) throw ExecutionLimit()
            instructions += count
            if (count == 0) operations++
            if (instructions > 1_000_000 || operations > 20_000 || System.nanoTime() > deadline) {
                throw ExecutionLimit()
            }
        }
    }

    // An Error deliberately bypasses JavaScript try/catch; scripts cannot swallow the stop signal.
    private class ExecutionLimit : Error()

    private companion object {
        const val MAX_HTML_CHARS = 1024 * 1024
        const val MAX_SCRIPT_BYTES = 8 * 1024 * 1024
        const val SCRIPT_TIMEOUT_NS = 8_000_000_000L
        const val EVENT_TIMEOUT_NS = 1_500_000_000L
        val CLASSIC_SCRIPT_TYPES = setOf("", "text/javascript", "application/javascript", "text/ecmascript", "application/ecmascript")
        val JAVA_GLOBALS = listOf("Packages", "java", "javax", "org", "com", "edu", "net", "JavaAdapter", "JavaImporter", "getClass", "importClass", "importPackage")
    }
}

/** Preserve the exception and its cause chain for the on-screen error log. */
internal fun describeJavaScriptFailure(label: String, failure: Throwable): String = buildString {
    appendLine(label)
    append(failure.stackTraceToString())
    if (failure is RhinoException) {
        val scriptStack = failure.scriptStackTrace
        if (!scriptStack.isNullOrBlank()) {
            appendLine("JavaScript stack:")
            append(scriptStack)
        }
    }
}.trimEnd()

internal fun safeHttpUrl(reference: String?, base: String?): String? {
    if (reference.isNullOrBlank()) return null
    return resolveHtmlHttpUrl(reference, base)
}
