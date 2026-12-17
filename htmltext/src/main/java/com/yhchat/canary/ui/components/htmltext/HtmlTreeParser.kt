package com.yhchat.canary.ui.components.htmltext

import org.jsoup.nodes.DataNode
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode
import org.jsoup.parser.Parser

internal const val DETAILS_OPEN_STYLE_ATTR = "__details_open_style__"
internal const val SVG_STYLES_ATTR = "__svg_styles__"

private data class SelectorPart(
    val tag: String?,
    val ids: Set<String>,
    val directParent: Boolean = false,
    val classes: Set<String>,
    val attrPresence: Set<String>,
    val attrEquals: Map<String, String>,
    val pseudoClasses: List<String>,
    val alternatives: List<SelectorAlternatives> = emptyList(),
    val has: List<List<RelativeSelector>> = emptyList()
)

private data class SelectorAlternatives(val parts: List<SelectorPart>, val zeroSpecificity: Boolean, val negated: Boolean = false)
private data class RelativeSelector(val part: SelectorPart, val childOnly: Boolean)
private data class CssSpecificity(val ids: Int = 0, val classes: Int = 0, val tags: Int = 0) : Comparable<CssSpecificity> {
    override fun compareTo(other: CssSpecificity): Int = compareValuesBy(this, other, { it.ids }, { it.classes }, { it.tags })
    operator fun plus(other: CssSpecificity) = CssSpecificity(ids + other.ids, classes + other.classes, tags + other.tags)
}
private fun SelectorPart.specificity(): CssSpecificity = alternatives.fold(
    CssSpecificity(ids.size, classes.size + attrPresence.size + pseudoClasses.size, if (tag == null) 0 else 1)
) { total, group -> total + if (group.zeroSpecificity) CssSpecificity() else group.parts.maxOf { it.specificity() } }
    .let { base -> has.fold(base) { total, group -> total + group.maxOf { it.part.specificity() } } }

private data class CssRule(
    val selectorRaw: String,
    val parts: List<SelectorPart>,
    val declaration: String,
    val layer: List<Int>,
    val important: Boolean,
    val scopeRoots: List<SelectorPart>? = null,
    val pseudoElement: String? = null,
    val specificity: CssSpecificity = parts.fold(CssSpecificity(tags = if (pseudoElement == null) 0 else 1)) { total, part -> total + part.specificity() }
)

private data class NodeContext(
    val tag: String,
    val attrs: Map<String, String>,
    val isRoot: Boolean,
    val elementIndex: Int,
    val siblingCount: Int,
    val isEmpty: Boolean,
    val element: Element,
    val hasCache: MutableMap<List<RelativeSelector>, Boolean> = mutableMapOf()
)

private fun Element.selectorContext(attrs: Map<String, String>): NodeContext = NodeContext(
    tag = normalName(),
    attrs = attrs,
    isRoot = parent() is org.jsoup.nodes.Document,
    elementIndex = elementSiblingIndex(),
    siblingCount = parent()?.childrenSize() ?: 1,
    // CSS :empty ignores comments, but even whitespace text prevents a match.
    element = this,
    isEmpty = childNodes().none { child ->
        child is Element || (child is TextNode && child.wholeText.isNotEmpty()) ||
            (child is DataNode && child.wholeData.isNotEmpty())
    }
)

private fun String.nativeDeclarations(): Map<String, String> = readCssDeclarations(this).associate { (name, value) ->
    name to if (cssDeclarationImportant(value)) value.substringBeforeLast('!').trimEnd() else value
}

private val supportedPseudoElement = Regex("::(?:first-letter|before|after)$", RegexOption.IGNORE_CASE)
private val supportedStructuralPseudos = setOf("root", "scope", "first-child", "last-child", "only-child", "empty")
private val cssPseudoRegex = Regex(":([\\w-]+)")

private val cssAttrRegex = Regex("""\[\s*([\w-]+)\s*(?:=\s*(?:"([^"]*)"|'([^']*)'|([^\s\]]+))\s*)?\]""")

internal fun parseHtmlTree(
    html: String,
    externalStylesheets: Map<String, String> = emptyMap(),
    darkTheme: Boolean = false,
    viewportWidthDp: Float? = null,
    viewportHeightDp: Float? = null,
    limits: HtmlParseLimits = HtmlParseLimits.Message,
    baseUrl: String? = null
): HtmlNode.Element {
    val source = parseNativeHtmlDocument(html, limits, baseUrl)
    val stylesheets = extractStyleBlocks(source, externalStylesheets)
    val cssRules = parseCssRules(stylesheets, darkTheme, viewportWidthDp)
        .groupBy { it.pseudoElement }
    val elementRules = cssRules[null].orEmpty()

    fun convert(node: Node, ancestors: List<NodeContext>, inheritedVariables: Map<String, String>, inheritedFontSize: Float, rootFontSize: Float): HtmlNode? = when (node) {
        is TextNode -> HtmlNode.Text(node.wholeText)
        is DataNode -> HtmlNode.Text(node.wholeData)
        is Element -> {
            val tag = node.normalName()
            val attrs = node.htmlAttributes().toMutableMap()
            val context = node.selectorContext(attrs.toMap())
            // Selector matching sees authored attributes; URL resolution only changes render data.
            for (attribute in listOf("src", "href", "poster", "data", "action", "xlink:href")) {
                val value = attrs[attribute] ?: continue
                if (value.startsWith('#') && node.tag().namespace() == Parser.NamespaceSvg) continue
                resolveHtmlHttpUrl(value, source.baseUrl)?.let { attrs[attribute] = it }
            }
            attrs["srcset"]?.let { attrs["srcset"] = rebaseHtmlSrcset(it, source.baseUrl) }
            val declarations = resolveMatchedDeclarations(context, ancestors, elementRules)
            val inlineStyle = rebaseCssUrls(attrs["style"].orEmpty(), source.baseUrl)
            val rawStyle = buildRawStyle(declarations, inlineStyle)
            val computed = resolveCssVariables(rawStyle, inheritedVariables)
            // Shiki exports theme tokens as custom properties rather than CSS color declarations.
            // Apply them as a fallback, so authored color/background declarations still win.
            val shikiTheme = if (darkTheme) "dark" else "light"
            val ownProperties = readCssDeclarations(rawStyle).map { it.first }.toSet()
            val shikiDefaults = buildString {
                if ("--shiki-$shikiTheme" in ownProperties) computed.variables["--shiki-$shikiTheme"]?.let { append("color:$it;") }
                if ("--shiki-$shikiTheme-bg" in ownProperties) computed.variables["--shiki-$shikiTheme-bg"]?.let { append("background-color:$it;") }
                if ("--shiki-$shikiTheme-font-style" in ownProperties) computed.variables["--shiki-$shikiTheme-font-style"]?.let { append("font-style:$it;") }
            }
            val effectiveDeclarations = shikiDefaults + computed.declarations
            if (node.tag().namespace() == Parser.NamespaceSvg) {
                attrs[SVG_STYLES_ATTR] = effectiveDeclarations
            }
            fun pseudoDeclarations(name: String): String {
                val matches = resolveMatchedDeclarations(context, ancestors, cssRules[name].orEmpty())
                return if (matches.isEmpty()) "" else resolveCssVariables(matches.joinToString(";"), computed.variables).declarations
            }
            fun generatedNode(name: String): HtmlNode.Element? {
                val declarations = pseudoDeclarations(name)
                val content = declarations.nativeDeclarations()["content"] ?: return null
                val quotes = content.firstOrNull()?.takeIf { it == '\'' || it == '"' } ?: return null
                if (content.length < 2 || content.last() != quotes) return null
                val value = content.substring(1, content.lastIndex)
                if (quotes in value || '\\' in value || value.length > 1024) return null
                return HtmlNode.Element("span", CssParser.parseStyle(declarations, darkTheme, viewportWidthDp, viewportHeightDp, inheritedFontSize, rootFontSize), children = mutableListOf(HtmlNode.Text(value)), cssDeclarations = computed.variables + declarations.nativeDeclarations())
            }
            resolveDetailsOpenDeclaration(tag, elementRules).takeIf { it.isNotBlank() }?.let {
                attrs[DETAILS_OPEN_STYLE_ATTR] = it
            }
            val result = HtmlNode.Element(
                tag = tag,
                style = CssParser.parseStyle(effectiveDeclarations, darkTheme, viewportWidthDp, viewportHeightDp, inheritedFontSize, rootFontSize),
                attrs = attrs.toMap(),
                cssDeclarations = computed.variables + effectiveDeclarations.nativeDeclarations(),
                firstLetterDeclarations = pseudoDeclarations("first-letter").nativeDeclarations()
            )
            // Keep metadata elements for selector ancestry, but never expose their source as text.
            val inert = tag == "script" || tag == "style" ||
                (tag == "template" && node.tag().namespace() == Parser.NamespaceHtml)
            if (!inert) {
                val childAncestors = ancestors + context
                val canGenerate = node.tag().namespace() == Parser.NamespaceHtml && tag !in setOf("input", "img", "textarea", "video", "audio", "iframe", "br", "hr")
                if (canGenerate) generatedNode("before")?.let(result.children::add)
                node.childNodes().forEach { child ->
                    convert(child, childAncestors, computed.variables, result.style.fontSize?.value ?: inheritedFontSize,
                        if (tag == "html") result.style.fontSize?.value ?: rootFontSize else rootFontSize)?.let(result.children::add)
                }
                if (canGenerate) generatedNode("after")?.let(result.children::add)
            }
            result
        }
        else -> null // Comments, doctypes and processing instructions are not rendered.
    }

    val root = HtmlNode.Element(tag = "#root", keyframes = readHtmlCssKeyframes(stylesheets, darkTheme, viewportWidthDp))
    source.document.childNodes().forEach { node ->
        convert(node, emptyList(), emptyMap(), 16f, 16f)?.let(root.children::add)
    }
    return root
}

/** Rebase the same bounded w/x candidate subset consumed by the native image adapter. */
private fun rebaseHtmlSrcset(srcset: String, baseUrl: String?): String {
    if (baseUrl == null || srcset.length > 65_536) return srcset
    if (srcset.trimStart().startsWith("data:image/svg+xml,", true) &&
        srcset.trimEnd().endsWith("</svg>", true)) return srcset
    val candidates = mutableListOf<String>()
    var index = 0
    while (index < srcset.length && candidates.size < 64) {
        while (index < srcset.length && (srcset[index].isWhitespace() || srcset[index] == ',')) index++
        val start = index
        val data = srcset.startsWith("data:", index, true)
        while (index < srcset.length && !srcset[index].isWhitespace() && (data || srcset[index] != ',')) index++
        val token = srcset.substring(start, index)
        val raw = token.trimEnd(',')
        if (raw.isEmpty()) continue
        val resolved = resolveHtmlHttpUrl(raw, baseUrl) ?: raw
        if (token.endsWith(',') || srcset.getOrNull(index) == ',') {
            candidates.add(resolved)
            if (srcset.getOrNull(index) == ',') index++
            continue
        }
        while (index < srcset.length && srcset[index].isWhitespace()) index++
        val descriptorStart = index
        while (index < srcset.length && srcset[index] != ',') index++
        val descriptor = srcset.substring(descriptorStart, index).trim()
        candidates.add(resolved + if (descriptor.isEmpty()) "" else " $descriptor")
        if (srcset.getOrNull(index) == ',') index++
    }
    return candidates.joinToString(", ")
}

/** Match styles only after HTML5 tree repair; template contents do not style the document. */
private fun extractStyleBlocks(
    source: ParsedHtmlDocument,
    externalStylesheets: Map<String, String>
): List<String> = buildList {
    var styleIndex = 0
    source.activeElements.forEach { element ->
        when (element.normalName()) {
            "style" -> {
                val key = inlineStylesheetKey(styleIndex++)
                val type = element.attr("type").trim()
                if (type.isEmpty() || type.equals("text/css", ignoreCase = true)) {
                    val css = externalStylesheets[key]
                        ?: rebaseCssUrls(element.stylesheetText(), source.baseUrl)
                    if (css.isNotBlank()) add(wrapStylesheetMedia(css, element.attr("media")))
                }
            }
            "link" -> if (element.tag().namespace() == Parser.NamespaceHtml &&
                isStylesheetLink(element.htmlAttributes())) {
                externalStylesheets[element.attr("href")]?.takeIf { it.isNotBlank() }?.let {
                    add(wrapStylesheetMedia(it, element.attr("media")))
                }
            }
        }
    }
}

private fun wrapStylesheetMedia(css: String, media: String): String = when {
    media.isBlank() -> css
    // Do not let an HTML attribute escape the synthetic conditional block.
    media.any { it in "{};\\\"'" } -> ""
    else -> "@media $media {$css}"
}

private fun parseCssRules(styleBlocks: List<String>, darkTheme: Boolean, viewportWidthDp: Float?): List<CssRule> {
    val rules = mutableListOf<CssRule>()
    readCssStylesheets(styleBlocks, darkTheme, viewportWidthDp).forEach ruleLoop@ { rule ->
            val scopeRoots = rule.scope?.let { scope ->
                splitCssTopLevel(scope, ',').take(32).map { root ->
                    val escaped = maskCssSelectorEscapes(root.trim()) ?: return@ruleLoop
                    val token = tokenizeCssSelector(escaped.text).singleOrNull() ?: return@ruleLoop
                    parseSelectorPart(token)?.restore(escaped) ?: return@ruleLoop
                }.takeIf { it.isNotEmpty() } ?: return@ruleLoop
            }
            val selectorGroup = rule.selector
            val declaration = rule.declarations.trim()
            if (selectorGroup.isBlank() || declaration.isBlank()) return@ruleLoop

            splitCssTopLevel(selectorGroup, ',').take(256).forEach selectorLoop@ { rawSelector ->
                val normalizedSelector = rawSelector.trim()
                if (normalizedSelector.isBlank() || normalizedSelector.length > 4096 || rules.size >= 8192) return@selectorLoop

                val escaped = maskCssSelectorEscapes(normalizedSelector) ?: return@selectorLoop
                val pseudo = supportedPseudoElement.find(escaped.text)?.value?.drop(2)?.lowercase()
                val elementSelector = if (pseudo == null) escaped.text else escaped.text.dropLast(pseudo.length + 2).ifBlank { "*" }
                val selectorTokens = tokenizeCssSelector(elementSelector)
                val parts = mutableListOf<SelectorPart>()
                var directParent = false
                var valid = true
                for (token in selectorTokens) {
                    if (token == ">") {
                        if (parts.isEmpty() || directParent) { valid = false; break }
                        directParent = true
                    } else {
                        val part = parseSelectorPart(token)
                        if (part == null) { valid = false; break }
                        parts.add(part.restore(escaped).copy(directParent = directParent))
                        directParent = false
                    }
                }
                if (!valid || directParent || parts.isEmpty() || parts.size > 40) return@selectorLoop
                // Normal and important declarations have opposite layer ordering. Keep
                // their source order internally; inline styles are appended after both.
                readCssDeclarations(declaration).take(4096).groupBy { cssDeclarationImportant(it.second) }.forEach { (important, declarations) ->
                    rules.add(CssRule(
                        selectorRaw = normalizedSelector.lowercase(),
                        parts = parts,
                        declaration = declarations.joinToString(";") { (name, value) -> "$name:$value" },
                        layer = rule.layer,
                        important = important,
                        scopeRoots = scopeRoots,
                        pseudoElement = pseudo
                    ))
                }
            }
    }
    return rules
}

private fun parseSelectorPart(rawPart: String, nesting: Int = 0): SelectorPart? {
    if (nesting > 4) return null
    val alternatives = mutableListOf<SelectorAlternatives>()
    val has = mutableListOf<List<RelativeSelector>>()
    val base = StringBuilder()
    var cursor = 0
    var quote: Char? = null
    var square = 0
    while (cursor < rawPart.length) {
        val char = rawPart[cursor]
        if (char == '\\') return null // Escaped selector identifiers are outside this subset.
        if (quote != null) {
            base.append(char)
            if (char == quote) quote = null
            cursor++
            continue
        }
        if (char == '\'' || char == '"') { quote = char; base.append(char); cursor++; continue }
        if (char == '[') square++ else if (char == ']') square--
        val name = if (square == 0 && char == ':') Regex(":(where|is|not|has)\\(", RegexOption.IGNORE_CASE).find(rawPart, cursor)
            ?.takeIf { it.range.first == cursor } else null
        if (name == null) { base.append(char); cursor++; continue }
        val bodyStart = name.range.last + 1
        var end = bodyStart
        var depth = 1
        var innerQuote: Char? = null
        while (end < rawPart.length && depth > 0) {
            val c = rawPart[end]
            if (c == '\\') { end += 2; continue }
            if (innerQuote != null) { if (c == innerQuote) innerQuote = null }
            else if (c == '\'' || c == '"') innerQuote = c
            else if (c == '(') depth++ else if (c == ')') depth--
            if (depth > 0) end++
        }
        if (depth != 0 || end >= rawPart.length) return null
        val options = splitCssTopLevel(rawPart.substring(bodyStart, end), ',')
        if (options.size > 64) return null
        if (name.groupValues[1].equals("has", true)) {
            // A supported relative selector is one compound descendant or direct child.
            // Reject sibling/complex/nested :has selectors instead of widening their match.
            val relatives = options.map { option ->
                val text = option.trim()
                val childOnly = text.startsWith('>')
                val tokens = tokenizeCssSelector(if (childOnly) text.drop(1).trimStart() else text)
                if (tokens.size != 1 || text.contains(":has(", true)) return null
                val part = parseSelectorPart(tokens[0], nesting + 1) ?: return null
                RelativeSelector(part, childOnly)
            }
            if (relatives.isEmpty()) return null
            has.add(relatives)
            cursor = end + 1
            continue
        }
        // Compound-selector arguments only. Do not guess a result/specificity for
        // unsupported complex branches, pseudo-elements, :has(), :not(), etc.
        val zeroSpecificity = name.groupValues[1].equals("where", true)
        val parsed = options.mapNotNull { option ->
            val tokens = tokenizeCssSelector(option.trim())
            val part = if (tokens.size == 1) parseSelectorPart(tokens[0], nesting + 1) else null
            // :where() is a forgiving selector list and always zero specificity;
            // omitted pseudo-element branches cannot match our element-only tree.
            if (part == null && !zeroSpecificity) return null
            part
        }
        if (parsed.isEmpty()) return null
        alternatives.add(SelectorAlternatives(parsed, zeroSpecificity, name.groupValues[1].equals("not", true)))
        cursor = end + 1
    }
    val basic = base.toString()
    val attrPresence = linkedSetOf<String>()
    val attrEquals = linkedMapOf<String, String>()
    cssAttrRegex.findAll(basic).forEach { match ->
        val key = match.groupValues[1].trim().lowercase()
        attrPresence.add(key)
        if (match.value.contains('=')) {
            attrEquals[key] = match.groups[2]?.value ?: match.groups[3]?.value ?: match.groupValues[4]
        }
    }
    val withoutAttrs = basic.replace(cssAttrRegex, "")
    val pseudos = cssPseudoRegex.findAll(withoutAttrs).map { it.groupValues[1].lowercase() }.toList()
    if (pseudos.any { it !in supportedStructuralPseudos }) return null
    val simple = withoutAttrs.replace(cssPseudoRegex, "")
    // Reject unsupported functional pseudo-classes and combinators, rather than broadening a rule.
    if (!simple.matches(Regex("(?:[A-Za-z][\\w-]*|\\*)?(?:[.#][\\w-]+)*"))) return null
    val tag = Regex("^[A-Za-z][\\w-]*").find(simple)?.value?.lowercase()
    val classes = Regex("\\.([\\w-]+)").findAll(simple).map { it.groupValues[1] }.toSet()
    val ids = Regex("#([\\w-]+)").findAll(simple).map { it.groupValues[1] }.toSet()
    if (simple.isEmpty() && attrPresence.isEmpty() && pseudos.isEmpty() && alternatives.isEmpty() && has.isEmpty()) return null
    return SelectorPart(
        tag = tag, ids = ids, classes = classes, attrPresence = attrPresence,
        attrEquals = attrEquals, pseudoClasses = pseudos, alternatives = alternatives, has = has
    )
}

private fun SelectorPart.restore(escapes: CssSelectorEscapes): SelectorPart = copy(
    tag = tag?.let(escapes::restore),
    ids = ids.map(escapes::restore).toSet(),
    classes = classes.map(escapes::restore).toSet(),
    attrPresence = attrPresence.map(escapes::restore).toSet(),
    attrEquals = attrEquals.entries.associate { escapes.restore(it.key) to escapes.restore(it.value) },
    alternatives = alternatives.map { group -> group.copy(parts = group.parts.map { it.restore(escapes) }) },
    has = has.map { group -> group.map { it.copy(part = it.part.restore(escapes)) } }
)
private val cssRuleCascadeOrder = Comparator<CssRule> { left, right ->
    val importance = left.important.compareTo(right.important)
    if (importance != 0) importance else {
        val layer = compareCssLayers(left.layer, right.layer, left.important)
        if (layer != 0) layer else left.specificity.compareTo(right.specificity)
    }
}

private fun resolveMatchedDeclarations(
    current: NodeContext,
    ancestors: List<NodeContext>,
    rules: List<CssRule>
): List<String> {
    val ancestorChain = ancestors.filter { it.tag != "#root" }
    val chain = ancestorChain + current
    return rules.mapNotNull { rule ->
        val roots = rule.scopeRoots
        if (roots == null) {
            if (rule.matches(ancestorChain, current)) rule to Int.MAX_VALUE else null
        } else {
            val rootIndex = chain.indices.reversed().firstOrNull { index ->
                roots.any { it.matches(chain[index]) } &&
                    rule.matches(ancestorChain.drop(index), current, chain[index])
            }
            rootIndex?.let { rule to (chain.lastIndex - it) }
        }
    }.sortedWith { left, right ->
        cssRuleCascadeOrder.compare(left.first, right.first).takeIf { it != 0 }
            ?: right.second.compareTo(left.second)
    }.map { it.first.declaration }
}

private fun CssRule.matches(ancestors: List<NodeContext>, current: NodeContext, scope: NodeContext? = null): Boolean {
    if (parts.isEmpty()) return false
    if (!parts.last().matches(current, scope)) return false
    // Backtrack through ancestor candidates: a nearer matching descendant may fail a
    // preceding direct-parent constraint while a farther one satisfies the whole selector.
    val memo = mutableMapOf<Pair<Int, Int>, Boolean>()
    fun matchPrevious(partIndex: Int, ancestorIndex: Int): Boolean {
        if (partIndex < 0) return true
        if (ancestorIndex < 0) return false
        return memo.getOrPut(partIndex to ancestorIndex) {
            if (parts[partIndex + 1].directParent) {
                parts[partIndex].matches(ancestors[ancestorIndex], scope) && matchPrevious(partIndex - 1, ancestorIndex - 1)
            } else {
                (ancestorIndex downTo 0).any { index ->
                    parts[partIndex].matches(ancestors[index], scope) && matchPrevious(partIndex - 1, index - 1)
                }
            }
        }
    }
    return matchPrevious(parts.lastIndex - 1, ancestors.lastIndex)
}
private fun SelectorPart.matches(node: NodeContext, scope: NodeContext? = null): Boolean {
    if (alternatives.any { group -> group.parts.any { it.matches(node, scope) } == group.negated }) return false
    if (tag != null && tag != node.tag.lowercase()) return false
    if (ids.any { it != node.attrs["id"] }) return false
    if (!pseudoClasses.all { pseudo ->
        when (pseudo) {
            "root" -> node.isRoot
            "scope" -> node === scope
            "first-child" -> node.elementIndex == 0
            "last-child" -> node.elementIndex == node.siblingCount - 1
            "only-child" -> node.siblingCount == 1
            "empty" -> node.isEmpty
            else -> false
        }
    }) return false

    val nodeAttrs = node.attrs.mapKeys { it.key.lowercase() }
    if (attrPresence.any { !nodeAttrs.containsKey(it) }) return false
    if (attrEquals.any { (key, value) -> nodeAttrs[key] != value }) return false

    if (classes.isNotEmpty()) {
        val nodeClasses = nodeAttrs["class"]
            .orEmpty()
            .split(Regex("\\s+"))
            .filter { it.isNotBlank() }
            .toSet()
        if (!classes.all { it in nodeClasses }) return false
    }
    if (has.any { group -> !node.hasCache.getOrPut(group) {
        group.any { relative ->
            val pending = ArrayDeque<Element>()
            node.element.children().forEach(pending::addLast)
            var found = false
            while (pending.isNotEmpty() && !found) {
                val candidate = pending.removeFirst()
                found = relative.part.matches(candidate.selectorContext(candidate.htmlAttributes()), node)
                if (!relative.childOnly) candidate.children().forEach(pending::addLast)
            }
            found
        }
    } }) return false
    return true
}

private fun buildRawStyle(declarations: List<String>, inlineStyle: String): String = buildString {
    declarations.forEach { declaration ->
        val normalized = declaration.trim().removeSuffix(";")
        if (normalized.isNotBlank()) {
            append(normalized)
            append(';')
        }
    }
    val normalizedInline = inlineStyle.trim().removeSuffix(";")
    if (normalizedInline.isNotBlank()) {
        append(normalizedInline)
        append(';')
    }
}

private fun resolveDetailsOpenDeclaration(tag: String, rules: List<CssRule>): String {
    if (tag != "details") return ""
    return rules
        .asSequence()
        .filter { it.selectorRaw == "details[open]" }
        .sortedWith(cssRuleCascadeOrder)
        .map { it.declaration.trim().removeSuffix(";") }
        .filter { it.isNotBlank() }
        .joinToString(";")
}

/**
 * 单条 HTML 消息交给高级渲染器处理的最大长度。超过后降级为纯文本，
 * 避免解析/渲染体量过大的 HTML 导致内存溢出（OOM）或栈溢出。
 */
const val MAX_HTML_INPUT_LENGTH = 60_000

/** 高级渲染器允许渲染的最大节点数。 */
internal const val MAX_HTML_NODE_COUNT = 1_500

/** 高级渲染器允许的最大嵌套深度，避免深层嵌套导致栈溢出。 */
internal const val MAX_HTML_NESTING_DEPTH = 40

/** 降级展示时最多保留的纯文本字符数。 */
internal const val HTML_PLAIN_TEXT_LIMIT = 4_000

private val htmlHorizontalSpaceRegex = Regex("[\\t\\u000B\\f\\r ]+")
private val htmlBlankLineRegex = Regex("\\n{2,}")

/**
 * 在索引 [maxChars] 处截断字符串，但不会把一个代理对（surrogate pair）从中间切开。
 */
fun truncateAtSafeBoundary(text: String, maxChars: Int): String {
    if (maxChars <= 0) return ""
    if (text.length <= maxChars) return text
    var end = maxChars
    if (text[end].isLowSurrogate()) end -= 1
    return text.substring(0, end)
}

/** Bounded, iterative text fallback, independent of the render-tree depth/node limits. */
fun htmlToPlainText(html: String, maxRawChars: Int = MAX_HTML_INPUT_LENGTH): String {
    if (html.isEmpty() || maxRawChars <= 0) return ""
    val raw = truncateAtSafeBoundary(html, maxRawChars.coerceAtMost(MAX_HTML_INPUT_LENGTH))
    val document = Parser.htmlParser().parseInput(raw, "")
    data class PendingText(val node: Node, val closing: Boolean = false)
    val pending = ArrayDeque<PendingText>()
    pending.addLast(PendingText(document))
    val text = StringBuilder()
    while (pending.isNotEmpty()) {
        val (node, closing) = pending.removeLast()
        if (closing) {
            text.append('\n')
            continue
        }
        when (node) {
            is TextNode -> text.append(node.wholeText)
            is Element -> {
                val tag = node.normalName()
                if (tag in setOf("head", "script", "style", "template") || node.hasAttr("hidden")) continue
                if (tag == "br") {
                    text.append('\n')
                    continue
                }
                if (tag == "img") text.append(node.attr("alt"))
                val block = isBlockTag(tag)
                if (block) {
                    text.append('\n')
                    pending.addLast(PendingText(node, closing = true))
                }
                for (index in node.childNodeSize() - 1 downTo 0) {
                    pending.addLast(PendingText(node.childNode(index)))
                }
            }
        }
    }
    return text.toString()
        .replace(htmlHorizontalSpaceRegex, " ")
        .replace(htmlBlankLineRegex, "\n")
        .trim()
}

/**
 * 判断节点树是否过于复杂（节点过多或嵌套过深）。
 *
 * 使用显式栈遍历，避免递归本身造成栈溢出。
 */
internal fun isHtmlTreeTooComplex(root: HtmlNode.Element, limits: HtmlParseLimits = HtmlParseLimits.Message): Boolean {
    val stack = ArrayDeque<Pair<HtmlNode.Element, Int>>()
    stack.addLast(root to 0)
    var nodeCount = 0
    while (stack.isNotEmpty()) {
        val (node, depth) = stack.removeLast()
        nodeCount++
        if (nodeCount > limits.maxNodeCount || depth > limits.maxNestingDepth) return true
        node.children.forEach { child ->
            if (child is HtmlNode.Element) stack.addLast(child to depth + 1)
        }
    }
    return false
}

internal fun normalizeHtmlText(text: String, whiteSpace: String?): String {
    val normalized = text.replace("\r\n", "\n").replace('\r', '\n')
    return when (whiteSpace?.lowercase()) {
        "pre", "pre-wrap", "break-spaces" -> normalized
        "pre-line" -> normalized.replace(Regex("[\\t\\u000B\\f ]+"), " ")
        else -> normalized.replace(Regex("[\\t\\n\\u000B\\f ]+"), " ")
    }
}
internal fun String.hasRenderableHtmlText(): Boolean {
    return any { char -> char == '\u00A0' || char == '\n' || !char.isWhitespace() }
}

internal fun positiveInt(value: String?, fallback: Int = 1): Int {
    val parsed = value?.trim()?.toIntOrNull()
    return if (parsed != null && parsed > 0) parsed else fallback
}
