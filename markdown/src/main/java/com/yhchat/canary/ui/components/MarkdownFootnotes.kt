package com.yhchat.canary.ui.components

import org.intellij.markdown.MarkdownElementTypes as E
import org.intellij.markdown.MarkdownTokenTypes as T
import org.intellij.markdown.ast.ASTNode
import org.intellij.markdown.flavours.gfm.GFMFlavourDescriptor
import org.intellij.markdown.parser.CancellationToken
import org.intellij.markdown.parser.MarkdownParser
import java.util.concurrent.ConcurrentHashMap

private const val FOOTNOTE_INPUT_LIMIT = 256 * 1024
private const val FOOTNOTE_COUNT_LIMIT = 256
private val footnoteDefinition = Regex("^ {0,3}\\[\\^([^\\]\\s]+)](?:：|:)[ \\t]*(.*)$")
private val footnoteMarker = Regex("""\[([1-9][0-9]{0,2})]\(footnote://([a-z0-9_-]+)\)""")

private val footnotePopupContents = ConcurrentHashMap<String, String>()

/** Recognize only the exact links emitted by the normalizer, never ordinary numeric links. */
internal fun markdownFootnoteNumber(source: String, node: ASTNode): String? {
    if (node.type != E.INLINE_LINK) return null
    return footnoteMarker.matchEntire(source.substring(node.startOffset, node.endOffset))?.groupValues?.get(1)
}

internal fun markdownFootnotePopup(url: String): Pair<String, String>? {
    val key = url.removePrefix("footnote://").takeIf { it != url && it.isNotBlank() } ?: return null
    val number = key.substringBefore('_').removePrefix("n").takeIf { it.isNotBlank() } ?: return null
    return number to (footnotePopupContents[key] ?: return null)
}

private fun registerFootnotePopup(number: Int, content: String): String {
    val key = "n${number}_${content.hashCode().toUInt().toString(36)}"
    footnotePopupContents.putIfAbsent(key, content)
    return key
}

/** Static @mdit/plugin-footnote-compatible references, without interpreting JavaScript. */
internal fun normalizeMarkdownFootnotes(source: String): String {
    if (source.length > FOOTNOTE_INPUT_LIMIT || ("[^" !in source && "^[" !in source)) return source
    val normalized = source.replace("\r\n", "\n").replace('\r', '\n')
    val lines = normalized.split('\n')
    val protectedOffsets = footnoteProtectedOffsets(normalized, protectLinks = false)
    val definitions = linkedMapOf<String, String>()
    val body = mutableListOf<String>()
    var lineIndex = 0
    var offset = 0
    while (lineIndex < lines.size) {
        val line = lines[lineIndex]
        val first = offset + line.indexOfFirst { !it.isWhitespace() }.coerceAtLeast(0)
        val match = if (first < protectedOffsets.size && !protectedOffsets[first]) footnoteDefinition.matchEntire(line) else null
        if (match == null) {
            body.add(line)
            offset += line.length + 1
            lineIndex++
            continue
        }
        if (definitions.size >= FOOTNOTE_COUNT_LIMIT) return source
        val content = mutableListOf(match.groupValues[2])
        offset += line.length + 1
        lineIndex++
        while (lineIndex < lines.size) {
            val next = lines[lineIndex]
            if (footnoteDefinition.matches(next)) break
            if (next.startsWith("  ") || next.startsWith('\t')) {
                content.add(when {
                    next.startsWith('\t') -> next.drop(1)
                    next.startsWith("    ") -> next.drop(4)
                    else -> next.drop(2)
                })
            } else if (next.isBlank()) {
                var ahead = lineIndex + 1
                while (ahead < lines.size && lines[ahead].isBlank()) ahead++
                val continuation = lines.getOrNull(ahead)
                if (continuation == null || footnoteDefinition.matches(continuation) ||
                    !(continuation.startsWith("  ") || continuation.startsWith('\t'))) break
                while (lineIndex < ahead) {
                    content.add("")
                    offset += lines[lineIndex++].length + 1
                }
                continue
            } else break
            offset += next.length + 1
            lineIndex++
        }
        // First definition wins, matching reference-link style duplicate handling.
        val id = match.groupValues[1]
        if (id !in definitions) definitions[id] = content.joinToString("\n")
        body.add("")
    }
    data class Note(val number: Int, val content: String)
    val notes = mutableListOf<Note>()
    val numbers = mutableMapOf<String, Int>()
    val input = body.joinToString("\n")
    val opaque = footnoteProtectedOffsets(input, protectLinks = true)
    val result = StringBuilder(input.length)
    var index = 0
    while (index < input.length) {
        if (opaque[index]) { result.append(input[index++]); continue }
        if (input[index] == '\\' && index + 1 < input.length) {
            result.append(input, index, index + 2)
            index += 2
            continue
        }
        if (input.startsWith("[^", index)) {
            val end = (index + 2 until minOf(input.length, index + 258)).firstOrNull { input[it] == ']' } ?: -1
            if (end >= 0 && end - index <= 256 && (index..end).none { opaque[it] }) {
                val id = input.substring(index + 2, end)
                val definition = definitions[id]
                if (definition != null) {
                    val number = numbers[id] ?: (notes.size + 1).also {
                        if (notes.size < FOOTNOTE_COUNT_LIMIT) { numbers[id] = it; notes.add(Note(it, definition)) }
                    }
                    if (id in numbers) {
                        val popupKey = registerFootnotePopup(number, definition)
                        result.append("[$number](footnote://$popupKey)")
                        index = end + 1
                        continue
                    }
                }
            }
        } else if (input.startsWith("^[", index) && notes.size < FOOTNOTE_COUNT_LIMIT) {
            var end = index + 2
            var depth = 1
            while (end < input.length && end - index <= 16 * 1024 && input[end] != '\n') {
                if (input[end] == '\\') { end += 2; continue }
                if (!opaque[end]) {
                    if (input[end] == '[') depth++
                    if (input[end] == ']' && --depth == 0) break
                }
                end++
            }
            if (end < input.length && depth == 0) {
                val number = notes.size + 1
                notes.add(Note(number, input.substring(index + 2, end)))
                val popupKey = registerFootnotePopup(number, input.substring(index + 2, end))
                result.append("[$number](footnote://$popupKey)")
                index = end + 1
                continue
            }
        }
        result.append(input[index++])
    }
    // Definitions are intentionally not appended to the article. They are shown in a popup
    // when the corresponding superscript reference is tapped.
    if (notes.isEmpty()) return body.joinToString("\n").trimEnd()
    return result.toString().trimEnd()
}

/** Protect grammar-owned code and link regions; definitions remain visible to the first pass. */
private fun footnoteProtectedOffsets(source: String, protectLinks: Boolean): BooleanArray {
    val protectedOffsets = BooleanArray(source.length)
    val pending = ArrayDeque<ASTNode>()
    pending.addLast(MarkdownParser(GFMFlavourDescriptor(), cancellationToken = CancellationToken.NonCancellable).buildMarkdownTreeFromString(source as CharSequence))
    while (pending.isNotEmpty()) {
        val node = pending.removeLast()
        val skip = when (node.type) {
            E.CODE_SPAN, E.CODE_BLOCK, E.CODE_FENCE, E.HTML_BLOCK, T.HTML_TAG,
            E.INLINE_LINK, E.AUTOLINK, T.EMAIL_AUTOLINK, E.IMAGE -> true
            E.LINK_DEFINITION -> protectLinks
            E.SHORT_REFERENCE_LINK -> !source.startsWith("[^", node.startOffset) &&
                source.getOrNull(node.startOffset - 1) != '^'
            // GFM may parse adjacent notes [^first][^second] as a single reference link.
            E.FULL_REFERENCE_LINK -> !source.startsWith("[^", node.startOffset) ||
                !source.substring(node.startOffset, node.endOffset).contains("][^")
            else -> false
        }
        if (skip) {
            protectedOffsets.fill(true, node.startOffset, node.endOffset)
        } else node.children.forEach(pending::addLast)
    }
    return protectedOffsets
}
