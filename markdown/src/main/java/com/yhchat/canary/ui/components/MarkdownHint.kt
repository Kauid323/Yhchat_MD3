package com.yhchat.canary.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.sp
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
    val match = Regex("^ {0,3}(:{3,})[ \\t]*native-hint-(tip|info|note|warning|danger|caution|important|details)(?:[ \\t]+(.*))?$")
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
    // VuePress markdown-hint: type-colored title/icon, soft fill, 0.5rem radius.
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val titleColor = when (hint.kind) {
        "tip" -> if (dark) Color(0xFF8DD5B0) else Color(0xFF18794E)
        "info" -> if (dark) Color(0xFFA8C7FA) else Color(0xFF245DB0)
        "warning" -> if (dark) Color(0xFFF2D58A) else Color(0xFF8A6500)
        "danger", "caution" -> if (dark) Color(0xFFFFB4AB) else Color(0xFFB3261E)
        "important" -> if (dark) Color(0xFFD0BCFF) else Color(0xFF6941A5)
        else -> if (dark) Color(0xFFC4C6CD) else Color(0xFF555B66)
    }
    val icon = when (hint.kind) {
        "tip" -> Icons.Filled.CheckCircle
        "warning", "danger", "caution" -> Icons.Filled.Warning
        "important" -> Icons.Filled.Star
        "note" -> Icons.Filled.Edit
        else -> Icons.Filled.Info
    }
    val background = titleColor.copy(alpha = if (dark) 0.13f else 0.08f)
    Column(
        Modifier.fillMaxWidth().background(background, RoundedCornerShape(8.dp))
            .padding(horizontal = 16.dp, vertical = if (hint.title.isBlank()) 8.dp else 12.dp)
    ) {
        if (hint.title.isNotBlank()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(bottom = 10.dp)
            ) {
                Icon(icon, contentDescription = null, tint = titleColor, modifier = Modifier.size(20.dp))
                Text(hint.title, color = titleColor, fontWeight = FontWeight.SemiBold,
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, lineHeight = 20.sp))
            }
        }
        body(hint.content)
    }
}
