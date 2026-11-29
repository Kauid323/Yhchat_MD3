package com.yhchat.canary.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

internal data class MarkdownHint(val kind: String, val title: String, val content: String, val nextLine: Int)
internal fun parseMarkdownHint(lines: List<String>, start: Int): MarkdownHint? {
    val match = Regex("^ {0,3}(:{3,})[ \\t]*native-hint-(tip|info|note|warning|danger|caution|important)(?:[ \\t]+(.*))?$")
        .matchEntire(lines.getOrNull(start).orEmpty()) ?: return null
    var nesting = 0
    var fence: Pair<Char,Int>? = null
    for (i in start + 1 until lines.size) {
        val trimmed = lines[i].trim()
        val char = trimmed.firstOrNull()
        val count = if (char == '`' || char == '~') trimmed.takeWhile { it == char }.length else 0
        val current = fence
        if (current != null) {
            if (char == current.first && count >= current.second && trimmed.drop(count).isBlank()) fence = null
            continue
        }
        if (count >= 3) { fence = char!! to count; continue }
        val delimiter = Regex("^(:{3,})(.*)$").matchEntire(trimmed) ?: continue
        if (delimiter.groupValues[2].isNotBlank()) nesting++ else if (nesting > 0) nesting-- else if (delimiter.groupValues[1].length >= match.groupValues[1].length) {
            return MarkdownHint(match.groupValues[2], match.groupValues[3], lines.subList(start+1,i).joinToString("\n"), i+1)
        }
    }
    return null
}

@Composable
internal fun MarkdownHintContent(hint: MarkdownHint, body: @Composable (String) -> Unit) {
    val background = when(hint.kind) {
        "danger", "caution" -> MaterialTheme.colorScheme.errorContainer
        "warning" -> Color(0x22FFAB00)
        "tip" -> Color(0x2239B66B)
        else -> MaterialTheme.colorScheme.secondaryContainer
    }
    Column(Modifier.fillMaxWidth().background(background, RoundedCornerShape(10.dp)).padding(14.dp)) {
        if (hint.title.isNotBlank()) Text(hint.title, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom=8.dp))
        body(hint.content)
    }
}
