package com.yhchat.canary.ui.components

import org.intellij.markdown.ast.ASTNode
import org.intellij.markdown.flavours.gfm.GFMFlavourDescriptor
import org.intellij.markdown.parser.CancellationToken
import org.intellij.markdown.parser.MarkdownParser

private const val FOOTNOTE_INPUT_LIMIT = 256 * 1024
private const val FOOTNOTE_COUNT_LIMIT = 256
private val footnoteDefinition = Regex("^ {0,3}\\[\\^([^]\\s]+)]:[ \\t]*(.*)$")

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
                content.add(if (next.startsWith('\t')) next.drop(1) else next.drop(2))
            } else if (next.isBlank()) {
                var ahead = lineIndex + 1
                while (ahead < lines.size && lines[ahead].isBlank()) ahead++
                val continuation = lines.getOrNull(ahead)
                if (continuation == null || footnoteDefinition.matches(continuation) ||
                    !(continuation.startsWith("  ") || continuation.startsWith('\t'))) break
                content.add("")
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
                        result.append("[$number](#fn-$number)")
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
                result.append("[$number](#fn-$number)")
                index = end + 1
                continue
            }
        }
        result.append(input[index++])
    }
    if (notes.isEmpty()) return result.toString()
    result.append("\n\n---\n\n")
    notes.forEach { note ->
        result.append("###### 脚注 ").append(note.number).append(" {#fn-").append(note.number).append("}\n\n")
        result.append(note.content).append("\n\n")
    }
    return result.toString().trimEnd()
}

/** Protect grammar-owned code and link regions; definitions remain visible to the first pass. */
private fun footnoteProtectedOffsets(source: String, protectLinks: Boolean): BooleanArray {
    val protectedOffsets = BooleanArray(source.length)
    val pending = ArrayDeque<ASTNode>()
    pending.addLast(MarkdownParser(GFMFlavourDescriptor(), cancellationToken = CancellationToken.NonCancellable).buildMarkdownTreeFromString(source as CharSequence))
    while (pending.isNotEmpty()) {
        val node = pending.removeLast()
        val type = node.type.toString().removePrefix("Markdown:")
        val skip = type in setOf("CODE_SPAN", "CODE_BLOCK", "CODE_FENCE", "HTML_BLOCK", "HTML_TAG",
            "INLINE_LINK", "FULL_REFERENCE_LINK", "SHORT_REFERENCE_LINK", "AUTOLINK", "AUTOLINK_EMAIL", "IMAGE") ||
            (protectLinks && type == "LINK_DEFINITION")
        // A footnote reference can be classified as a shortcut link by the GFM parser.
        val isFootnote = type == "SHORT_REFERENCE_LINK" &&
            (source.startsWith("[^", node.startOffset) || source.getOrNull(node.startOffset - 1) == '^')
        if (skip && !isFootnote) {
            for (index in node.startOffset.coerceAtLeast(0) until node.endOffset.coerceAtMost(source.length)) protectedOffsets[index] = true
        } else node.children.forEach(pending::addLast)
    }
    return protectedOffsets
}
