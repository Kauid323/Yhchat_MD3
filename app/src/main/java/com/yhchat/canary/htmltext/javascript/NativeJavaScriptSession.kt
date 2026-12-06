package com.yhchat.canary.htmltext.javascript

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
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
    private var scope: ScriptableObject? = null
    private var runtime: Scriptable? = null
    private var bridge: NativeDomBridge? = null
    private var lastHtml = ""
    private var budget: ExecutionBudget? = null
    @Volatile private var connection: HttpURLConnection? = null

    private val factory = object : ContextFactory() {
        override fun makeContext(): Context = super.makeContext().apply {
            optimizationLevel = -1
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
                    cx: Context, scope: Scriptable, javaObject: Any, staticType: Class<*>?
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
            }.sortedBy { it.hasAttr("src") && it.hasAttr("defer") && !it.hasAttr("async") }
            if (parsed.activeElements.any { it.normalName() == "script" && it.attr("type") == "module" }) {
                note("当前仅支持 classic scripts，module 脚本已跳过")
            }
            if (scripts.any { it.hasAttr("async") }) note("async 脚本按受限顺序执行，不模拟浏览器并行下载")
            if (scripts.size > MAX_SCRIPTS) note("脚本数量超过 16 个，其余脚本已跳过")
            val started = System.nanoTime()
            val job = currentCoroutineContext()[Job]
            budget = ExecutionBudget(job, closed, started + INITIALIZE_TIMEOUT_NS)
            try {
                inContext { cx ->
                    val global = cx.initSafeStandardObjects()
                    // Safe standard objects omit LiveConnect; block familiar aliases as defense in depth.
                    for (name in JAVA_GLOBALS) {
                        global.defineProperty(name, Undefined.instance,
                            ScriptableObject.READONLY or ScriptableObject.PERMANENT)
                    }
                    val native = object : BaseFunction() {
                        override fun call(
                            cx: Context, scope: Scriptable, thisObj: Scriptable, args: Array<out Any>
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
                    var externalCount = 0
                    var scriptChars = 0
                    for ((index, element) in scripts.take(MAX_SCRIPTS).withIndex()) {
                        checkBudget()
                        if (element.hasAttr("src") && element.hasAttr("defer") && !element.hasAttr("async")) {
                            dom.readyState = "interactive"
                        }
                        val text = if (element.hasAttr("src")) {
                            if (++externalCount > MAX_EXTERNAL_SCRIPTS) {
                                note("外部脚本超过 3 个，其余外链已跳过")
                                continue
                            }
                            val url = safeHttpUrl(element.attr("src"), document.baseUri())
                            if (url == null) {
                                note("外部脚本地址无效或不是 HTTP(S)，已跳过")
                                continue
                            }
                            fetchScript(url) ?: continue
                        } else element.data()
                        scriptChars += text.length
                        if (text.length > MAX_SCRIPT_CHARS || scriptChars > MAX_TOTAL_SCRIPT_CHARS) {
                            note("脚本大小超过执行限额，已跳过")
                            continue
                        }
                        dom.currentScript = element
                        try {
                            executeSafely("脚本 ${index + 1}") {
                                cx.evaluateString(global, text, "script-${index + 1}", 1, null)
                            }
                        } finally { dom.currentScript = null }
                    }
                    dom.readyState = "interactive"
                    executeSafely("DOMContentLoaded") { invokeRuntime(cx, "ready", "DOMContentLoaded") }
                    dom.readyState = "complete"
                    executeSafely("load") { invokeRuntime(cx, "ready", "load") }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: ExecutionLimit) {
                note("JavaScript 已达到时间、指令或操作限额，后续脚本已停止")
            } catch (_: Exception) {
                note("JavaScript 初始化失败，显示已生成的 HTML")
            } finally {
                budget = null
                connection?.disconnect()
                connection = null
            }
            currentCoroutineContext().ensureActive()
            if (!closed.get()) updateSnapshot(dom)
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
                note("点击脚本达到执行限额，已停止")
            } catch (_: Exception) {
                note("点击脚本执行失败")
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
        connection?.disconnect()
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
        val cx = factory.enterContext()
        try { block(cx) } finally { Context.exit() }
    }

    private inline fun executeSafely(label: String, block: () -> Any?) {
        try { block() }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (limit: ExecutionLimit) { throw limit }
        catch (_: Exception) { note("$label 执行失败或使用了不支持的 API") }
    }

    private fun checkBudget() { budget?.check(0) }

    private fun fetchScript(initialUrl: String): String? {
        var address = initialUrl
        repeat(3) {
            checkBudget()
            val http = URL(address).openConnection() as HttpURLConnection
            connection = http
            try {
                http.instanceFollowRedirects = false
                http.connectTimeout = 2_000
                http.readTimeout = 2_000
                http.setRequestProperty("Accept", "text/javascript,application/javascript;q=0.9,*/*;q=0.1")
                http.setRequestProperty("User-Agent", "Yhchat-NativeHTML/1.0")
                val status = http.responseCode
                checkBudget()
                if (status in setOf(301, 302, 303, 307, 308)) {
                    address = safeHttpUrl(http.getHeaderField("Location"), address) ?: return null
                } else if (status in 200..299) {
                    if (http.contentLengthLong > MAX_SCRIPT_CHARS) {
                        note("外部脚本超过 128 KiB，已跳过")
                        return null
                    }
                    val bytes = ByteArrayOutputStream()
                    http.inputStream.use { input ->
                        val buffer = ByteArray(4096)
                        while (true) {
                            checkBudget()
                            val count = input.read(buffer)
                            if (count < 0) break
                            if (bytes.size() + count > MAX_SCRIPT_CHARS) {
                                note("外部脚本超过 128 KiB，已跳过")
                                return null
                            }
                            bytes.write(buffer, 0, count)
                        }
                    }
                    checkBudget()
                    return bytes.toByteArray().toString(Charsets.UTF_8)
                } else {
                    note("外部脚本加载失败（HTTP $status）")
                    return null
                }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (limit: ExecutionLimit) { throw limit }
            catch (_: Exception) {
                checkBudget()
                note("外部脚本加载失败或超时")
                return null
            } finally {
                http.disconnect()
                connection = null
            }
        }
        note("外部脚本重定向次数超过限额")
        return null
    }

    private fun note(text: String) { if (messages.size < 24 && text !in messages) messages += text.take(200) }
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
        const val MAX_SCRIPTS = 16
        const val MAX_EXTERNAL_SCRIPTS = 3
        const val MAX_SCRIPT_CHARS = 128 * 1024
        const val MAX_TOTAL_SCRIPT_CHARS = 512 * 1024
        const val INITIALIZE_TIMEOUT_NS = 8_000_000_000L
        const val EVENT_TIMEOUT_NS = 1_500_000_000L
        val CLASSIC_SCRIPT_TYPES = setOf("", "text/javascript", "application/javascript", "text/ecmascript", "application/ecmascript")
        val JAVA_GLOBALS = listOf("Packages", "java", "javax", "org", "com", "edu", "net", "JavaAdapter", "JavaImporter", "getClass", "importClass", "importPackage")
    }
}

internal fun safeHttpUrl(reference: String?, base: String?): String? {
    if (reference.isNullOrBlank()) return null
    return resolveHtmlHttpUrl(reference, base)
}
