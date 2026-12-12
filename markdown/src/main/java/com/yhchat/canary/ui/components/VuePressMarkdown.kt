package com.yhchat.canary.ui.components

import org.jsoup.parser.Parser

/** Static VuePress extensions. No Vue evaluation, site routing or file imports. */
internal fun normalizeVuePressMarkdown(content: String): String {
    if (content.length > 256 * 1024) return content
    val lines = content.split('\n')
    var first = 0
    // Only a complete, document-leading YAML block is metadata. Keep malformed input visible.
    if (lines.firstOrNull()?.removePrefix("\uFEFF")?.trimEnd('\r') == "---") {
        val end = (1 until minOf(lines.size, 512)).firstOrNull {
            lines[it].trimEnd('\r') == "---" || lines[it].trimEnd('\r') == "..."
        }
        if (end != null && lines.subList(1, end).any { vueFrontmatterKey.containsMatchIn(it) }) first = end + 1
    }
    val protectedLines = BooleanArray(lines.size)
    var fence: VuePressFence? = null
    var codeSpanTicks = 0
    for (index in first until lines.size) {
        val line = lines[index]
        val active = fence
        if (active != null) {
            protectedLines[index] = true
            if (active.closes(line)) fence = null
        } else {
            val opening = if (codeSpanTicks == 0) vuePressFence(line) else null
            if (opening != null) {
                fence = opening
                protectedLines[index] = true
            } else {
                if (codeSpanTicks != 0 || line.startsWith("    ") || line.startsWith('\t')) protectedLines[index] = true
                var cursor = 0
                while (cursor < line.length) {
                    if (line[cursor] == '\\') { cursor += 2; continue }
                    if (line[cursor] != '`') { cursor++; continue }
                    val start = cursor
                    while (cursor < line.length && line[cursor] == '`') cursor++
                    val count = cursor - start
                    if (codeSpanTicks == 0) codeSpanTicks = count else if (codeSpanTicks == count) codeSpanTicks = 0
                }
            }
        }
    }
    // Pair delimiters before rendering so an unfinished streaming container stays verbatim.
    val pairs = mutableMapOf<Int, Int>()
    val stack = ArrayDeque<Pair<Int, Int>>()
    for (index in first until lines.size) {
        if (protectedLines[index]) continue
        val match = vueContainer.matchEntire(lines[index]) ?: continue
        val markerLength = match.groupValues[1].length
        val payload = match.groupValues[2].trim()
        if (payload.isNotEmpty()) {
            if (stack.size >= 32) return content
            stack.addLast(index to markerLength)
        } else if (stack.isNotEmpty() && markerLength >= stack.last().second) {
            pairs[stack.removeLast().first] = index
        }
    }
    val headings = buildList {
        for (index in first until lines.size) {
            if (protectedLines[index]) continue
            val match = vueHeading.matchEntire(lines[index]) ?: continue
            val level = match.groupValues[1].length
            if (level !in 1..6) continue
            val label = match.groupValues[2].replace(Regex("[ \\t]+#+[ \\t]*$"), "").trim()
            if (label.isNotEmpty()) add(level to label)
        }
    }
    val headingLabels = headings.map { markdownHeadingPlainText(vuePressHeadingAttributes(it.second).text) }
    val usedHeadingIds = mutableSetOf<String>()
    val headingSlugs = headings.mapIndexed { index, (_, raw) ->
        val base = vuePressHeadingAttributes(raw).id ?: markdownHeadingSlug(headingLabels[index])
        var id = base
        var suffix = 1
        while (!usedHeadingIds.add(id)) id = "$base-${suffix++}"
        id
    }
    fun render(start: Int, end: Int, depth: Int): List<String> {
        val output = mutableListOf<String>()
        var index = start
        while (index < end) {
            val line = lines[index]
            if (protectedLines[index]) {
                output += line
                index++
                continue
            }
            val opening = vueContainer.matchEntire(line)
            val closing = pairs[index]
            if (opening != null && closing != null && closing < end && depth < 32) {
                val payload = opening.groupValues[2].trim()
                val parts = payload.split(Regex("[ \\t]+"), limit = 2)
                val kind = parts.first().lowercase()
                val rawTitle = parts.getOrNull(1).orEmpty().trim()
                val noTitle = rawTitle.endsWith("{no-title}") && kind != "details"
                val title = rawTitle.removeSuffix("{no-title}").trim().ifBlank { vueContainerTitles[kind].orEmpty() }
                if (kind == "v-pre") {
                    // Escape only expression delimiters; Markdown still renders inside v-pre.
                    output += escapeVuePreExpressions(lines.subList(index + 1, closing).joinToString("\n")).lines()
                    index = closing + 1
                    continue
                }
                if (kind == "file-tree") {
                    val tree = vuePressFileTree(lines.subList(index + 1, closing), title)
                    if (tree != null) {
                        output += tree
                        index = closing + 1
                        continue
                    }
                }
                if (kind == "steps" || kind in setOf("left", "center", "right", "justify") || kind == "window" || kind == "code-tree") {
                    val children = render(index + 1, closing, depth + 1)
                    output += ""
                    if (kind == "window" || kind == "code-tree") {
                        val windowTitle = Regex("""(?:^|\s)title=(?:"([^"]*)"|'([^']*)')""").find(rawTitle)
                        val label = windowTitle?.let { it.groups[1]?.value ?: it.groups[2]?.value }
                            ?: if (kind == "code-tree") "代码文件" else "窗口"
                        output += "**${vueEscapeMarkdown(label)}**"
                        output += ""
                    }
                    output += children
                    output += ""
                    index = closing + 1
                    continue
                }
                if (kind in vueContainerTitles) {
                    val children = render(index + 1, closing, depth + 1)
                    output += ""
                    if (kind == "details" && depth == 0) {
                        output += "<details>"
                        output += "<summary>${vueEscapeHtml(title)}</summary>"
                        output += ""
                        output += children
                        output += ""
                        output += "</details>"
                    } else if (kind != "details") {
                        output += "${opening.groupValues[1]} native-hint-$kind${if (noTitle) "" else " $title"}"
                        output += children
                        output += opening.groupValues[1]
                    } else {
                        if (!noTitle) output += "> **${vueEscapeMarkdown(title)}**"
                        output += children.map { if (it.isEmpty()) ">" else "> $it" }
                    }
                    output += ""
                    index = closing + 1
                    continue
                }
            }
            if (line.trim().lowercase() in setOf("[[toc]]", "[toc]")) {
                output += ""
                output += headings.mapIndexedNotNull { headingIndex, (level, _) ->
                    if (level !in 2..3) null else {
                        val label = vueEscapeMarkdown(headingLabels[headingIndex])
                        val fragment = android.net.Uri.encode(headingSlugs[headingIndex])
                        "  ".repeat(level - 2) + "- [$label](#$fragment)"
                    }
                }
                output += ""
            } else {
                val alert = vueAlert.matchEntire(line)
                if (alert != null) {
                    val title = vueContainerTitles[alert.groupValues[2].lowercase()]
                    output += if (title == null) line else "${alert.groupValues[1]}**${vueEscapeMarkdown(title)}**"
                } else output += normalizeVueBadge(line)
            }
            index++
        }
        return output
    }
    return render(first, lines.size, 0).joinToString("\n")
}

/** File trees are offline text diagrams; unsupported list continuations keep their source. */
private fun vuePressFileTree(lines: List<String>, title: String): List<String>? {
    data class Entry(val indent: Int, val label: String)
    val entries = mutableListOf<Entry>()
    for (line in lines) {
        if (line.isBlank()) continue
        val match = Regex("^([ \\t]*)[-+*][ \\t]+(.+)$").matchEntire(line) ?: return null
        val indent = match.groupValues[1].sumOf { if (it == '\t') 4 else 1 }
        if (indent > 128 || entries.size >= 1500) return null
        entries.add(Entry(indent, match.groupValues[2].trim()))
    }
    if (entries.isEmpty()) return emptyList()
    val levels = mutableListOf<Int>()
    val depths = entries.map { entry ->
        while (levels.isNotEmpty() && levels.last() > entry.indent) levels.removeLast()
        if (levels.lastOrNull() != entry.indent) levels.add(entry.indent)
        levels.lastIndex
    }
    val tree = buildString {
        entries.forEachIndexed { index, entry ->
            if (index > 0) append('\n')
            val depth = depths[index]
            for (ancestor in 0 until depth) {
                val more = (index + 1 until entries.size).firstOrNull { depths[it] <= ancestor }
                    ?.let { depths[it] == ancestor } == true
                append(if (more) "│   " else "    ")
            }
            val sibling = (index + 1 until entries.size).firstOrNull { depths[it] <= depth }
                ?.let { depths[it] == depth } == true
            append(if (sibling) "├── " else "└── ")
            var label = entry.label
            val changed = when {
                label.startsWith("++ ") -> "+ ".also { label = label.drop(3) }
                label.startsWith("-- ") -> "− ".also { label = label.drop(3) }
                else -> ""
            }
            val folder = label.substringBefore(" # ").endsWith('/') || depths.getOrNull(index + 1)?.let { it > depth } == true
            val highlighted = label.startsWith("**")
            append(changed).append(if (folder) "📁 " else if (label == "..." || label == "…") "" else "📄 ")
            if (highlighted) append("★ ")
            append(label.replace("**", ""))
        }
    }
    val longestTicks = Regex("`+").findAll(tree).maxOfOrNull { it.value.length } ?: 0
    val marker = "`".repeat(maxOf(3, longestTicks + 1))
    return buildList {
        add("")
        if (title.isNotEmpty()) { add("**${vueEscapeMarkdown(title)}**"); add("") }
        add("${marker}text")
        addAll(tree.lines())
        add(marker)
        add("")
    }
}

private val vueFrontmatterKey = Regex("^[A-Za-z_][A-Za-z0-9_-]*[ \\t]*:")
private val vueContainer = Regex("^ {0,3}(:{3,})(.*?)[ \\t]*\\r?$")
private val vueHeading = Regex("^ {0,3}(#{1,6})[ \\t]+(.+?)\\r?$")
private val vueContainerTitles = mapOf(
    "tip" to "提示", "info" to "信息", "note" to "备注", "warning" to "注意",
    "danger" to "警告", "caution" to "警告", "important" to "重要", "details" to "详情"
)
private val vueAlert = Regex("^( {0,3}>[ \\t]*)\\[!([A-Za-z]+)\\][ \\t]*\\r?$")

private data class VuePressFence(val marker: Char, val length: Int) {
    fun closes(line: String): Boolean {
        val source = vueFenceContent(line)
        val text = source.trimStart(' ')
        if (source.length - text.length > 3) return false
        val run = text.takeWhile { it == marker }.length
        return run >= length && text.substring(run).isBlank()
    }
}

private fun vueFenceContent(line: String): String {
    var text = line
    while (text.trimStart(' ').startsWith('>')) {
        text = text.trimStart(' ').drop(1).removePrefix(" ")
    }
    return text
}

private fun vuePressFence(line: String): VuePressFence? {
    val source = vueFenceContent(line)
    val text = source.trimStart(' ')
    if (source.length - text.length > 3) return null
    val marker = text.firstOrNull()?.takeIf { it == '`' || it == '~' } ?: return null
    val count = text.takeWhile { it == marker }.length
    if (count < 3 || (marker == '`' && '`' in text.substring(count))) return null
    return VuePressFence(marker, count)
}

private fun vueEscapeHtml(value: String): String = value.replace("&", "&amp;")
    .replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

private fun vueEscapeMarkdown(value: String): String = buildString {
    value.forEach { char ->
        if (char in "\\`*_{}[]<>()#+-.!|~") append('\\')
        append(char)
    }
}

/** Replace only a static Badge outside code spans and Markdown link destinations. */
private fun normalizeVueBadge(line: String): String = buildString {
    var index = 0
    var ticks = 0
    var destinationDepth = 0
    while (index < line.length) {
        val char = line[index]
        if (char == '\\' && index + 1 < line.length) {
            append(line, index, index + 2)
            index += 2
            continue
        }
        if (char == '`') {
            var end = index + 1
            while (end < line.length && line[end] == '`') end++
            val count = end - index
            if (ticks == 0) ticks = count else if (ticks == count) ticks = 0
            append(line, index, end)
            index = end
            continue
        }
        if (ticks == 0) {
            if (char == '(' && (destinationDepth > 0 || (index > 0 && line[index - 1] == ']'))) destinationDepth++
            if (char == ')' && destinationDepth > 0) destinationDepth--
        }
        if (ticks == 0 && destinationDepth == 0 && line.startsWith("<Badge", index)) {
            val match = vueBadge.find(line, index)?.takeIf { it.range.first == index }
            if (match != null) {
                val attrs = match.groupValues[1]
                val parsed = vueBadgeAttribute.findAll(attrs).toList()
                val remainder = vueBadgeAttribute.replace(attrs, "").trim()
                val text = parsed.firstOrNull { it.groupValues[1] == "text" }
                if (remainder.isEmpty() && text != null && parsed.all { it.groupValues[1] in setOf("text", "type", "vertical") }) {
                    val value = text.groupValues[3].ifEmpty { text.groupValues[4] }
                    append("**").append(vueEscapeMarkdown(Parser.unescapeEntities(value, true))).append("**")
                    index = match.range.last + 1
                    continue
                }
            }
        }
        append(char)
        index++
    }
}

private val vueBadge = Regex("<Badge\\b((?:[^>\"']|\"[^\"]*\"|'[^']*')*)/>")
private val vueBadgeAttribute = Regex("([A-Za-z][A-Za-z0-9_-]*)\\s*=\\s*((?:\"([^\"]*)\")|(?:'([^']*)'))")
