package com.yhchat.canary.ui.components

internal data class MarkdownTab(val title: String, val value: String, val content: String, val active: Boolean)
internal data class MarkdownTabs(val id: String?, val tabs: List<MarkdownTab>, val nextLine: Int)

/** VuePress tabs/code-tabs. Delimiters inside fenced code or nested containers are opaque. */
internal fun parseMarkdownTabs(lines: List<String>, start: Int): MarkdownTabs? {
    val opening = Regex("^ {0,3}(:{3,})[ \\t]+(tabs|code-tabs)(?:#([^\\s]+))?[ \\t]*$")
        .matchEntire(lines.getOrNull(start)?.trimEnd('\r').orEmpty()) ?: return null
    val delimiter = Regex("^ {0,3}(:{3,})(.*)$")
    val tabMarker = Regex("^ {0,3}@tab(:active)?[ \\t]+(.+?)\\s*$")
    var fence: Pair<Char, Int>? = null
    var depth = 0
    val tabs = mutableListOf<MarkdownTab>()
    var title: String? = null
    var value = ""
    var active = false
    val body = mutableListOf<String>()
    fun flush() {
        val label = title ?: return
        val text = body.joinToString("\n").trim('\n')
        tabs.add(MarkdownTab(label, value, if (opening.groupValues[2] == "code-tabs") firstTabCode(text) else text, active))
        body.clear()
    }
    for (index in start + 1 until minOf(lines.size, start + 10000)) {
        val line = lines[index]
        val trimmed = line.trimStart(' ')
        val marker = trimmed.firstOrNull()
        val count = if (marker == '`' || marker == '~') trimmed.takeWhile { it == marker }.length else 0
        val currentFence = fence
        if (currentFence != null) {
            body.add(line)
            if (marker == currentFence.first && count >= currentFence.second && trimmed.substring(count).isBlank()) fence = null
            continue
        }
        if (count >= 3 && line.length - trimmed.length <= 3) {
            fence = marker!! to count
            body.add(line)
            continue
        }
        val container = delimiter.matchEntire(line)
        if (container != null) {
            if (container.groupValues[2].isNotBlank()) depth++ else if (depth > 0) depth-- else {
                if (container.groupValues[1].length < opening.groupValues[1].length) { body.add(line); continue }
                flush()
                return if (tabs.isEmpty()) null else MarkdownTabs(opening.groupValues[3].ifBlank { null }, tabs, index + 1)
            }
        }
        val tab = if (depth == 0) tabMarker.matchEntire(line) else null
        if (tab != null) {
            flush()
            val label = tab.groupValues[2]
            title = label.substringBefore('#').trim()
            value = label.substringAfter('#', title!!).trim()
            active = tab.groupValues[1].isNotEmpty()
        } else {
            if (title == null && line.isNotBlank() && !line.trim().startsWith("<!--")) return null
            body.add(line)
        }
    }
    return null
}

private fun firstTabCode(content: String): String {
    val lines = content.lines()
    for (start in lines.indices) {
        val line = lines[start].trimStart(' ')
        val marker = line.firstOrNull() ?: continue
        if (marker != '`' && marker != '~') continue
        val count = line.takeWhile { it == marker }.length
        if (count < 3) continue
        val end = (start + 1 until lines.size).firstOrNull { index ->
            val close = lines[index].trimStart(' ')
            val run = close.takeWhile { it == marker }.length
            run >= count && close.substring(run).isBlank()
        } ?: lines.lastIndex
        return lines.subList(start, end + 1).joinToString("\n")
    }
    return content // Malformed code-tabs remain readable.
}
