package com.yhchat.canary.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import io.github.koalaplot.core.bar.VerticalBarPlot
import io.github.koalaplot.core.bar.verticalSolidBar
import io.github.koalaplot.core.line.LinePlot2
import io.github.koalaplot.core.pie.DefaultSlice
import io.github.koalaplot.core.pie.PieChart
import io.github.koalaplot.core.style.KoalaPlotTheme
import io.github.koalaplot.core.style.LineStyle
import io.github.koalaplot.core.util.ExperimentalKoalaPlotApi
import io.github.koalaplot.core.xygraph.DefaultPoint
import io.github.koalaplot.core.xygraph.FloatLinearAxisModel
import io.github.koalaplot.core.xygraph.XYGraph
import kotlin.math.abs
import kotlin.math.roundToInt

private val nativeChartPalette = listOf(Color(0xFF5470C6), Color(0xFF91CC75), Color(0xFFFAC858), Color(0xFFEE6666), Color(0xFF73C0DE), Color(0xFF3BA272), Color(0xFFFC8452), Color(0xFF9A60B4))
private fun numberLabel(value: Float): String = if (value == value.toLong().toFloat()) value.toLong().toString() else "%.3g".format(java.util.Locale.ROOT, value)

/** Native Compose only. API calls checked against koalaplot-core 0.10.4 published sources (Android minSdk 23). */
@OptIn(ExperimentalKoalaPlotApi::class)
@Composable
internal fun NativeECharts(source: String, modifier: Modifier = Modifier) {
    val parsed = remember(source) { runCatching { parseKoalaECharts(source) } }
    var showSource by remember(source) { mutableStateOf(false) }
    var selected by remember(source) { mutableStateOf<String?>(null) }
    val option = parsed.getOrNull()
    Column(modifier.fillMaxWidth()) {
        if (option == null) {
            Text("图表无法渲染：${parsed.exceptionOrNull()?.message ?: "配置无效"}", color = MaterialTheme.colorScheme.error)
        } else {
            val background = option.background ?: MaterialTheme.colorScheme.surface
            val foreground = if (background.luminance() < .4f) Color(0xFFF2F2F2) else Color(0xFF222222)
            Column(Modifier.fillMaxWidth().background(background).padding(12.dp)) {
                if (option.title.isNotBlank()) Text(option.title, color = option.titleColor ?: foreground, style = MaterialTheme.typography.titleMedium)
                if (option.subtitle.isNotBlank()) Text(option.subtitle, color = foreground.copy(alpha = .7f), style = MaterialTheme.typography.bodySmall)
                KoalaPlotTheme {
                    if (option.series.first().type == "pie") {
                        val series = option.series.first()
                        val total = series.data.sumOf { it.value.toDouble() }
                        BoxWithConstraints(Modifier.fillMaxWidth().height(320.dp)) {
                            val diameter = minOf(maxWidth, maxHeight) * series.outer
                            val left = maxWidth * series.centerX - diameter / 2
                            val top = maxHeight * series.centerY - diameter / 2
                            PieChart(
                                values = series.data.map { it.value },
                                modifier = Modifier.offset(left, top).size(diameter),
                                holeSize = series.inner / series.outer,
                                minPieDiameter = 0.1.dp,
                                maxPieDiameter = diameter.coerceAtLeast(0.2.dp),
                                slice = { index ->
                                    val datum = series.data[index]
                                    DefaultSlice(color = datum.color ?: series.color ?: nativeChartPalette[index % nativeChartPalette.size], clickable = true, antiAlias = true,
                                        onClick = { selected = "${datum.name}: ${numberLabel(datum.value)} (${"%.1f".format(java.util.Locale.ROOT, datum.value / total * 100)}%)" })
                                },
                                labelConnector = {},
                                forceCenteredPie = true
                            )
                        }
                    } else NativeCartesian(option, foreground)
                }
                if (option.legend) {
                    val pie = option.series.first().type == "pie"
                    val entries = if (pie) option.series.first().data.mapIndexed { index, datum ->
                        Triple(datum.name, datum.color ?: option.series.first().color ?: nativeChartPalette[index % nativeChartPalette.size], "${datum.name}: ${numberLabel(datum.value)}")
                    } else option.series.mapIndexed { index, series -> Triple(series.name, series.color ?: nativeChartPalette[index % nativeChartPalette.size], series.name) }
                    entries.take(100).forEach { (name, color, detail) ->
                        Row(Modifier.fillMaxWidth().clickable { selected = detail }.padding(vertical = 3.dp)) {
                            Box(Modifier.padding(end = 8.dp).size(12.dp).background(color))
                            Text(name, color = option.legendColor ?: foreground, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    if (entries.size > 100) Text("图例仅显示前 100 项", color = foreground)
                }
                selected?.let { Text(it, color = foreground, style = MaterialTheme.typography.bodySmall) }
            }
            option.warnings.take(12).forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            if (option.warnings.size > 12) Text("另有 ${option.warnings.size - 12} 个未映射选项", style = MaterialTheme.typography.bodySmall)
        }
        TextButton(onClick = { showSource = !showSource }) { Text(if (showSource) "收起图表源码" else "查看图表源码") }
        if (showSource || option == null) Text(source.take(100_000), style = MaterialTheme.typography.bodySmall)
    }
}

@OptIn(ExperimentalKoalaPlotApi::class)
@Composable
private fun NativeCartesian(option: KoalaEChartsOption, foreground: Color) {
    val all = option.series.flatMap { it.data }
    val barSeries = option.series.filter { it.type == "bar" }
    val xMin = all.minOf { it.x } - .5f
    val xMax = all.maxOf { it.x } + .5f
    val low = minOf(0f, all.minOf { it.value })
    val high = maxOf(0f, all.maxOf { it.value })
    val padding = ((high - low) * .08f).coerceAtLeast(1f)
    val xAxis = remember(xMin, xMax) { FloatLinearAxisModel(if (xMax > xMin) xMin..xMax else xMin..(xMin + 1f)) }
    val yAxis = remember(low, high) { FloatLinearAxisModel((low - padding)..(high + padding)) }
    // 0.10.4 also has (Float) -> String label overloads. Typed composable
    // callbacks select the UI-label overload and preserve the XYGraphScope receiver.
    val xLabels: @Composable (Float) -> Unit = { tick ->
        val index = tick.roundToInt()
        val label = if (option.categories.isNotEmpty()) {
            if (abs(tick - index) < .001f) option.categories.getOrNull(index).orEmpty() else ""
        } else numberLabel(tick)
        Text(label, color = foreground, style = MaterialTheme.typography.labelSmall)
    }
    val yLabels: @Composable (Float) -> Unit = { tick ->
        Text(numberLabel(tick), color = foreground, style = MaterialTheme.typography.labelSmall)
    }
    XYGraph<Float, Float>(
        xAxisModel = xAxis,
        yAxisModel = yAxis,
        xAxisLabels = xLabels,
        yAxisLabels = yLabels,
        modifier = Modifier.fillMaxWidth().height(320.dp)
    ) {
        option.series.forEachIndexed { index, series ->
            val color = series.color ?: nativeChartPalette[index % nativeChartPalette.size]
            if (series.type == "line") {
                LinePlot2(data = series.data.map { DefaultPoint(it.x, it.value) }, lineStyle = LineStyle(SolidColor(color), strokeWidth = 2.dp))
            } else {
                val barIndex = barSeries.indexOf(series)
                val width = .8f / barSeries.size.coerceAtLeast(1)
                val shift = (barIndex - (barSeries.size - 1) / 2f) * width
                VerticalBarPlot(
                    xData = series.data.map { it.x + shift }, yData = series.data.map { it.value },
                    bar = verticalSolidBar<Float, Float>(color), barWidth = width
                )
            }
        }
    }
}
