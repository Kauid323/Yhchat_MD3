package com.yhchat.canary.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import com.hrm.latex.renderer.Latex
import com.hrm.latex.renderer.measure.rememberLatexMeasurer
import com.hrm.latex.renderer.model.LatexConfig
import java.text.DateFormat
import java.util.Date

@Composable
internal fun TexPreview(part: TexPart, config: LatexConfig, color: Color, selectable: Boolean) {
    when (part) {
        is TexPart.Formula -> {
            // Keep matrices and alignment columns together even when they exceed the bubble width.
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                    Latex(latex = part.math, config = config)
                    part.number?.let { Text("($it)", Modifier.padding(start = 12.dp), color = color) }
                }
            }
        }
        TexPart.Rule -> HorizontalDivider()
        else -> {
            val body: @Composable () -> Unit = {
                when (part) {
                    is TexPart.Paragraph -> TexParagraph(part, config, color)
                    is TexPart.Source -> Text(part.text, color = color, fontFamily = FontFamily.Monospace)
                    else -> Unit // Markdown is handled by the normal Markdown pipeline.
                }
            }
            if (selectable) SelectionContainer { body() } else body()
        }
    }
}

@Composable
private fun TexParagraph(part: TexPart.Paragraph, config: LatexConfig, color: Color) {
    val typography = MaterialTheme.typography
    val style = when (part.role) {
        TexPart.Role.Title -> typography.headlineSmall
        TexPart.Role.Byline -> typography.bodySmall
        TexPart.Role.Section -> typography.titleLarge
        TexPart.Role.Subsection -> typography.titleMedium
        TexPart.Role.Body -> typography.bodyMedium
    }
    val centered = part.role == TexPart.Role.Title || part.role == TexPart.Role.Byline
    val measurer = rememberLatexMeasurer(config)
    val (text, inline) = remember(part, measurer, config) {
        val content = mutableMapOf<String, InlineTextContent>()
        val annotated = buildAnnotatedString {
            var from = 0
            for (range in inlineTexRanges(part.text)) {
                appendTexText(part.text.substring(from, range.first))
                val source = part.text.substring(range)
                val math = inlineTexBody(source)
                val formula = if (renderableTex(math)) measurer.inlineContent(math, config) else null
                if (formula != null) {
                    val id = "tex-${range.first}"
                    content[id] = formula
                    appendInlineContent(id, source)
                } else append(source)
                from = range.last + 1
            }
            appendTexText(part.text.substring(from))
        }
        annotated to content
    }
    Text(text, Modifier.fillMaxWidth(), color = color, style = style, inlineContent = inline,
        textAlign = if (centered) TextAlign.Center else TextAlign.Start)
}

private val texFormatting = Regex("""\\([a-zA-Z]+|.)|~""")

private fun AnnotatedString.Builder.appendTexText(value: String, depth: Int = 0) {
    if (depth >= 16) { append(value); return }
    var index = 0
    while (index < value.length) {
        val match = texFormatting.find(value, index) ?: break
        append(value.substring(index, match.range.first))
        index = match.range.last + 1
        val cmd = match.groupValues[1]
        when (cmd) {
            "" -> append('\u00a0')
            "\\", "newline", "linebreak" -> append('\n')
            "and" -> append(" · ")
            "today" -> append(DateFormat.getDateInstance(DateFormat.LONG).format(Date()))
            " ", "&", "%", "$", "#", "_", "{", "}" -> append(cmd)
            "large", "Large", "small" -> {
                val size = when (cmd) { "small" -> 0.85f; "Large" -> 1.25f; else -> 1.1f }
                withStyle(SpanStyle(fontSize = size.em)) { appendTexText(value.substring(index).trimStart(), depth + 1) }
                return
            }
            else -> {
                val spec = if (cmd == "textcolor") texArgument(value, index) else null
                val style = when (cmd) {
                    "textbf" -> SpanStyle(fontWeight = FontWeight.Bold)
                    "textit", "emph" -> SpanStyle(fontStyle = FontStyle.Italic)
                    "underline" -> SpanStyle(textDecoration = TextDecoration.Underline)
                    "texttt" -> SpanStyle(fontFamily = FontFamily.Monospace)
                    "textcolor" -> spec?.let { texColor(it.value) }?.let { SpanStyle(color = it) }
                    else -> null
                }
                val group = if (style != null) texArgument(value, spec?.next ?: index) else null
                if (style != null && group != null) {
                    withStyle(style) { appendTexText(group.value, depth + 1) }
                    index = group.next
                } else append(match.value)
            }
        }
    }
    append(value.substring(index))
}

private fun texColor(spec: String): Color? {
    fun named(key: String) = when (key) {
        "red" -> Color.Red; "green" -> Color.Green; "blue" -> Color.Blue
        "cyan" -> Color.Cyan; "magenta" -> Color.Magenta; "yellow" -> Color.Yellow
        "black" -> Color.Black; "white" -> Color.White; "gray" -> Color.Gray
        else -> null
    }
    val parts = spec.split('!', limit = 4)
    val base = named(parts.first()) ?: return null
    if (parts.size == 1) return base
    if (parts.size > 3) return null
    val percent = parts[1].toIntOrNull()?.takeIf { it in 0..100 } ?: return null
    val other = named(parts.getOrElse(2) { "white" }) ?: return null
    return lerp(other, base, percent / 100f)
}
