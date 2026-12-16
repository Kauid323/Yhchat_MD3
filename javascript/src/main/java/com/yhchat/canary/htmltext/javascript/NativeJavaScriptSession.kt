package com.yhchat.canary.htmltext.javascript

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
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

/** A snapshot for the native renderer, with bounded local source and call diagnostics. */
data class JavaScriptRenderResult(
    val html: String,
    val diagnostics: List<String>,
    val navigationUrl: String? = null,
    val revision: Long = 0,
    val scrollRequest: JavaScriptScrollRequest? = null,
    val externalOpenUrl: String? = null
)

/**
 * Small classic-script runtime for native HTML rendering, not a browser or a JIT.
 *
 * Rhino runs in interpreted mode (-1), with no Java/Android objects, modules or persistent
 * storage exposed to scripts. Bounded Fetch/timers and UI-driven animation frames are provided.
 * Execution is serialized and cancellable. Cooperative job/session cancellation stops
 * interpreted loops; this in-process runtime does not offer an OS-enforced heap limit or preempt
 * arbitrary native built-in operations.
 */
class NativeJavaScriptSession(html: String, private val baseUrl: String? = null) : AutoCloseable {
    private val source = html.take(MAX_HTML_CHARS)
    private val sourceTruncated = html.length > MAX_HTML_CHARS
    private val mutex = Mutex()
    private val closed = AtomicBoolean(false)
    private val messages = mutableListOf<String>()
    private val scriptSources = java.util.concurrent.ConcurrentHashMap<String, JavaScriptSource>()
    private var omittedMessages = 0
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
    private val taskScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private sealed interface Task {
        data class Fetch(val event: NativeFetch.Event) : Task
        data class Timer(val id: Int) : Task
    }
    // Eight fetches can each queue headers+body; at most 32 timers can wait for delivery.
    private val tasks = Channel<Task>(64)
    private var fetch: NativeFetch? = null
    private var asyncRuntime: Scriptable? = null
    private val timers = java.util.concurrent.ConcurrentHashMap<Int, Job>()
    private val clockOrigin = System.nanoTime()
    private val mutableUpdates = MutableStateFlow<JavaScriptRenderResult?>(null)
    val updates: StateFlow<JavaScriptRenderResult?> = mutableUpdates.asStateFlow()
    private val mutableLoadingStage = MutableStateFlow("等待脚本初始化")
    val loadingStage: StateFlow<String> = mutableLoadingStage.asStateFlow()
    private fun loading(stage: String) {
        mutableLoadingStage.value = stage
    }
    private val actionQueue = Channel<JavaScriptUiActions>(32)
    val uiActions: Flow<JavaScriptUiActions> = actionQueue.receiveAsFlow()
    private val mutableFrameRequested = MutableStateFlow(false)
    val animationFrameRequested: StateFlow<Boolean> = mutableFrameRequested.asStateFlow()
    private var revision = 0L
    private var lastFrameNanos = Long.MIN_VALUE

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

    suspend fun initialize(viewportWidth: Double = 0.0, viewportHeight: Double = 0.0): JavaScriptRenderResult = withContext(Dispatchers.IO) {
        mutex.withLock {
            currentCoroutineContext().ensureActive()
            if (closed.get()) return@withLock result("JavaScript 会话已关闭")
            if (initialized) return@withLock result()
            val initializationStartedAt = System.nanoTime()
            initialized = true
            loading("正在解析页面脚本")
            if (sourceTruncated) {
                note("HTML 超过 1 MiB，保留截断静态内容并停止脚本")
                val fallback = Jsoup.parse(source, safeHttpUrl(baseUrl, null).orEmpty())
                pruneStaticDocument(fallback)
                lastHtml = fallback.outerHtml().take(HtmlParseLimits.TestPage.maxInputLength)
                updateSnapshot(NativeDomBridge(fallback, {}, ::note))
                loading("已保留静态页面，脚本已停止")
                return@withLock result()
            }
            val parsed = try {
                parseNativeHtmlDocument(source, HtmlParseLimits.TestPage, baseUrl, trackSourcePositions = true)
            } catch (_: IllegalArgumentException) {
                note("HTML 超过节点或深度限额，保留受限静态内容并停止脚本")
                val fallback = Jsoup.parse(source, safeHttpUrl(baseUrl, null).orEmpty())
                pruneStaticDocument(fallback)
                lastHtml = fallback.outerHtml().take(HtmlParseLimits.TestPage.maxInputLength)
                updateSnapshot(NativeDomBridge(fallback, {}, ::note))
                loading("已保留静态页面，脚本已停止")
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
            result()
            var runtimeReady = false
            val job = currentCoroutineContext()[Job]
            fun resetExecutionBudget() {
                budget = ExecutionBudget(job, closed)
            }
            resetExecutionBudget()
            loading("正在初始化 JavaScript 引擎")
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
                            if (operation == "compileHandler") {
                                val arguments = com.google.gson.JsonParser.parseString(payload.toString()).asJsonArray
                                val nodeId = arguments[0].asString
                                val eventName = arguments[1].asString
                                val code = arguments[2].asString
                                val name = "${baseUrl ?: "inline-document"}#node-$nodeId.$eventName"
                                val body = "function(event) {\n$code\n}"
                                scriptSources[name] = JavaScriptSource(name, body)
                                try {
                                    return cx.compileFunction(global, body, name, 1, null)
                                } catch (failure: Exception) {
                                    noteFailure("内联事件编译失败：$name", failure)
                                    throw failure
                                }
                            }
                            try {
                                return dom.command(operation, payload.toString())
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (failure: Exception) {
                                val context = org.mozilla.javascript.EvaluatorException(
                                    "DOM 操作：$operation；传入参数：${payload.take(2048)}")
                                context.initCause(failure)
                                noteFailure("DOM 桥接调用失败", context)
                                throw failure
                            }
                        }
                    }.apply {
                        parentScope = global
                        prototype = ScriptableObject.getFunctionPrototype(global)
                    }
                    global.defineProperty("__nativeDom", native, ScriptableObject.DONTENUM)
                    scope = global
                    scriptSources["native-dom"] = JavaScriptSource("native-dom", NATIVE_DOM_BOOTSTRAP)
                    runtime = cx.evaluateString(global, NATIVE_DOM_BOOTSTRAP, "native-dom", 1, null) as Scriptable
                    global.delete("__nativeDom")
                    installUrlRuntime(cx, global)
                    installAsyncRuntime(cx, global)
                    if (viewportWidth > 0 && viewportHeight > 0) {
                        invokeRuntime(cx, "viewport", viewportWidth, viewportHeight, 0.0, 0.0)
                    }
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
                                note("脚本 ${index + 1} 加载失败：地址无效或不是 HTTP(S)：${element.attr("src")}")
                                null
                            } else fetchScript(url, currentCoroutineContext()[Job])
                            if (element.hasAttr("async")) readyAsync.send(index)
                            text
                        }
                    }
                    val pendingAsync = scripts.indices.filterTo(mutableSetOf()) {
                        downloads[it] != null && scripts[it].hasAttr("async")
                    }
                    fun inlineSource(index: Int): JavaScriptSource {
                        val element = scripts[index]
                        val position = element.childNodes().firstOrNull()?.sourceRange()?.start()
                        val name = "${baseUrl ?: "inline-document"}#inline-script-${index + 1}"
                        return JavaScriptSource(name, element.data(),
                            position?.lineNumber()?.coerceAtLeast(1) ?: 1,
                            position?.columnNumber()?.coerceAtLeast(1) ?: 1)
                    }
                    fun execute(index: Int, script: JavaScriptSource?) {
                        if (script == null) return
                        job?.ensureActive()
                        if (closed.get()) throw ExecutionLimit()
                        resetExecutionBudget()
                        dom.currentScript = scripts[index]
                        scriptSources[script.name] = script
                        loading("正在执行脚本 ${index + 1}/${scripts.size}：${script.name}")
                        val startedAt = System.nanoTime()
                        try {
                            inContext { cx -> executeSafely("脚本 ${index + 1}：${script.name}") {
                                cx.evaluateString(scope, script.text, script.name, script.firstLine, null)
                            } }
                        } finally {
                            dom.currentScript = null
                            budget = null
                        }
                        note("脚本 ${index + 1} 执行耗时 ${(System.nanoTime() - startedAt) / 1_000_000} ms：${script.name}")
                        // Publish completed script work before awaiting the next network response.
                        // The bridge reuses its snapshot if the script did not change rendered DOM.
                        updateSnapshot(dom)
                        result()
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
                    suspend fun awaitScript(index: Int): JavaScriptSource? {
                        val download = downloads[index] ?: return inlineSource(index)
                        // A slow blocking/defer download must not hold up a ready async script.
                        while (!download.isCompleted) {
                            loading("正在下载脚本 ${index + 1}/${scripts.size}：${scripts[index].attr("src")}")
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
                    loading("正在执行 DOMContentLoaded 回调")
                    resetExecutionBudget()
                    inContext { cx -> executeSafely("DOMContentLoaded") { invokeRuntime(cx, "ready", "DOMContentLoaded") } }
                    budget = null
                    updateSnapshot(dom)
                    result()
                    while (pendingAsync.isNotEmpty()) {
                        loading("页面内容已就绪，等待 ${pendingAsync.size} 个异步脚本")
                        executeAsync(readyAsync.receive())
                    }
                    dom.readyState = "complete"
                    loading("正在执行 load 回调")
                    resetExecutionBudget()
                    inContext { cx -> executeSafely("load") { invokeRuntime(cx, "ready", "load") } }
                    readyAsync.close()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: ExecutionLimit) {
                stopRuntime()
                note("JavaScript 已取消或会话关闭，后续脚本未执行")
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
                stopRuntime()
                bridge = null
            } else if (!closed.get()) updateSnapshot(dom)
            note("脚本初始化总耗时 ${(System.nanoTime() - initializationStartedAt) / 1_000_000} ms（含下载）")
            loading("脚本初始化结束")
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
            budget = ExecutionBudget(currentCoroutineContext()[Job], closed)
            var navigationUrl: String? = null
            try {
                inContext { cx -> executeSafely("click") {
                    val prevented = invokeRuntime(cx, "click", nodeId) == true
                    if (!prevented) navigationUrl = dom.defaultNavigation(nodeId)
                } }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: ExecutionLimit) {
                stopRuntime()
                note("点击脚本因会话关闭而停止")
            } catch (failure: LinkageError) {
                noteFailure("点击脚本运行时加载失败", failure, first = true)
            } catch (failure: Exception) {
                noteFailure("点击脚本执行失败", failure)
            } finally {
                budget = null
            }
            currentCoroutineContext().ensureActive()
            if (!closed.get()) updateSnapshot(dom)
            result(navigationUrl = navigationUrl)
        }
    }

    /** Publishes actual native layout before firing viewport/scroll listeners in the same task. */
    suspend fun updateViewport(width: Double, height: Double, scrollX: Double, scrollY: Double,
                               bounds: Map<String, List<Double>>): JavaScriptRenderResult =
        runAsyncTask("viewport") { cx ->
            bridge?.updateLayout(bounds)
            invokeRuntime(cx, "viewport", width, height, scrollX, scrollY)
        }

    /** UI calls this from its frame clock, only after measured layout is available. */
    suspend fun dispatchAnimationFrame(frameTimeNanos: Long): JavaScriptRenderResult =
        runAsyncTask("animation frame") { cx ->
            if (mutableFrameRequested.value && frameTimeNanos > lastFrameNanos) {
                lastFrameNanos = frameTimeNanos
                invokeAsync(cx, "frame", ((frameTimeNanos - clockOrigin).coerceAtLeast(0) / 1_000_000.0))
            }
        }

    private suspend fun runAsyncTask(label: String, action: (Context) -> Unit): JavaScriptRenderResult =
        withContext(Dispatchers.Default) {
            mutex.withLock {
                currentCoroutineContext().ensureActive()
                if (closed.get() || runtime == null) return@withLock result()
                budget = ExecutionBudget(currentCoroutineContext()[Job], closed)
                try {
                    inContext { cx -> executeSafely(label) { action(cx) } }
                } catch (cancelled: CancellationException) { throw cancelled }
                catch (_: ExecutionLimit) {
                    stopRuntime()
                    note("异步脚本因会话关闭而停止")
                } catch (failure: LinkageError) { noteFailure("$label 运行时加载失败", failure) }
                catch (failure: Exception) { noteFailure("$label 执行失败", failure) }
                finally { budget = null }
                currentCoroutineContext().ensureActive()
                if (!closed.get()) bridge?.let(::updateSnapshot)
                result()
            }
        }

    private fun installAsyncRuntime(cx: Context, global: TopLevel) {
        val transport = NativeFetch(baseUrl) { event ->
            if (!closed.get() && tasks.trySend(Task.Fetch(event)).isFailure) {
                // The active-request/timer limits make overflow unreachable unless a future
                // producer violates its quota. Never silently report a fabricated success.
                note("异步事件队列超过限额，停止会话")
                close()
            }
        }
        fetch = transport
        val host = object : BaseFunction(global) {
            override fun call(cx: Context, scope: VarScope, thisObj: Any?, args: Array<out Any>): Any {
                checkBudget()
                return when (args.getOrNull(0) as? String) {
                    "fetch" -> transport.start((args.getOrNull(1) as? CharSequence)?.toString()
                        ?: throw IllegalArgumentException("Invalid fetch arguments"))
                    "now" -> (System.nanoTime() - clockOrigin) / 1_000_000.0
                    "frame" -> { mutableFrameRequested.value = args.getOrNull(1) == true; true }
                    "timer" -> {
                        val id = (args.getOrNull(1) as? Number)?.toInt()
                            ?: throw IllegalArgumentException("Invalid timer id")
                        val wait = (args.getOrNull(2) as? Number)?.toLong()?.coerceIn(4, 60_000) ?: 4L
                        require(timers.size < 32) { "Timer limit exceeded" }
                        timers[id] = taskScope.launch {
                            delay(wait)
                            if (tasks.trySend(Task.Timer(id)).isFailure && !closed.get()) {
                                note("计时器队列超过限额，停止会话")
                                close()
                            }
                        }
                        true
                    }
                    "clearTimer" -> {
                        val id = (args.getOrNull(1) as? Number)?.toInt()
                        if (id != null) timers.remove(id)?.cancel()
                        true
                    }
                    else -> throw IllegalArgumentException("Unknown asynchronous operation")
                }
            }
        }.apply { parentScope = global; prototype = ScriptableObject.getFunctionPrototype(global) }
        global.defineProperty("__nativeFetch", host, ScriptableObject.DONTENUM)
        scriptSources["native-fetch"] = JavaScriptSource("native-fetch", NATIVE_FETCH_BOOTSTRAP)
        try {
            asyncRuntime = cx.evaluateString(global, NATIVE_FETCH_BOOTSTRAP, "native-fetch", 1, null) as Scriptable
        } finally { global.delete("__nativeFetch") }
        taskScope.launch {
            for (task in tasks) {
                runAsyncTask("异步回调") { taskContext ->
                    when (task) {
                        is Task.Fetch -> {
                            if (task.event.terminal) transport.acknowledge(task.event.id)
                            invokeAsync(taskContext, "complete", task.event.json)
                        }
                        is Task.Timer -> {
                            if (timers.remove(task.id) != null) invokeAsync(taskContext, "timer", task.id)
                        }
                    }
                }
            }
        }
    }

    private fun installUrlRuntime(cx: Context, global: TopLevel) {
        val host = object : BaseFunction(global) {
            override fun call(cx: Context, scope: VarScope, thisObj: Any?, args: Array<out Any>): Any {
                checkBudget()
                val encoded = (args.getOrNull(0) as? CharSequence)?.toString()
                    ?: throw IllegalArgumentException("Invalid URL arguments")
                return NativeUrl.command(encoded)
            }
        }.apply { parentScope = global; prototype = ScriptableObject.getFunctionPrototype(global) }
        global.defineProperty("__nativeUrl", host, ScriptableObject.DONTENUM)
        scriptSources["native-url"] = JavaScriptSource("native-url", URL_BOOTSTRAP)
        try {
            cx.evaluateString(global, URL_BOOTSTRAP, "native-url", 1, null)
        } finally { global.delete("__nativeUrl") }
    }

    private fun invokeAsync(cx: Context, name: String, vararg arguments: Any): Any? {
        val target = asyncRuntime ?: return null
        val function = ScriptableObject.getProperty(target, name) as? Function ?: return null
        return function.call(cx, scope, target, arguments)
    }

    private fun stopRuntime() {
        scope = null
        runtime = null
        asyncRuntime = null
        sessionContext = null
        fetch?.close()
        timers.values.forEach { it.cancel() }
        timers.clear()
        mutableFrameRequested.value = false
    }

    /** May be called from any thread; the next interpreter/DOM check aborts running code. */
    override fun close() {
        closed.set(true)
        fetch?.close()
        taskScope.cancel()
        tasks.close()
        actionQueue.close()
        mutableFrameRequested.value = false
        connections.forEach { it.disconnect() }
    }

    private fun invokeRuntime(cx: Context, name: String, vararg arguments: Any): Any? {
        val objectScope = runtime ?: return null
        val function = ScriptableObject.getProperty(objectScope, name) as? Function ?: return null
        return function.call(cx, scope, objectScope, arguments)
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
                // Drain before inspecting: a page-defined stack accessor may reject another
                // promise, which must not mutate the tracker's active iterator.
                val rejections = mutableListOf<Any?>()
                cx.unhandledPromiseTracker.process { reason ->
                    if (rejections.size < 64) rejections.add(reason)
                    else omittedMessages++
                }
                rejections.forEach { reason ->
                    // Inspect only while the execution budget is still live. Never run a page
                    // getter after timeout merely to format an error.
                    if (budget?.canInspect() == true && runtime != null) {
                        try {
                            val reporter = ScriptableObject.getProperty(runtime, "rejection") as? Function
                            reporter?.call(cx, scope, runtime, arrayOf(reason))
                        } catch (_: ExecutionLimit) {
                            note("Promise 未处理的拒绝：诊断达到执行限额，无法读取拒绝值")
                        } catch (failure: Exception) {
                            noteFailure("Promise 拒绝诊断失败", failure)
                        }
                    } else note("Promise 未处理的拒绝：执行预算已结束，未再执行对象取值")
                }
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

    private fun fetchScript(initialUrl: String, job: Job?): JavaScriptSource? {
        fun checkDownload() {
            job?.ensureActive()
            if (closed.get()) throw CancellationException("JavaScript session closed")
        }
        val downloadStartedAt = System.nanoTime()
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
                        note("外部脚本超过 8 MiB，已跳过：$address")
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
                                note("外部脚本超过 8 MiB，已跳过：$address")
                                return null
                            }
                            bytes.write(buffer, 0, count)
                        }
                    }
                    checkDownload()
                    note("脚本下载完成：${bytes.size()} 字节，${(System.nanoTime() - downloadStartedAt) / 1_000_000} ms：$address")
                    return JavaScriptSource(address, bytes.toByteArray().toString(Charsets.UTF_8), requestedUrl = initialUrl)
                } else {
                    note("外部脚本加载失败（HTTP $status）：$address\n请求地址：$initialUrl")
                    return null
                }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (failure: Exception) {
                checkDownload()
                note("外部脚本加载失败：$address\n${failure.javaClass.simpleName}: ${failure.message}")
                return null
            } finally {
                http.disconnect()
                connections.remove(http)
            }
        }
        note("外部脚本重定向次数超过限额：$initialUrl → $address")
        return null
    }

    private fun enrichDiagnostic(text: String): String {
        val caller = text.lineSequence().mapNotNull { frame ->
            scriptSources.values.firstNotNullOfOrNull { script ->
                if (script.name == "native-dom") null else {
                    val match = Regex(Regex.escape(script.name) + ":(\\d+)(?::(\\d+))?").find(frame)
                    match?.let { Triple(script, it.groupValues[1].toIntOrNull() ?: 0,
                        it.groupValues[2].toIntOrNull() ?: 0) }
                }
            }
        }.firstOrNull() ?: return text
        return text + "\n调用处源码：${caller.first.name}:${caller.second}\n" +
            caller.first.excerpt(caller.second, caller.third)
    }

    @Synchronized
    private fun noteFailure(label: String, failure: Throwable, first: Boolean = false) {
        val text = describeJavaScriptFailure(label, failure, scriptSources)
        if (text in messages) return
        // Errors remain visible even after a noisy script fills the log.
        if (messages.size >= 64) { messages.removeAt(messages.lastIndex); omittedMessages++ }
        if (first) messages.add(0, text) else messages.add(text)
    }

    @Synchronized
    private fun note(text: String) {
        val detail = enrichDiagnostic(text)
        if (detail in messages) return
        if (messages.size < 64) messages += detail.take(12_000)
        else omittedMessages++
    }

    @Synchronized
    private fun result(extra: String? = null, navigationUrl: String? = null): JavaScriptRenderResult {
        if (extra != null) note(extra)
        val actions = bridge?.drainUiActions()
        if (actions != null && (actions.scrollRequest != null || actions.externalOpenUrl != null) &&
            actionQueue.trySend(actions).isFailure && !closed.get()) {
            note("原生界面操作队列超过限额，操作已丢弃")
        }
        val overflow = if (omittedMessages > 0) listOf("日志限额：另有 $omittedMessages 条记录未展示") else emptyList()
        return JavaScriptRenderResult(lastHtml, messages.toList() + overflow, navigationUrl,
            ++revision, actions?.scrollRequest, actions?.externalOpenUrl).also { mutableUpdates.value = it }
    }

    private class ExecutionBudget(
        private val job: Job?, private val closed: AtomicBoolean
    ) {
        fun canInspect(): Boolean = job?.isActive != false && !closed.get()

        fun check(@Suppress("UNUSED_PARAMETER") count: Int) {
            // The host no longer imposes time, instruction or operation quotas. Keep cooperative
            // cancellation so leaving or closing the renderer can still stop interpreted code.
            if (job?.isActive == false || closed.get()) throw ExecutionLimit()
        }
    }

    // An Error deliberately bypasses JavaScript try/catch; scripts cannot swallow the stop signal.
    private class ExecutionLimit : Error()

    private companion object {
        const val MAX_HTML_CHARS = 1024 * 1024
        const val MAX_SCRIPT_BYTES = 8 * 1024 * 1024
        val CLASSIC_SCRIPT_TYPES = setOf("", "text/javascript", "application/javascript", "text/ecmascript", "application/ecmascript")
        val JAVA_GLOBALS = listOf("Packages", "java", "javax", "org", "com", "edu", "net", "JavaAdapter", "JavaImporter", "getClass", "importClass", "importPackage")
    }
}

internal fun safeHttpUrl(reference: String?, base: String?): String? {
    if (reference.isNullOrBlank()) return null
    return resolveHtmlHttpUrl(reference, base)
}
