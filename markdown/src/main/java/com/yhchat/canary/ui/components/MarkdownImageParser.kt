package com.yhchat.canary.ui.components

import org.intellij.markdown.MarkdownElementTypes
import org.intellij.markdown.ast.ASTNode
import org.intellij.markdown.ast.findChildOfType
import org.intellij.markdown.flavours.gfm.GFMFlavourDescriptor
import org.intellij.markdown.parser.CancellationToken
import org.intellij.markdown.parser.MarkdownParser
import com.mikepenz.markdown.utils.getUnescapedTextInNode
import org.intellij.markdown.flavours.gfm.GFMTokenTypes

internal sealed interface MarkdownEmbed {
    val start: Int
    val end: Int

    data class Image(
        override val start: Int, override val end: Int, val url: String, val alt: String?, val link: String?
    ) : MarkdownEmbed

    data class Quote(override val start: Int, override val end: Int, val body: String) : MarkdownEmbed
}

private val quotePrefix = Regex("(?m)^ {0,3}>[ \\t]?")

/** Keep a rich quote together so extracting an image never strands its '>' in a text run. */
internal fun markdownEmbeds(content: String): List<MarkdownEmbed> {
    val root = MarkdownParser(GFMFlavourDescriptor(), cancellationToken = CancellationToken.NonCancellable).buildMarkdownTreeFromString(content as CharSequence)
    val embeds = mutableListOf<MarkdownEmbed>()
    fun descendant(node: ASTNode, type: org.intellij.markdown.IElementType): ASTNode? {
        if (node.type == type) return node
        return node.children.firstNotNullOfOrNull { descendant(it, type) }
    }
    fun destination(node: ASTNode): String? = (node.findChildOfType(MarkdownElementTypes.LINK_DESTINATION)
        ?: if (node.type == MarkdownElementTypes.IMAGE) descendant(node, MarkdownElementTypes.LINK_DESTINATION) else null)
        ?.getUnescapedTextInNode(content)?.trim()?.removeSurrounding("<", ">")?.takeIf { it.isNotBlank() }
    fun visit(node: ASTNode) {
        // Let the row renderer own images in cells, including linked images and their labels.
        if (node.type == GFMTokenTypes.CELL) return
        if (node.type in setOf(MarkdownElementTypes.CODE_SPAN, MarkdownElementTypes.CODE_BLOCK, MarkdownElementTypes.CODE_FENCE)) return
        if (node.type == MarkdownElementTypes.BLOCK_QUOTE &&
            (descendant(node, GFMTokenTypes.CHECK_BOX) != null || descendant(node, MarkdownElementTypes.IMAGE) != null)
        ) {
            val source = content.substring(node.startOffset, node.endOffset)
            val body = source.replace(quotePrefix, "")
            if (body != source) {
                embeds += MarkdownEmbed.Quote(node.startOffset, node.endOffset, body)
                return
            }
        }
        if (node.type == MarkdownElementTypes.IMAGE) {
            val url = destination(node) ?: return
            val alt = descendant(node, MarkdownElementTypes.LINK_TEXT)?.getUnescapedTextInNode(content)
                ?.removeSurrounding("[", "]")?.takeIf { it.isNotBlank() }
            val parentLink = generateSequence(node.parent) { it.parent }
                .firstOrNull { it.type == MarkdownElementTypes.INLINE_LINK }
            // Only replace a link whose complete label is this image. Mixed text/image
            // labels stay with the Markdown renderer to preserve their original structure.
            val link = parentLink?.takeIf {
                node.startOffset == it.startOffset + 1 && content.getOrNull(node.endOffset) == ']'
            }
            if (parentLink != null && link == null) return
            embeds += MarkdownEmbed.Image(
                link?.startOffset ?: node.startOffset,
                link?.endOffset ?: node.endOffset,
                url, alt, link?.let(::destination)
            )
            return
        }
        node.children.forEach(::visit)
    }
    visit(root)
    return embeds.sortedBy { it.start }
}
