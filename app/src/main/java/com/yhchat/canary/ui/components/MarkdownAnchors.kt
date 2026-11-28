package com.yhchat.canary.ui.components

import android.net.Uri
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import com.mikepenz.markdown.compose.components.MarkdownComponent
import com.mikepenz.markdown.compose.components.MarkdownComponentModel
import com.mikepenz.markdown.utils.getUnescapedTextInNode
import org.intellij.markdown.MarkdownTokenTypes
import org.intellij.markdown.ast.findChildOfType
import org.jsoup.parser.Parser
import java.text.Normalizer

/** VuePress / @mdit-vue/shared slugify semantics, with a shared plain-text input for TOC. */
internal fun markdownHeadingPlainText(text: String): String {
    val root = org.intellij.markdown.parser.MarkdownParser(org.intellij.markdown.flavours.gfm.GFMFlavourDescriptor())
        .buildMarkdownTreeFromString(text)
    return buildString {
        fun visit(node: org.intellij.markdown.ast.ASTNode) {
            when (node.type.toString()) {
                "LINK_DESTINATION", "LINK_TITLE", "HTML_TAG", "LINK_LABEL" -> return
                "CODE_SPAN" -> {
                    val raw = text.substring(node.startOffset, node.endOffset)
                    append(raw.trim('`').trim().replace('\n', ' '))
                    return
                }
                "TEXT", "WHITE_SPACE", "ESCAPED_BACKTICKS", "HTML_ENTITY" -> {
                    append(node.getUnescapedTextInNode(text))
                    return
                }
            }
            node.children.forEach(::visit)
        }
        visit(root)
    }.let { Parser.unescapeEntities(it, false).trim() }
}

internal fun markdownHeadingSlug(text: String): String {
    val plain = Normalizer.normalize(text, Normalizer.Form.NFKD)
        .replace(Regex("[\\u0300-\\u036f\\u0000-\\u001f\\u007f-\\u009f]"), "")
        .replace(Regex("""[\s~`!@#$%^&*()\-_+=\[\]{}|\\;:"'“”‘’<>,.?/]+"""), "-")
        .trim('-').lowercase()
    return if (plain.firstOrNull()?.isDigit() == true) "_$plain" else plain
}

internal fun markdownUniqueHeadingSlugs(labels: List<String>): List<String> {
    val used = mutableSetOf<String>()
    return labels.map { label ->
        val base = markdownHeadingSlug(label)
        var slug = base
        var suffix = 1
        while (!used.add(slug)) slug = "$base-${suffix++}"
        slug
    }
}

internal class MarkdownAnchorRegistry(private val source: String) {
    private data class Target(val label: String, val requester: BringIntoViewRequester, val sourceOffset: Int, var coordinates: LayoutCoordinates? = null)
    private val targets = linkedMapOf<Any, Target>()
    fun register(key: Any, label: String, requester: BringIntoViewRequester, content: String, offset: Int) {
        val contentStart = source.indexOf(content)
        targets[key] = Target(label, requester, if (contentStart >= 0) contentStart + offset else Int.MAX_VALUE, targets[key]?.coordinates)
    }
    fun unregister(key: Any) { targets.remove(key) }
    fun position(key: Any, coordinates: LayoutCoordinates) { targets[key]?.coordinates = coordinates }

    suspend fun scrollTo(url: String) {
        // A second # is accepted as a convenience; it is not a heading-level marker in URLs.
        val fragment = Uri.decode(url.dropWhile { it == '#' })
        val ordered = targets.values.filter { it.coordinates?.isAttached == true }
            // Rendered document order also handles identical Markdown chunks: indexOf
            // cannot distinguish multiple occurrences of the same source substring.
            .sortedWith(compareBy<Target> { it.coordinates?.positionInRoot()?.y ?: Float.MAX_VALUE }
                .thenBy { it.sourceOffset })
        val slugs = markdownUniqueHeadingSlugs(ordered.map { it.label })
        val normalized = markdownHeadingSlug(fragment)
        val index = slugs.indexOf(fragment).takeIf { it >= 0 } ?: slugs.indexOf(normalized)
        if (index >= 0) ordered[index].requester.bringIntoView()
    }
}

internal val LocalMarkdownAnchors = compositionLocalOf<MarkdownAnchorRegistry?> { null }

@Composable
internal fun MarkdownAnchorHeading(model: MarkdownComponentModel, delegate: MarkdownComponent) {
    val registry = LocalMarkdownAnchors.current
    if (registry == null) {
        delegate(model)
        return
    }
    val child = model.node.findChildOfType(MarkdownTokenTypes.ATX_CONTENT)
        ?: model.node.findChildOfType(MarkdownTokenTypes.SETEXT_CONTENT)
    val label = markdownHeadingPlainText(child?.let { model.content.substring(it.startOffset, it.endOffset) }.orEmpty())
    val requester = remember { BringIntoViewRequester() }
    val key = remember { Any() }
    DisposableEffect(registry, key, label, model.content, model.node.startOffset) {
        registry.register(key, label, requester, model.content, model.node.startOffset)
        onDispose { registry.unregister(key) }
    }
    Box(Modifier.bringIntoViewRequester(requester).onGloballyPositioned { registry.position(key, it) }) {
        delegate(model)
    }
}
