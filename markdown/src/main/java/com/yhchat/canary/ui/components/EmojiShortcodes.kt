package com.yhchat.canary.ui.components

import android.content.Context
import org.intellij.markdown.MarkdownElementTypes
import org.intellij.markdown.ast.ASTNode
import org.intellij.markdown.flavours.gfm.GFMFlavourDescriptor
import org.intellij.markdown.parser.CancellationToken
import org.intellij.markdown.parser.MarkdownParser
import org.json.JSONObject

private const val EMOJI_MAX_INPUT = 256 * 1024
private val emojiShortcodePattern = Regex(":([a-z0-9_+\\-]{1,80}):")
private val emojiBareUrlPattern = Regex("(?i)\\b(?:https?://|mailto:|www\\.)[^\\s<>]+")

@Volatile
private var bundledEmojiShortcodes: Map<String, String>? = null
private val emojiLoadLock = Any()

/** Offline markdown-it-emoji 3.0.0 full mapping; see the adjacent bundled license/source notice. */
internal fun loadEmojiShortcodes(context: Context): Map<String, String> {
    bundledEmojiShortcodes?.let { return it }
    return synchronized(emojiLoadLock) {
        bundledEmojiShortcodes ?: run {
            val result = runCatching {
                val json = context.assets.open("markdown/emoji-shortcodes.json")
                    .bufferedReader(Charsets.UTF_8).use { JSONObject(it.readText().removePrefix("\uFEFF")) }
                buildMap<String, String> {
                    val keys = json.keys()
                    while (keys.hasNext()) {
                        val key = keys.next()
                        put(key, json.getString(key))
                    }
                }
            }.getOrDefault(emptyMap())
            bundledEmojiShortcodes = result
            result
        }
    }
}

/**
 * Replace only named Unicode shortcodes in Markdown prose. Unknown names and
 * GitHub image-only emoji stay literal. No ASCII emoticon (e.g. :)) conversion.
 * The existing Markdown grammar protects code, link destinations and raw HTML;
 * ranges are collected before replacement, so offsets always refer to the input.
 */
internal fun replaceEmojiShortcodes(content: String, emoji: Map<String, String>): String {
    if (content.length > EMOJI_MAX_INPUT || ':' !in content || emoji.isEmpty()) return content
    val root = runCatching {
        MarkdownParser(GFMFlavourDescriptor(), cancellationToken = CancellationToken.NonCancellable).buildMarkdownTreeFromString(content as CharSequence)
    }.getOrElse { return content }
    val excluded = mutableListOf<IntRange>()
    val pending = ArrayDeque<ASTNode>()
    pending.addLast(root)
    while (pending.isNotEmpty()) {
        val node = pending.removeLast()
        val protected = node.type in setOf(
            MarkdownElementTypes.CODE_SPAN,
            MarkdownElementTypes.CODE_BLOCK,
            MarkdownElementTypes.CODE_FENCE,
            MarkdownElementTypes.LINK_DESTINATION
        ) || node.type.toString().removePrefix("Markdown:") in setOf(
            "HTML_TAG", "HTML_BLOCK", "AUTOLINK", "AUTOLINK_EMAIL", "GFM_AUTOLINK",
            "LINK_DEFINITION", "LINK_TITLE", "LINK_LABEL"
        )
        if (protected) {
            if (node.endOffset > node.startOffset) excluded += node.startOffset until node.endOffset
        } else {
            node.children.forEach(pending::addLast)
        }
    }
    // Bare URLs must stay unchanged even when a flavour does not tokenize them as autolinks.
    emojiBareUrlPattern.findAll(content).forEach { excluded += it.range }
    // HTML tags/attributes can occur inside Markdown paragraphs or malformed HTML blocks.
    htmlTagRangesForEmoji(content).forEach { excluded += it }
    val ranges = excluded.sortedBy { it.first }
    var rangeIndex = 0
    return buildString(content.length) {
        var copied = 0
        emojiShortcodePattern.findAll(content).forEach { match ->
            while (rangeIndex < ranges.size && ranges[rangeIndex].last < match.range.first) rangeIndex++
            val overlaps = rangeIndex < ranges.size && ranges[rangeIndex].first <= match.range.last
            var escapeStart = match.range.first - 1
            while (escapeStart >= 0 && content[escapeStart] == '\\') escapeStart--
            val escaped = (match.range.first - 1 - escapeStart) % 2 == 1
            val replacement = if (overlaps || escaped) null else emoji[match.groupValues[1]]
            if (replacement != null) {
                append(content, copied, match.range.first)
                append(replacement)
                copied = match.range.last + 1
            }
        }
        append(content, copied, content.length)
    }
}

/** Quote-aware bounded tag scan; '>' within an attribute value must not end the tag. */
private fun htmlTagRangesForEmoji(content: String): List<IntRange> {
    val ranges = mutableListOf<IntRange>()
    var index = 0
    while (index < content.length) {
        if (content[index] != '<' || content.getOrNull(index + 1)?.let {
                it.isLetter() || it == '/' || it == '!' || it == '?'
            } != true) {
            index++
            continue
        }
        val start = index
        var cursor = index + 1
        var quote: Char? = null
        val limit = minOf(content.length, start + 16 * 1024)
        while (cursor < limit) {
            val char = content[cursor]
            if (quote != null) {
                if (char == quote) quote = null
            } else if (char == '\'' || char == '"') {
                quote = char
            } else if (char == '>') {
                ranges += start..cursor
                break
            }
            cursor++
        }
        index = if (cursor < limit) cursor + 1 else start + 1
    }
    return ranges
}
