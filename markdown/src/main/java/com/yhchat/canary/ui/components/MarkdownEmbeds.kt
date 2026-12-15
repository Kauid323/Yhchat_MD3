package com.yhchat.canary.ui.components

import com.yhchat.canary.ui.components.htmltext.htmlFragmentRanges
import org.intellij.markdown.MarkdownElementTypes as E
import org.intellij.markdown.MarkdownTokenTypes as T
import org.intellij.markdown.ast.ASTNode
import org.intellij.markdown.flavours.gfm.GFMFlavourDescriptor
import org.intellij.markdown.flavours.gfm.GFMTokenTypes
import org.intellij.markdown.parser.CancellationToken
import org.intellij.markdown.parser.MarkdownParser

/** Hide Markdown literals without changing offsets. Only htmltext decides what is HTML. */
internal fun embeddedHtmlRanges(source: String, root: ASTNode? = null): List<IntRange> {
    if ('<' !in source || '>' !in source) return emptyList()
    val input = source.toCharArray()
    val pending = ArrayDeque<ASTNode>()
    pending.addLast(root ?: MarkdownParser(GFMFlavourDescriptor(), cancellationToken = CancellationToken.NonCancellable)
        .buildMarkdownTreeFromString(source as CharSequence))
    while (pending.isNotEmpty()) {
        val node = pending.removeLast()
        when (node.type) {
            // A cell is rendered separately. Extracting its HTML here would split the table.
            GFMTokenTypes.CELL, E.CODE_SPAN, E.CODE_FENCE, E.CODE_BLOCK, E.IMAGE, E.INLINE_LINK, E.LINK_DEFINITION,
            E.FULL_REFERENCE_LINK, E.SHORT_REFERENCE_LINK, E.AUTOLINK, T.EMAIL_AUTOLINK ->
                input.fill('x', node.startOffset, node.endOffset)
            else -> node.children.forEach(pending::addLast)
        }
    }
    var escaped = false
    for (index in input.indices) {
        val char = input[index]
        if (char == '\r') input[index] = ' '
        if (escaped && char == '<') input[index] = 'x'
        escaped = char == '\\' && !escaped
    }
    return htmlFragmentRanges(input.concatToString())
}
