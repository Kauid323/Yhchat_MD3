package com.yhchat.canary.htmltext.javascript

import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonParser
import com.yhchat.canary.ui.components.htmltext.HtmlParseLimits
import org.jsoup.nodes.DataNode
import org.jsoup.nodes.Comment
import org.jsoup.parser.Parser
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode
import java.util.IdentityHashMap
import java.util.UUID

data class JavaScriptScrollRequest(
    val x: Double? = null,
    val y: Double? = null,
    val nodeToken: String? = null,
    val behavior: String = "auto",
    val block: String = "start",
    val inline: String = "nearest"
)

data class JavaScriptUiActions(
    val scrollRequest: JavaScriptScrollRequest? = null,
    val externalOpenUrl: String? = null
)

/** Only JSON strings cross the boundary. No jsoup, Kotlin or Java object is visible to JavaScript. */
internal class NativeDomBridge(
    private val document: Document,
    private val checkpoint: () -> Unit,
    private val diagnostic: (String) -> Unit
) {
    var readyState: String = "loading"
    var currentScript: Element? = null
    private val gson = Gson()
    private val nodes = linkedMapOf<String, Node>("0" to document)
    private val ids = IdentityHashMap<Node, String>().apply { put(document, "0") }
    private val clickable = mutableSetOf<String>()
    private val events = mutableMapOf<String, String>()
    private val layoutTokens = mutableMapOf<String, String>()
    private val layoutBounds = mutableMapOf<String, List<Double>>()
    private var layoutGeneration = 0L
    private var publishedLayoutGeneration = -1L
    private var scrollNodeId: String? = null
    private var scrollRequest: JavaScriptScrollRequest? = null
    private var externalOpenUrl: String? = null
    private val nonce = UUID.randomUUID().toString()
    private var nextId = 1
    private var createdNodes = countNodes(document)
    private var writtenChars = 0L
    private var snapshotDirty = true
    private var cachedSnapshot: String? = null

    fun defaultNavigation(nodeId: String): String? {
        var node = nodes[nodeId]
        while (node != null) {
            if (node is Element && node.normalName() == "a" && node.hasAttr("href")) {
                val base = document.baseUri()
                val href = node.attr("href").trim()
                if (href.startsWith("#") && base.isBlank()) return href
                return safeHttpUrl(href, base)
            }
            node = node.parentNode()
        }
        return null
    }

    fun eventNodeId(eventId: String): String? = events[eventId]

    fun drainUiActions(): JavaScriptUiActions {
        val pendingNode = scrollNodeId
        val scroll = if (pendingNode == null) scrollRequest else {
            // Resolve after snapshot publication, including later mutations in the same task.
            layoutTokens.entries.firstOrNull { it.value == pendingNode }?.key?.let { token ->
                scrollRequest?.copy(nodeToken = token)
            }
        }
        val actions = JavaScriptUiActions(scroll, externalOpenUrl)
        scrollRequest = null
        scrollNodeId = null
        externalOpenUrl = null
        return actions
    }

    /** UI-provided document coordinates in CSS pixels; tokens originate only in our snapshot. */
    fun updateLayout(bounds: Map<String, List<Double>>) {
        // Each UI report is a complete measured set; hidden/disappeared boxes must not
        // inherit a rectangle from an earlier frame merely because the DOM stays attached.
        if (publishedLayoutGeneration != layoutGeneration) return
        // A delayed report from an older snapshot must not erase a newer measured set.
        if (bounds.isNotEmpty() && bounds.keys.none { it in layoutTokens }) return
        layoutBounds.clear()
        for ((token, rect) in bounds) {
            val nodeId = layoutTokens[token] ?: continue
            val node = nodes[nodeId] ?: continue
            if (rect.size != 4 || rect.any { !it.isFinite() } || rect[2] < 0.0 || rect[3] < 0.0) continue
            if (isConnected(node)) layoutBounds[nodeId] = rect.toList()
        }
    }

    private fun isConnected(node: Node): Boolean {
        var root = node
        while (root.parentNode() != null) root = root.parentNode()!!
        return root === document
    }

    private data class MutationState(
        val parent: Node?,
        val children: List<Node>,
        val attributes: Map<String, String>,
        val characterData: String?,
        val documentTitle: String?
    )

    private fun mutationState(node: Node) = MutationState(
        node.parentNode(), node.childNodes().toList(),
        (node as? Element)?.attributes()?.associate { it.key to it.value }.orEmpty(),
        when (node) {
            is TextNode -> node.wholeText
            is DataNode -> node.wholeData
            is Comment -> node.data
            else -> null
        },
        (node as? Document)?.title()
    )

    fun command(operation: String, encoded: String): String {
        checkpoint()
        require(encoded.length <= MAX_WRITE_CHARS) { "DOM arguments exceed limit" }
        val args = JsonParser.parseString(encoded).asJsonArray
        fun str(index: Int): String = args.getOrNull(index)?.let {
            if (it.isJsonNull) "" else it.asString
        }.orEmpty()
        fun node(index: Int): Node = nodes[str(index)] ?: throw IllegalArgumentException("Unknown DOM node")
        fun element(index: Int): Element = node(index) as? Element
            ?: throw IllegalArgumentException("Expected element")
        val mutationTarget = when {
            operation == "write" -> document.body()
            operation in setOf("set", "insert", "remove") -> node(0)
            operation == "attribute" && str(2) in setOf("set", "remove") -> node(0)
            operation == "class" && str(1) != "contains" -> node(0)
            operation == "style" && str(1) !in setOf("get", "all") -> node(0)
            else -> null
        }
        val beforeMutation = mutationTarget?.let(::mutationState)
        val wasConnected = mutationTarget?.let(::isConnected) == true ||
            (operation == "insert" && isConnected(node(1)))
        val value: Any? = try { when (operation) {
            "get" -> get(node(0), str(1))
            "geometry" -> {
                val target = node(0)
                if (!isConnected(target)) listOf(0.0, 0.0, 0.0, 0.0)
                else layoutBounds[str(0)] ?: throw IllegalStateException("Layout measurement is not available for this element")
            }
            "scrollTo" -> {
                val x = str(0).toDoubleOrNull()?.takeIf { it.isFinite() } ?: 0.0
                val y = str(1).toDoubleOrNull()?.takeIf { it.isFinite() } ?: 0.0
                require(str(2) in setOf("auto", "instant", "smooth")) { "Invalid scroll behavior" }
                scrollNodeId = null
                scrollRequest = JavaScriptScrollRequest(x = x, y = y, behavior = str(2))
                null
            }
            "scrollIntoView" -> {
                val target = element(0)
                require(str(1) in setOf("start", "center", "end", "nearest") && str(2) in setOf("start", "center", "end", "nearest")) { "Invalid scroll alignment" }
                require(str(3) in setOf("auto", "instant", "smooth")) { "Invalid scroll behavior" }
                if (isConnected(target)) {
                    scrollNodeId = id(target)
                    scrollRequest = JavaScriptScrollRequest(block = str(1), inline = str(2), behavior = str(3))
                }
                null
            }
            "open" -> {
                externalOpenUrl = safeHttpUrl(str(0), document.baseUri())
                    ?: throw IllegalArgumentException("window.open supports only HTTP(S) URLs")
                null
            }
            "set" -> {
                val target = node(0)
                val property = str(1)
                val text = str(2)
                reserveWrite(text)
                when (property) {
                    "textContent", "innerText" -> when (target) {
                        is Document -> Unit
                        is Element -> {
                            if (text.isNotEmpty()) reserveNodes(1)
                            target.empty()
                            if (text.isNotEmpty()) target.appendChild(TextNode(text))
                        }
                        is TextNode -> target.text(text)
                        is DataNode -> target.setWholeData(text)
                        is Comment -> target.setData(text)
                        else -> Unit
                    }
                    "nodeValue", "data" -> when (target) {
                        is TextNode -> target.text(text)
                        is DataNode -> target.setWholeData(text)
                        is Comment -> target.setData(text)
                        else -> Unit
                    }
                    "innerHTML" -> {
                        val el = target as? Element ?: throw IllegalArgumentException("Expected element")
                        val fragment = Parser.htmlParser().parseFragmentInput(text, el, document.baseUri())
                        reserveNodes(fragment.sumOf(::countNodes))
                        validateFragmentDepth(el, fragment)
                        el.empty()
                        fragment.toList().forEach { el.appendChild(it) }
                    }
                    "title" -> if (target === document) document.title(text) else (target as? Element)?.attr("title", text)
                    "className" -> (target as? Element)?.attr("class", text)
                    "checked", "disabled", "hidden" -> (target as? Element)?.let {
                        if (text == "true") it.attr(property, "") else it.removeAttr(property)
                    }
                    "value" -> (target as? Element)?.let {
                        if (it.normalName() == "textarea") it.text(text) else it.attr("value", text)
                    }
                    else -> if (property in ATTRIBUTE_PROPERTIES) (target as? Element)?.attr(property, text)
                }
                null
            }
            "query" -> query(element(0), str(1)).map(::id)
            "matches" -> { validateSelector(str(1)); element(0).`is`(str(1)) }
            "byId" -> document.getElementById(str(0))?.let(::id)
            "create" -> {
                val tag = str(0).lowercase()
                require(tag.matches(Regex("[a-z][a-z0-9-]{0,50}"))) { "Invalid tag" }
                reserveNodes(1)
                id(Element(tag))
            }
            "text" -> {
                reserveNodes(1)
                val text = str(0)
                reserveWrite(text)
                id(TextNode(text))
            }
            "attribute" -> element(0).let { el ->
                val name = str(1).take(128)
                when (str(2)) {
                    "get" -> if (el.hasAttr(name)) el.attr(name) else null
                    "has" -> el.hasAttr(name)
                    "remove" -> { el.removeAttr(name); null }
                    "set" -> {
                        require(name.matches(Regex("[a-zA-Z_:][a-zA-Z0-9_:.-]*"))) { "Invalid attribute" }
                        reserveWrite(str(3))
                        el.attr(name, str(3))
                        null
                    }
                    else -> null
                }
            }
            "insert" -> {
                val parent = element(0)
                val child = node(1)
                val reference = str(2).takeIf { it.isNotEmpty() }?.let {
                    nodes[it] ?: throw IllegalArgumentException("Unknown reference node")
                }
                require(child !== document && child !== parent && parent.parents().none { it === child }) {
                    "Invalid DOM hierarchy"
                }
                require(reference == null || reference.parentNode() === parent) { "Invalid reference node" }
                validateFragmentDepth(parent, listOf(child))
                if (child !== reference) {
                    if (reference == null) parent.appendChild(child) else reference.before(child)
                }
                id(child)
            }
            "remove" -> { node(0).takeUnless { it === document }?.remove(); null }
            "clone" -> {
                val original = node(0)
                reserveNodes(countNodes(original))
                val clone = original.clone()
                if (str(1) == "false" && clone is Element) clone.empty()
                id(clone)
            }
            "class" -> {
                val el = element(0)
                val token = str(2)
                require(token.isNotEmpty() && token.none { it.isWhitespace() } && token.length <= 256) { "Invalid class" }
                // DOMTokenList is a case-sensitive ordered set; jsoup.hasClass is not.
                val classes = LinkedHashSet(el.classNames())
                when (str(1)) {
                    "contains" -> classes.contains(token)
                    "add" -> { classes.add(token); el.classNames(classes); true }
                    "remove" -> { classes.remove(token); el.classNames(classes); false }
                    "toggle" -> {
                        val force = str(3)
                        val enabled = if (force.isEmpty()) !classes.contains(token) else force == "true"
                        if (enabled) classes.add(token) else classes.remove(token)
                        el.classNames(classes)
                        enabled
                    }
                    else -> false
                }
            }
            "style" -> {
                val el = element(0)
                val action = str(1)
                if (action == "all") el.attr("style")
                else if (action == "replace") {
                    reserveWrite(str(2)); el.attr("style", str(2)); null
                } else {
                    val property = str(2).lowercase()
                    require(property.matches(Regex("--?[a-z][a-z0-9-]*|[a-z][a-z0-9-]*"))) { "Invalid CSS property" }
                    val declarations = linkedMapOf<String, String>()
                    el.attr("style").split(';').forEach { part ->
                        val colon = part.indexOf(':')
                        if (colon > 0) declarations[part.substring(0, colon).trim().lowercase()] = part.substring(colon + 1).trim()
                    }
                    val previous = declarations[property].orEmpty()
                    if (action == "get") previous
                    else {
                        reserveWrite(str(3))
                        if (action == "remove" || str(3).isEmpty()) declarations.remove(property)
                        else declarations[property] = str(3)
                        el.attr("style", declarations.entries.joinToString(";") { "${it.key}:${it.value}" })
                        previous
                    }
                }
            }
            "listen" -> {
                val targetId = str(0)
                if (str(1) == "click") {
                    val changed = if (str(2) == "true") clickable.add(targetId) else clickable.remove(targetId)
                    if (changed) snapshotDirty = true
                }
                null
            }
            "write" -> {
                val text = str(0)
                reserveWrite(text)
                val fragment = Parser.htmlParser().parseFragmentInput(text, document.body(), document.baseUri())
                reserveNodes(fragment.sumOf(::countNodes))
                validateFragmentDepth(document.body(), fragment)
                fragment.toList().forEach { document.body().appendChild(it) }
                null
            }
            "diagnostic" -> {
                val kind = str(0)
                diagnostic(buildString {
                    appendLine(when (kind) {
                        "unsupported" -> "未实现的浏览器行为"
                        "callback-error" -> "JavaScript 回调异常"
                        "promise-rejection" -> "Promise 未处理的拒绝"
                        "handler-compile-error" -> "内联事件编译失败"
                        "console" -> "JavaScript 控制台"
                        else -> "JavaScript 诊断（$kind）"
                    })
                    appendLine("API / 回调：${str(1).take(1024)}")
                    appendLine("传入参数：${str(2).take(1024)}")
                    if (str(3).isNotBlank()) appendLine("异常：${str(3).take(2048)}")
                    if (str(4).isNotBlank()) appendLine("JavaScript 调用链：\n${str(4).take(4096)}")
                }.trimEnd())
                null
            }
            else -> throw IllegalArgumentException("Unsupported DOM operation")
        } } finally {
            // Invalidate only an actual connected-tree change, including partial mutations
            // before a host exception. Repeated same-value setAttribute/style calls stay stable.
            if (mutationTarget != null && (wasConnected || isConnected(mutationTarget)) &&
                beforeMutation != mutationState(mutationTarget)) {
                layoutGeneration++
                snapshotDirty = true
                layoutBounds.clear()
            }
        }
        checkpoint()
        val result = gson.toJson(value)
        require(result.length <= MAX_SNAPSHOT_CHARS) { "DOM result exceeds limit" }
        return result
    }

    private fun get(node: Node, property: String): Any? {
        val el = node as? Element
        return when (property) {
            "nodeType" -> when (node) { is Document -> 9; is TextNode, is DataNode -> 3; is Element -> 1; else -> 8 }
            "isConnected" -> isConnected(node)
            "nodeName", "tagName" -> if (node is Document) "#document" else if (el != null) el.tagName().uppercase() else "#text"
            "textContent" -> textContent(node)
            "nodeValue", "data" -> when (node) {
                is TextNode -> node.wholeText
                is DataNode -> node.wholeData
                is Comment -> node.data
                else -> null
            }
            "innerText" -> if (el != null) el.wholeText() else if (node is TextNode) node.wholeText else ""
            "innerHTML" -> el?.html().orEmpty()
            "outerHTML" -> node.outerHtml()
            "parentNode" -> node.parentNode()?.let(::id)
            "parentElement" -> (node.parentNode() as? Element)?.takeUnless { it is Document }?.let(::id)
            "currentScript" -> currentScript?.let(::id)
            "children" -> el?.children()?.map(::id).orEmpty()
            "childNodes" -> node.childNodes().map(::id)
            "firstChild" -> node.childNodes().firstOrNull()?.let(::id)
            "lastChild" -> node.childNodes().lastOrNull()?.let(::id)
            "nextSibling" -> node.nextSibling()?.let(::id)
            "previousSibling" -> node.previousSibling()?.let(::id)
            "body" -> id(document.body())
            "head" -> id(document.head())
            "documentElement" -> document.selectFirst("html")?.let(::id)
            "readyState" -> readyState
            "URL", "baseURI" -> document.baseUri()
            "title" -> if (node === document) document.title() else el?.attr("title").orEmpty()
            "className" -> el?.className().orEmpty()
            "checked", "disabled", "hidden" -> el?.hasAttr(property) == true
            "value" -> el?.`val`().orEmpty()
            "href", "src" -> el?.let {
                val raw = it.attr(property)
                if (!it.hasAttr(property)) "" else safeHttpUrl(raw, document.baseUri()) ?: raw
            }.orEmpty()
            "attributes" -> el?.attributes()?.associate { it.key to it.value }.orEmpty()
            else -> if (property in ATTRIBUTE_PROPERTIES) el?.attr(property).orEmpty() else null
        }
    }

    private fun textContent(root: Node): String? {
        if (root is Document) return null
        if (root is TextNode) return root.wholeText
        if (root is DataNode) return root.wholeData
        if (root is Comment) return root.data
        val result = StringBuilder()
        val stack = java.util.ArrayDeque<Node>()
        root.childNodes().asReversed().forEach(stack::add)
        while (stack.isNotEmpty()) {
            val node = stack.removeLast()
            when (node) {
                is TextNode -> result.append(node.wholeText)
                is DataNode -> result.append(node.wholeData)
                is Comment -> Unit
                else -> node.childNodes().asReversed().forEach(stack::add)
            }
            require(result.length <= MAX_SNAPSHOT_CHARS) { "DOM text exceeds limit" }
        }
        return result.toString()
    }

    private fun validateFragmentDepth(parent: Element, roots: List<Node>) {
        var parentDepth = 0
        var ancestor: Node? = parent
        while (ancestor?.parentNode() != null) { parentDepth++; ancestor = ancestor.parentNode() }
        val stack = java.util.ArrayDeque<Pair<Node, Int>>()
        roots.forEach { stack.add(it to parentDepth + 1) }
        var count = 0
        while (stack.isNotEmpty()) {
            val (node, depth) = stack.removeLast()
            require(++count <= MAX_NODES && depth <= HtmlParseLimits.TestPage.maxNestingDepth) { "DOM tree limit" }
            node.childNodes().forEach { stack.add(it to depth + 1) }
        }
    }

    private fun validateSelector(selector: String) {
        require(selector.length in 1..256) { "Selector exceeds limit" }
        // jsoup regex/text extensions are not browser querySelector syntax and can be expensive.
        require(!Regex(":(?:matches|contains|has)\\b|\\[[^]]*~=", RegexOption.IGNORE_CASE).containsMatchIn(selector)) {
            "Unsupported selector"
        }
    }

    private fun query(element: Element, selector: String): List<Element> {
        validateSelector(selector)
        // jsoup select() includes its receiver; DOM querySelector(All) searches descendants.
        return element.select(selector).filter { it !== element }.take(MAX_NODES)
    }

    private fun id(node: Node): String = ids[node] ?: run {
        require(nodes.size < MAX_NODES) { "DOM node handle limit" }
        val id = (nextId++).toString()
        ids[node] = id
        nodes[id] = node
        id
    }

    private fun reserveWrite(text: String) {
        writtenChars += text.length
        if (text.length > MAX_WRITE_CHARS || writtenChars > 2L * MAX_SNAPSHOT_CHARS) {
            throw IllegalStateException("DOM write limit")
        }
    }

    private fun reserveNodes(count: Int) {
        createdNodes += count
        require(createdNodes <= MAX_NODES) { "DOM node creation limit" }
    }

    private fun countNodes(root: Node): Int {
        var count = 0
        val stack = java.util.ArrayDeque<Node>()
        stack.add(root)
        while (stack.isNotEmpty()) {
            val node = stack.removeLast()
            if (++count > MAX_NODES) return count
            node.childNodes().forEach(stack::add)
        }
        return count
    }

    fun snapshot(): String {
        // Viewport/rAF tasks commonly change no DOM. Reuse the successful snapshot and
        // its token maps instead of cloning and serializing the whole document every frame.
        cachedSnapshot?.takeUnless { snapshotDirty }?.let { return it }
        val nextEvents = mutableMapOf<String, String>()
        val nextLayoutTokens = mutableMapOf<String, String>()
        if (countNodes(document) > MAX_NODES) {
            diagnostic("DOM 节点超过执行限额，已停止生成快照")
            throw IllegalStateException("DOM node limit")
        }
        // Bound serialization before asking jsoup to allocate the full output string.
        var size = 0L
        val stack = java.util.ArrayDeque<Node>()
        stack.add(document)
        while (stack.isNotEmpty()) {
            val node = stack.removeLast()
            size += when (node) {
                is TextNode -> node.wholeText.length.toLong() * 6
                is DataNode -> node.wholeData.length.toLong() * 6
                is Comment -> node.data.length.toLong() * 6
                else -> 32L
            }
            if (node is Element) {
                node.attributes().forEach { size += it.key.length + it.value.length.toLong() * 6 }
                // The snapshot writes STYLE as raw text and empties SCRIPT. Counting either
                // as escaped text rejects legitimate large SSR stylesheets (e.g. the post page).
                if (node.normalName() == "style") size += textContent(node).orEmpty().length
            }
            if (size > MAX_SNAPSHOT_CHARS) {
                diagnostic("DOM 输出超过 1 MiB 限额")
                throw IllegalStateException("DOM output limit")
            }
            if (node !is Element || node.normalName() !in setOf("style", "script")) {
                node.childNodes().forEach(stack::add)
            }
        }
        val clone = document.clone()
        val originals = document.getAllElements()
        val copies = clone.getAllElements()
        val delegated = "0" in clickable || "window" in clickable
        originals.zip(copies).forEach { (original, copy) ->
            // Never alter tags or authored href: CSS ancestry and default navigation remain intact.
            // STYLE is raw text in HTML. jsoup TextNodes would entity-escape generated
            // CSS (e.g. child selectors and quoted content), changing the next parse.
            if (original.normalName() == "style") {
                copy.empty().appendChild(DataNode(textContent(original).orEmpty()))
            }
            copy.removeAttr("data-native-event-href")
            // Strip authored markers before issuing an opaque token for a measured native box.
            copy.removeAttr("data-native-html-node")
            if (original !is Document && original.normalName() !in setOf("head", "script", "style", "meta", "link", "title", "template")) {
                val nodeId = id(original)
                val token = "$nonce-$layoutGeneration-$nodeId"
                nextLayoutTokens[token] = nodeId
                copy.attr("data-native-html-node", token)
            }
            val nodeId = ids[original]
            val hasHandler = nodeId in clickable || original.hasAttr("onclick")
            val inheritedHandler = delegated || original.parents().any {
                ids[it] in clickable || it.hasAttr("onclick")
            }
            val needsDispatch = hasHandler || (inheritedHandler && original.normalName() in setOf("a", "button", "input"))
            if (needsDispatch && original !is Document && original.normalName() !in setOf("html", "head", "script", "style")) {
                val eventId = "$nonce-${id(original)}"
                nextEvents[eventId] = id(original)
                copy.attr("data-native-event-href", "native-html-js:$eventId")
            }
            copy.attributes().asList().filter { it.key.startsWith("on", true) }.forEach { copy.removeAttr(it.key) }
            for (attr in listOf("href", "src", "action")) {
                if (copy.attr(attr).trimStart().startsWith("javascript:", true)) copy.removeAttr(attr)
            }
        }
        // Keep inert script elements in place for sibling/nth-child CSS matching.
        clone.select("script").forEach { it.empty() }
        val html = clone.outerHtml()
        if (html.length > MAX_SNAPSHOT_CHARS) {
            diagnostic("DOM 输出超过 1 MiB 限额")
            throw IllegalStateException("DOM output limit")
        }
        // Publish atomically only after serialization and every bound check succeeds.
        events.clear()
        events.putAll(nextEvents)
        layoutTokens.clear()
        layoutTokens.putAll(nextLayoutTokens)
        publishedLayoutGeneration = layoutGeneration
        layoutBounds.keys.retainAll(layoutTokens.values.toSet())
        cachedSnapshot = html
        snapshotDirty = false
        return html
    }

    private fun JsonArray.getOrNull(index: Int) = if (index in 0 until size()) get(index) else null

    private companion object {
        val MAX_NODES = HtmlParseLimits.TestPage.maxNodeCount
        const val MAX_WRITE_CHARS = 128 * 1024
        const val MAX_SNAPSHOT_CHARS = 1024 * 1024
        val ATTRIBUTE_PROPERTIES = setOf("id", "href", "src", "name", "type", "title", "alt", "role")
    }
}
