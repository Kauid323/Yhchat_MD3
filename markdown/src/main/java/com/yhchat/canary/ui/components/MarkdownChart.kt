package com.yhchat.canary.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

internal fun isMarkdownChartLanguage(language: String?): Boolean =
    language?.trim()?.lowercase() in setOf("mermaid", "echarts", "plantuml", "puml")

/** All Markdown charts are parsed and rendered locally with Kotlin and Compose. */
@Composable
internal fun MarkdownChart(language: String, source: String, modifier: Modifier = Modifier) {
    val kind = language.trim().lowercase()
    if (kind == "echarts") NativeECharts(source, modifier)
    else NativeDiagramChart(kind, source, modifier)
}
