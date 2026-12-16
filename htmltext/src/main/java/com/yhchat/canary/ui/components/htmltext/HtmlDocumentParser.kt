package com.yhchat.canary.ui.components.htmltext

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.parser.Parser

/**
 * HTML5 tree construction, before CSS matching or conversion to Compose nodes.
 *
 * Like Blink's HTMLTreeBuilder, the HTML parser owns insertion modes, implied end
 * tags, table foster parenting, formatting-element reconstruction and foreign
 * content. Do not reconstruct a second tree from tokenizer open/close callbacks:
 * those callbacks cannot represent reparented or reconstructed elements.
 */
data class ParsedHtmlDocument(
    val document: Document,
    // Document order, excluding the inert contents of HTML template elements.
    val activeElements: List<Element>,
    val baseUrl: String? = null
)

/** Separate opt-in page budgets from untrusted, frequently repeated chat messages. */
data class HtmlParseLimits(
    val maxInputLength: Int?, // null means no application-imposed document size limit.
    val maxNodeCount: Int,
    val maxNestingDepth: Int,
    val maxStylesheetCount: Int = 3,
    val maxStylesheetBytes: Int = 96 * 1024,
    val maxTotalStylesheetBytes: Int = 512 * 1024
) {
    init {
        require(maxInputLength == null || maxInputLength > 0)
        require(maxNodeCount > 0 && maxNestingDepth > 0)
        require(maxStylesheetCount >= 0 && maxStylesheetBytes >= 0 && maxTotalStylesheetBytes >= 0)
    }

    companion object {
        val Message = HtmlParseLimits(MAX_HTML_INPUT_LENGTH, MAX_HTML_NODE_COUNT, MAX_HTML_NESTING_DEPTH)
        // Explicit page rendering accepts the full document without a size cutoff.
        val TestPage = HtmlParseLimits(
            maxInputLength = null,
            maxNodeCount = 12_000,
            maxNestingDepth = 128,
            maxStylesheetCount = 64,
            maxStylesheetBytes = 2 * 1024 * 1024,
            maxTotalStylesheetBytes = 16 * 1024 * 1024
        )
    }
}

fun parseNativeHtmlDocument(
    html: String,
    limits: HtmlParseLimits = HtmlParseLimits.Message,
    baseUrl: String? = null,
    trackSourcePositions: Boolean = false
): ParsedHtmlDocument {
    require(limits.maxInputLength == null || html.length <= limits.maxInputLength) { "HTML input limit exceeded" }
    val normalized = html.replace("\r\n", "\n").replace('\r', '\n')
    val fallbackBase = baseUrl?.let { resolveHtmlHttpUrl(it, null) }
    // Parse strings only: this does not fetch URLs or execute scripts.
    val document = Parser.htmlParser().setTrackPosition(trackSourcePositions)
        .parseInput(normalized, fallbackBase.orEmpty())
    val elements = mutableListOf<Element>()
    data class Pending(val node: Node, val depth: Int, val active: Boolean)
    val pending = ArrayDeque<Pending>()
    pending.addLast(Pending(document, 0, true))
    var count = 0
    while (pending.isNotEmpty()) {
        val (node, depth, active) = pending.removeLast()
        // Validate before recursive conversion / CSS matching, including inert nodes.
        require(++count <= limits.maxNodeCount && depth <= limits.maxNestingDepth) {
            "HTML tree limit exceeded"
        }
        val element = node as? Element
        if (active && element != null && node !== document) elements.add(element)
        val childrenActive = active && !(element?.normalName() == "template" &&
            element.tag().namespace() == Parser.NamespaceHtml)
        for (index in node.childNodeSize() - 1 downTo 0) {
            pending.addLast(Pending(node.childNode(index), depth + 1, childrenActive))
        }
    }
    // Only the first active HTML <base href> establishes a base. An invalid first
    // value falls back to the document URL; a later base must not take over.
    val authoredBase = elements.firstOrNull {
        it.normalName() == "base" && it.tag().namespace() == Parser.NamespaceHtml && it.hasAttr("href")
    }?.attr("href")
    val effectiveBase = authoredBase?.let { resolveHtmlHttpUrl(it, fallbackBase) } ?: fallbackBase
    document.setBaseUri(effectiveBase.orEmpty())
    return ParsedHtmlDocument(document, elements, effectiveBase)
}

/** HTTP(S) URL resolution, including protocol-relative, Unicode and query-only references. */
fun resolveHtmlHttpUrl(reference: String, base: String?): String? {
    val raw = reference.trim()
    val url = raw.toHttpUrlOrNull() ?: base?.toHttpUrlOrNull()?.resolve(raw) ?: return null
    if (url.username.isNotEmpty() || url.password.isNotEmpty()) return null
    return url.toString()
}

internal fun Element.htmlAttributes(): Map<String, String> = attributes().associate {
    it.key.lowercase() to it.value
}.filterKeys { !it.startsWith("__") }

internal fun isStylesheetLink(attrs: Map<String, String>): Boolean {
    if ("disabled" in attrs) return false
    val rel = attrs["rel"].orEmpty().split(Regex("[\\t\\n\\u000C\\r ]+"))
    if (rel.none { it.equals("stylesheet", ignoreCase = true) } ||
        rel.any { it.equals("alternate", ignoreCase = true) }) return false
    val type = attrs["type"]?.trim()?.takeIf { it.isNotEmpty() }
    return type == null || type.equals("text/css", ignoreCase = true) ||
        type.startsWith("text/css;", ignoreCase = true)
}
