package com.yhchat.canary.ui.components

import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import com.mikepenz.markdown.compose.components.MarkdownComponent
import com.mikepenz.markdown.compose.components.MarkdownComponentModel
import com.mikepenz.markdown.utils.getUnescapedTextInNode
import org.intellij.markdown.MarkdownElementTypes as E
import org.intellij.markdown.MarkdownTokenTypes as T
import org.intellij.markdown.ast.ASTNode
import org.intellij.markdown.flavours.gfm.GFMFlavourDescriptor
import org.intellij.markdown.parser.CancellationToken
import org.intellij.markdown.parser.MarkdownParser
import org.jsoup.parser.Parser
import java.text.Normalizer
import java.util.Locale

private val headingTypes = setOf(E.ATX_1, E.ATX_2, E.ATX_3, E.ATX_4, E.ATX_5, E.ATX_6, E.SETEXT_1, E.SETEXT_2)
private val headingAttribute = Regex("""\s+\{#([^\s{}]+)\}\s*$""")

/** Compare token identities, never toString(): Markdown tokens print as "Markdown:TEXT". */
internal fun markdownHeadingPlainText(text: String): String {
    val input = text.replace(headingAttribute, "")
    val root = MarkdownParser(GFMFlavourDescriptor(), cancellationToken = CancellationToken.NonCancellable).buildMarkdownTreeFromString(input as CharSequence)
    return buildString {
        fun visit(node: ASTNode) {
            when (node.type) {
                E.LINK_DESTINATION, E.LINK_TITLE, E.LINK_LABEL, E.LINK_DEFINITION, T.HTML_TAG -> return
                E.CODE_SPAN -> {
                    val raw = input.substring(node.startOffset, node.endOffset)
                    val count = raw.takeWhile { it == '`' }.length
                    var code = raw.drop(count).dropLast(count).replace('\n', ' ')
                    if (code.startsWith(' ') && code.endsWith(' ') && code.any { it != ' ' }) code = code.drop(1).dropLast(1)
                    append(code)
                    return
                }
                E.LINK_TEXT -> {
                    // Brackets are syntax children; recurse so linked text retains emphasis/code handling.
                    node.children.forEach { if (it.type != T.LBRACKET && it.type != T.RBRACKET) visit(it) }
                    return
                }
                T.EMPH, T.BACKTICK, T.ATX_HEADER, T.SETEXT_1, T.SETEXT_2 -> return
            }
            if (node.children.isEmpty()) {
                if (node.type == T.EOL || node.type == T.HARD_LINE_BREAK) append(' ')
                else append(node.getUnescapedTextInNode(input))
            } else node.children.forEach(::visit)
        }
        visit(root)
    }.let { Parser.unescapeEntities(it, false).trim() }
}

/** Matches @mdit-vue/shared slugify, including Chinese and the ASCII numeric prefix. */
internal fun markdownHeadingSlug(text: String): String {
    val slug = Normalizer.normalize(text, Normalizer.Form.NFKD)
        .replace(Regex("[\\u0300-\\u036f\\u0000-\\u001f]"), "")
        .replace(Regex("""[\s\p{Z}~`!@#$%^&*()\-_+=\[\]{}|\\;:"'“”‘’<>,.?/]+"""), "-")
        .trim('-').lowercase(Locale.ROOT)
    return if (slug.firstOrNull()?.let { it in '0'..'9' } == true) "_$slug" else slug
}

internal fun markdownUniqueHeadingSlugs(labels: List<String>): List<String> {
    val used = mutableSetOf<String>()
    return labels.map { label ->
        val base = markdownHeadingSlug(label)
        var id = base
        var suffix = 1
        while (!used.add(id)) id = "$base-${suffix++}"
        id
    }
}

internal data class MarkdownHeadingAnchor(
    val startOffset: Int,
    val contentStart: Int,
    val contentEnd: Int,
    val label: String,
    val id: String,
    val explicitId: String?,
    val attributeRange: IntRange?
)

private fun headingContent(node: ASTNode): ASTNode? {
    if (node.type == T.ATX_CONTENT || node.type == T.SETEXT_CONTENT) return node
    return node.children.firstNotNullOfOrNull(::headingContent)
}

/** IDs are assigned from the entire source, including headings that are not composed yet. */
internal fun markdownHeadingIndex(source: String): List<MarkdownHeadingAnchor> {
    val root = MarkdownParser(GFMFlavourDescriptor(), cancellationToken = CancellationToken.NonCancellable).buildMarkdownTreeFromString(source as CharSequence)
    val nodes = mutableListOf<ASTNode>()
    val pending = ArrayDeque<ASTNode>()
    pending.addLast(root)
    while (pending.isNotEmpty()) {
        val node = pending.removeLast()
        if (node.type in headingTypes) nodes.add(node)
        else if (node.type !in setOf(E.CODE_BLOCK, E.CODE_FENCE, E.HTML_BLOCK)) {
            node.children.asReversed().forEach(pending::addLast)
        }
    }
    val used = mutableSetOf<String>()
    return nodes.sortedBy { it.startOffset }.mapNotNull { node ->
        val content = headingContent(node) ?: return@mapNotNull null
        val raw = source.substring(content.startOffset, content.endOffset)
        val attr = headingAttribute.find(raw)
        val explicit = attr?.groupValues?.get(1)
        val label = markdownHeadingPlainText(if (attr == null) raw else raw.substring(0, attr.range.first))
        val base = explicit ?: markdownHeadingSlug(label)
        var id = base
        var suffix = 1
        while (!used.add(id)) id = "$base-${suffix++}"
        MarkdownHeadingAnchor(node.startOffset, content.startOffset, content.endOffset, label, id, explicit,
            attr?.let { (content.startOffset + it.range.first)..(content.startOffset + it.range.last) })
    }
}

/** Host annotator can suppress these suffixes without shifting any AST offsets. */
internal fun markdownHeadingAttributeRanges(source: String): List<IntRange> =
    markdownHeadingIndex(source).mapNotNull { it.attributeRange }

/** Optional precise offset for hosts that split the document into independently rendered chunks. */
internal val LocalMarkdownSourceOffset = compositionLocalOf<Int?> { null }

internal class MarkdownAnchorRegistry(private val source: String) {
    val headings: List<MarkdownHeadingAnchor> = markdownHeadingIndex(source)
    private data class Target(val anchor: MarkdownHeadingAnchor, val candidates: List<Int>, val requester: BringIntoViewRequester, var coordinates: LayoutCoordinates? = null)
    private val targets = linkedMapOf<Any, Target>()
    private val positions = mutableMapOf<Any, LayoutCoordinates>()

    fun register(key: Any, anchor: MarkdownHeadingAnchor, requester: BringIntoViewRequester, content: String, sourceOffset: Int?) {
        val candidates = if (sourceOffset != null) listOf(sourceOffset + anchor.startOffset) else buildList {
            var from = 0
            while (content.isNotEmpty()) {
                val found = source.indexOf(content, from)
                if (found < 0) break
                add(found + anchor.startOffset)
                from = found + 1
            }
        }
        targets[key] = Target(anchor, candidates, requester, positions[key])
    }
    fun unregister(key: Any) { targets.remove(key); positions.remove(key) }
    fun position(key: Any, coordinates: LayoutCoordinates) {
        positions[key] = coordinates
        targets[key]?.coordinates = coordinates
    }

    suspend fun scrollTo(url: String): Boolean {
        val fragment = Uri.decode(url.dropWhile { it == '#' })
        val normalized = markdownHeadingSlug(fragment)
        val desired = headings.firstOrNull { it.id == fragment }
            ?: headings.firstOrNull { it.id == normalized }
            // Compatibility for shortened section links such as #_4-提示容器 when
            // the heading adds a parenthesized English subtitle. Never guess among duplicates.
            ?: headings.filter { heading ->
                heading.explicitId == null && normalized.isNotEmpty() && heading.id.startsWith(normalized) &&
                    heading.id.getOrNull(normalized.length) in listOf('-', '（', '(')
            }.singleOrNull()
        // A layout frame also allows DisposableEffect registration to complete after a state change.
        withFrameNanos { }
        val available = targets.values.filter { it.coordinates?.isAttached == true }
            .sortedBy { it.coordinates!!.positionInRoot().y }
        val claimed = mutableSetOf<Int>()
        val assignments = available.map { target ->
            val match = headings.firstOrNull { it.startOffset in target.candidates && it.startOffset !in claimed }
                ?: headings.firstOrNull { it.label == target.anchor.label && it.explicitId == target.anchor.explicitId && it.startOffset !in claimed }
            if (match != null) claimed.add(match.startOffset)
            target to match
        }
        val target = if (desired != null) assignments.firstOrNull { it.second?.startOffset == desired.startOffset }?.first
        else available.firstOrNull { it.anchor.explicitId == fragment || it.anchor.id == fragment }
        if (target == null) return false
        target.requester.bringIntoView()
        return true
    }
}

internal val LocalMarkdownAnchors = compositionLocalOf<MarkdownAnchorRegistry?> { null }

@Composable
internal fun MarkdownAnchorHeading(model: MarkdownComponentModel, delegate: MarkdownComponent) {
    val registry = LocalMarkdownAnchors.current
    val anchor = remember(model.content, model.node.startOffset) {
        markdownHeadingIndex(model.content).firstOrNull { it.startOffset == model.node.startOffset }
    }
    if (registry == null || anchor == null) { delegate(model); return }
    val requester = remember { BringIntoViewRequester() }
    val key = remember { Any() }
    val sourceOffset = LocalMarkdownSourceOffset.current
    DisposableEffect(registry, key, anchor, model.content, sourceOffset) {
        registry.register(key, anchor, requester, model.content, sourceOffset)
        onDispose { registry.unregister(key) }
    }
    Box(Modifier.bringIntoViewRequester(requester).onGloballyPositioned { registry.position(key, it) }) { delegate(model) }
}
