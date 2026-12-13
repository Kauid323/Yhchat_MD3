package com.yhchat.canary.ui.components.htmltext

import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.jsoup.nodes.DataNode
import org.jsoup.nodes.Element
import org.jsoup.nodes.TextNode
import org.jsoup.parser.Parser

internal data class StylesheetSource(val key: String, val href: String? = null, val css: String? = null)
internal data class StylesheetRequest(
    val baseUrl: String?,
    val sources: List<StylesheetSource>,
    val diagnostics: List<String> = emptyList()
)
internal data class StylesheetResult(
    val sheets: Map<String, String> = emptyMap(),
    val diagnostics: List<String> = emptyList(),
    val loadedCount: Int = 0
)

internal fun inlineStylesheetKey(index: Int): String = "\u0000inline-style:$index"
internal fun Element.stylesheetText(): String = buildString {
    childNodes().forEach { child ->
        when (child) {
            is DataNode -> append(child.wholeData)
            is TextNode -> append(child.wholeText)
        }
    }
}

/** Equality depends only on style sources and their base, never unrelated DOM mutations. */
internal fun stylesheetRequest(html: String, baseUrl: String?, limits: HtmlParseLimits): StylesheetRequest {
    if (html.isBlank()) return StylesheetRequest(baseUrl, emptyList())
    val parsed = try { parseNativeHtmlDocument(html, limits, baseUrl) }
    catch (_: IllegalArgumentException) {
        return StylesheetRequest(baseUrl, emptyList(), listOf("CSS：HTML 超过解析上限，无法提取样式表"))
    }
    var styleIndex = 0
    val sources = buildList {
        for (element in parsed.activeElements) {
            when (element.normalName()) {
                "style" -> {
                    val key = inlineStylesheetKey(styleIndex++)
                    val type = element.attr("type").trim()
                    if (type.isEmpty() || type.equals("text/css", true)) {
                        add(StylesheetSource(key, css = element.stylesheetText()))
                    }
                }
                "link" -> if (element.tag().namespace() == Parser.NamespaceHtml &&
                    isStylesheetLink(element.htmlAttributes()) && element.attr("href").isNotBlank()) {
                    add(StylesheetSource(element.attr("href"), href = element.attr("href")))
                }
            }
        }
    }.distinctBy { it.key }
    return StylesheetRequest(parsed.baseUrl, sources)
}

/** Page-owned successful-response cache. Calls are serialized and memory is bounded. */
internal class StylesheetLoader(private val limits: HtmlParseLimits) {
    private val mutex = Mutex()
    private val cache = linkedMapOf<String, FetchedStylesheet>()
    private var cacheBytes = 0L

    suspend fun load(
        request: StylesheetRequest,
        onProgress: suspend (StylesheetResult) -> Unit = {}
    ): StylesheetResult = withContext(Dispatchers.IO) {
        mutex.withLock { coroutineScope {
            val pending = mutableMapOf<String, Deferred<Pair<FetchedStylesheet?, List<String>>>>()
            val sheets = linkedMapOf<String, String>()
            val diagnostics = request.diagnostics.toMutableList()
            val attempted = mutableSetOf<String>()
            val loaded = mutableSetOf<String>()
            val failed = mutableSetOf<String>()
            var fetchedBytes = 0L
            var retainedChars = 0L
            var expansionChars = 0L
            fun note(url: String?, reason: String) {
                if (diagnostics.size < 100) diagnostics.add("CSS：$reason${url?.let { " · $it" }.orEmpty()}")
            }
            fun result() = StylesheetResult(sheets.toMap(), diagnostics.distinct(), loaded.size)
            suspend fun fetch(url: String, refererUrl: String?): FetchedStylesheet? {
                if (url in failed) return null
                if (url !in attempted && attempted.size >= limits.maxStylesheetCount) {
                    note(url, "超过 ${limits.maxStylesheetCount} 个样式表上限"); return null
                }
                attempted.add(url)
                val preloaded = pending.remove(url)?.await()
                preloaded?.second?.forEach { note(url, it) }
                val sheet = cache[url] ?: if (preloaded != null) preloaded.first
                    else fetchStylesheet(url, limits.maxStylesheetBytes, refererUrl) { note(url, it) }
                if (sheet == null) { failed.add(url); return null }
                if (url !in loaded) {
                    if (fetchedBytes + sheet.byteCount > limits.maxTotalStylesheetBytes) {
                        note(url, "超过样式表总大小上限"); failed.add(url); return null
                    }
                    fetchedBytes += sheet.byteCount
                    loaded.add(url)
                }
                if (url !in cache) {
                    while (cache.isNotEmpty() && (cacheBytes + sheet.byteCount > limits.maxTotalStylesheetBytes ||
                            cache.size >= limits.maxStylesheetCount)) {
                        val oldest = cache.keys.first()
                        cacheBytes -= cache.remove(oldest)!!.byteCount
                    }
                    if (sheet.byteCount <= limits.maxTotalStylesheetBytes && limits.maxStylesheetCount > 0) {
                        cache[url] = sheet
                        cacheBytes += sheet.byteCount
                    }
                }
                return sheet
            }
            suspend fun expand(css: String, base: String?, ancestors: Set<String>, depth: Int): String {
                currentCoroutineContext().ensureActive()
                val clean = stripCssComments(css).removePrefix("\uFEFF")
                val output = StringBuilder()
                var offset = 0
                while (offset < clean.length) {
                    while (offset < clean.length && clean[offset].isWhitespace()) offset++
                    val end = leadingStatementEnd(clean, offset)
                    if (end < 0) break
                    val statement = clean.substring(offset, end).trim()
                    when {
                        statement.startsWith("@charset", true) -> Unit
                        statement.matches(Regex("(?is)@layer\\s+[^{};]+")) -> output.append(statement).append(';')
                        statement.startsWith("@import", true) -> {
                            val import = parseStylesheetImport(statement)
                            if (import == null) note(base, "不支持或无效的 @import 条件，已跳过")
                            else {
                                val url = resolveHtmlHttpUrl(import.href, base)?.substringBefore('#')
                                when {
                                    url == null -> note(import.href, "@import 地址无法解析；相对路径需要页面地址或 <base href>")
                                    url in ancestors -> note(url, "循环 @import，已跳过")
                                    depth >= 8 -> note(url, "@import 嵌套超过 8 层")
                                    else -> {
                                        val sheet = fetch(url, base)
                                        if (sheet != null && sheet.finalUrl.substringBefore('#') !in ancestors) {
                                            val nested = expand(sheet.css, sheet.finalUrl,
                                                ancestors + url + sheet.finalUrl.substringBefore('#'), depth + 1)
                                            output.append(import.wrap(nested))
                                        } else if (sheet != null) note(url, "重定向形成循环 @import，已跳过")
                                    }
                                }
                            }
                        }
                        else -> break
                    }
                    offset = end + 1
                }
                output.append(rebaseCssUrls(clean.substring(offset), base))
                // Bound repeated imports as well as network bytes (including DAG expansion).
                if (expansionChars + output.length > limits.maxTotalStylesheetBytes.toLong() * 2) {
                    note(base, "导入展开后超过样式总大小上限")
                    return ""
                }
                expansionChars += output.length
                return output.toString()
            }
            for (batch in request.sources.chunked(4)) {
                // At most four top-level responses are retained ahead of source-order application.
                for (source in batch) {
                    val url = source.href?.let { resolveHtmlHttpUrl(it, request.baseUrl) }?.substringBefore('#') ?: continue
                    if (url in cache || url in pending || url in failed || attempted.size >= limits.maxStylesheetCount) continue
                    attempted.add(url)
                    pending[url] = async {
                        val failures = mutableListOf<String>()
                        val sheet = fetchStylesheet(url, limits.maxStylesheetBytes, request.baseUrl) { failures.add(it) }
                        sheet to failures.toList()
                    }
                }
                for (source in batch) {
                currentCoroutineContext().ensureActive()
                val css = if (source.href == null) {
                    expand(source.css.orEmpty(), request.baseUrl, emptySet(), 0)
                } else {
                    val url = resolveHtmlHttpUrl(source.href, request.baseUrl)?.substringBefore('#')
                    if (url == null) {
                        note(source.href, "地址无法解析；相对路径需要页面地址或 <base href>")
                        null
                    } else fetch(url, request.baseUrl)?.let { sheet ->
                        expand(sheet.css, sheet.finalUrl, setOf(url, sheet.finalUrl.substringBefore('#')), 0)
                    }
                }
                if (css != null) {
                    if (retainedChars + css.length <= limits.maxTotalStylesheetBytes) {
                        sheets[source.key] = css
                        retainedChars += css.length
                    } else note(source.href, "展开后超过样式表总大小上限")
                }
                onProgress(result())
                }
            }
            result()
        } }
    }
}

/** Find a leading at-rule terminator without treating quoted/escaped semicolons as terminators. */
private fun leadingStatementEnd(css: String, start: Int): Int {
    if (css.getOrNull(start) != '@') return -1
    var quote: Char? = null
    var parentheses = 0
    var index = start
    while (index < css.length) {
        val c = css[index++]
        if (c == '\\') { index++; continue }
        if (quote != null) { if (c == quote) quote = null; continue }
        when (c) {
            '\'', '"' -> quote = c
            '(' -> parentheses++
            ')' -> if (--parentheses < 0) return -1
            '{', '}' -> if (parentheses == 0) return -1
            ';' -> if (parentheses == 0) return index - 1
        }
    }
    return -1
}

private data class StylesheetImport(val href: String, val media: String, val layer: String?) {
    fun wrap(css: String): String {
        val conditional = if (media.isBlank()) css else "@media $media {$css}"
        return if (layer == null) conditional else "@layer $layer {$conditional}"
    }
}

private fun parseStylesheetImport(statement: String): StylesheetImport? {
    val match = Regex("""(?is)^@import\s+(?:url\(\s*(?:"((?:\\.|[^"\\])*)"|'((?:\\.|[^'\\])*)'|([^\s)'"\\]+))\s*\)|"((?:\\.|[^"\\])*)"|'((?:\\.|[^'\\])*)')(.*)$""")
        .matchEntire(statement) ?: return null
    val href = (1..5).firstNotNullOfOrNull { match.groups[it]?.value } ?: return null
    var tail = match.groupValues[6].trim()
    var layer: String? = null
    val layerMatch = Regex("""(?is)^layer(?:\(\s*([\w.-]+)\s*\))?(?=\s|$)""").find(tail)
    if (layerMatch != null) {
        layer = layerMatch.groupValues[1]
        tail = tail.substring(layerMatch.value.length).trim()
    }
    // The native CSS engine cannot evaluate supports(); do not apply it unconditionally.
    if (tail.contains(Regex("(?i)\\bsupports\\s*\\(")) || tail.any { it in "{};\\\"'" }) return null
    return StylesheetImport(decodeCssUrlEscapes(href), tail, layer)
}
