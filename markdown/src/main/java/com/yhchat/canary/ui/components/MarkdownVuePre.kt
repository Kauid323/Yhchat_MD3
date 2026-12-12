package com.yhchat.canary.ui.components

import org.intellij.markdown.MarkdownElementTypes
import org.intellij.markdown.ast.ASTNode
import org.intellij.markdown.flavours.gfm.GFMFlavourDescriptor
import org.intellij.markdown.parser.CancellationToken
import org.intellij.markdown.parser.MarkdownParser

/** Escape template braces only in prose; v-pre must not rewrite code or link destinations. */
internal fun escapeVuePreExpressions(source: String): String {
    val protected = BooleanArray(source.length)
    val stack = ArrayDeque<ASTNode>()
    stack.addLast(MarkdownParser(GFMFlavourDescriptor(), cancellationToken = CancellationToken.NonCancellable).buildMarkdownTreeFromString(source as CharSequence))
    while (stack.isNotEmpty()) {
        val node = stack.removeLast()
        if (node.type in setOf(MarkdownElementTypes.CODE_SPAN, MarkdownElementTypes.CODE_FENCE,
                MarkdownElementTypes.CODE_BLOCK, MarkdownElementTypes.LINK_DESTINATION) ||
            node.type.toString().removePrefix("Markdown:") in setOf("HTML_TAG", "HTML_BLOCK")) {
            for (index in node.startOffset until node.endOffset) protected[index] = true
        } else node.children.forEach(stack::addLast)
    }
    return buildString {
        var index = 0
        while (index < source.length) {
            if (!protected[index] && source[index] == '\\' && index + 1 < source.length) {
                append(source[index++]); append(source[index++]); continue
            }
            if (!protected[index] && source[index] == '{') append('\\')
            append(source[index++])
        }
    }
}
