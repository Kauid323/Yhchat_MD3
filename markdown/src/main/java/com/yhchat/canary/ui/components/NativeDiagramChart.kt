package com.yhchat.canary.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.hrm.diagram.core.ir.SourceLanguage
import com.hrm.diagram.core.theme.DiagramTheme
import com.hrm.diagram.render.compose.DiagramSurface
import com.hrm.diagram.render.compose.rememberDiagramRenderState
import com.hrm.diagram.render.theme.material3

/** Kotlin parsing, layout and Compose drawing supplied by Huarangmeng Diagram. */
@Composable
internal fun NativeDiagramChart(language: String, source: String, modifier: Modifier = Modifier) {
    var showSource by remember(language, source) { mutableStateOf(false) }
    val hint = if (language == "plantuml" || language == "puml") SourceLanguage.PLANTUML else SourceLanguage.MERMAID
    val theme = DiagramTheme.material3()
    Column(modifier) {
        if (source.length > 100_000) {
            Text("图表内容超过 100000 字符", color = MaterialTheme.colorScheme.error)
        } else {
            val groupedSource = remember(source, hint) {
                if (hint == SourceLanguage.MERMAID) groupedMermaidAsDot(source) else null
            }
            val state = rememberDiagramRenderState(
                source = groupedSource ?: source,
                theme = theme,
                languageHint = if (groupedSource != null) SourceLanguage.DOT else hint
            )
            DiagramSurface(
                state = state,
                modifier = Modifier.fillMaxWidth().height(440.dp),
                zoomEnabled = true
            )
            state.snapshot.diagnostics.take(8).forEach { diagnostic ->
                Text("${diagnostic.code}: ${diagnostic.message}", style = MaterialTheme.typography.bodySmall)
            }
        }
        TextButton(onClick = { showSource = !showSource }) {
            Text(if (showSource) "收起图表源码" else "查看图表源码")
        }
        if (showSource) Text(source, style = MaterialTheme.typography.bodySmall)
    }
}
