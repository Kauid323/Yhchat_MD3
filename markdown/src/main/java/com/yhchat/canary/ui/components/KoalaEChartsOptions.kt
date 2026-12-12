package com.yhchat.canary.ui.components

import androidx.compose.ui.graphics.Color
import com.google.gson.GsonBuilder
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.Strictness
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import java.io.StringReader

internal data class KoalaDatum(val name: String, val value: Float, val x: Float, val color: Color?)
internal data class KoalaSeries(val type: String, val name: String, val data: List<KoalaDatum>, val color: Color?, val inner: Float, val outer: Float, val centerX: Float, val centerY: Float)
internal data class KoalaEChartsOption(val title: String, val subtitle: String, val titleColor: Color?, val background: Color?, val legendColor: Color?, val legend: Boolean, val categories: List<String>, val series: List<KoalaSeries>, val warnings: List<String>)

private fun JsonObject.text(key: String, default: String = ""): String = get(key)?.takeIf { it.isJsonPrimitive }?.asString ?: default
private fun JsonObject.obj(key: String): JsonObject? = get(key)?.takeIf { it.isJsonObject }?.asJsonObject
private fun JsonElement.finiteNumber(label: String): Float {
    require(isJsonPrimitive && asJsonPrimitive.isNumber) { "$label 必须是 JSON 数字" }
    val number = asDouble
    require(number.isFinite() && kotlin.math.abs(number) <= 1e20) { "$label 必须是有限且绝对值不超过 1e20 的数字" }
    return number.toFloat()
}
private fun colorValue(value: String?): Color? {
    if (value.isNullOrBlank()) return null
    return runCatching {
        val normalized = if (value.matches(Regex("#[0-9a-fA-F]{3}"))) "#" + value.drop(1).flatMap { listOf(it, it) }.joinToString("") else value
        Color(android.graphics.Color.parseColor(normalized))
    }.getOrElse { throw IllegalArgumentException("不支持的颜色：$value（请使用 #RRGGBB 或颜色名称）") }
}

/** Fixed subset adapter, not an ECharts JS interpreter. Reject syntax before mapping. */
internal fun parseKoalaECharts(source: String): KoalaEChartsOption {
    require(source.length <= 100_000) { "图表 JSON 超过 100000 字符" }
    var quote = false
    var escaped = false
    var depth = 0
    source.forEach { ch ->
        if (quote) {
            if (escaped) escaped = false else if (ch == '\\') escaped = true else if (ch == '"') quote = false
        } else when (ch) {
            '"' -> quote = true
            '{', '[' -> { depth++; require(depth <= 40) { "JSON 嵌套超过 40 层" } }
            '}', ']' -> depth--
        }
    }
    val reader = JsonReader(StringReader(source)).apply { strictness = Strictness.STRICT }
    val gson = GsonBuilder().setStrictness(Strictness.STRICT).create()
    val tree = reader.use {
        val result = gson.fromJson<JsonElement>(it, JsonElement::class.java)
        require(it.peek() == JsonToken.END_DOCUMENT) { "JSON 后存在多余内容" }
        result
    }
    require(tree != null && tree.isJsonObject) { "图表配置必须是严格 JSON 对象" }
    val root = tree.asJsonObject
    val warnings = linkedSetOf<String>()
    fun warnUnknown(obj: JsonObject, allowed: Set<String>, path: String) {
        obj.keySet().filter { it !in allowed }.forEach { warnings.add("未映射选项：$path$it") }
    }
    warnUnknown(root, setOf("title", "backgroundColor", "legend", "series", "xAxis", "yAxis", "color", "tooltip"), "")
    if (root.has("tooltip")) warnings.add("tooltip 使用原生点击/数据列表展示；自定义 formatter 不执行")
    val title = root.obj("title") ?: JsonObject()
    warnUnknown(title, setOf("text", "subtext", "textStyle", "x", "left"), "title.")
    if (title.has("x") || title.has("left")) warnings.add("title 统一置于图表顶部，位置选项不复刻")
    title.obj("textStyle")?.let { warnUnknown(it, setOf("color"), "title.textStyle.") }
    val legend = root.obj("legend") ?: JsonObject()
    warnUnknown(legend, setOf("show", "textStyle", "data", "orient", "left", "top"), "legend.")
    if (legend.has("orient") || legend.has("left") || legend.has("top")) warnings.add("legend 使用原生纵向图例，定位选项不复刻")
    if (legend.has("data")) warnings.add("legend.data 暂按实际数据生成，不用于筛选或重排")
    legend.obj("textStyle")?.let { warnUnknown(it, setOf("color"), "legend.textStyle.") }
    val xAxis = root.obj("xAxis") ?: JsonObject()
    val yAxis = root.obj("yAxis") ?: JsonObject()
    require(root.get("xAxis")?.isJsonArray != true && root.get("yAxis")?.isJsonArray != true) { "暂不支持多坐标轴" }
    require(xAxis.text("type", "category") in setOf("category", "value")) { "xAxis 仅支持 category/value" }
    require(yAxis.text("type", "value") == "value") { "yAxis 仅支持 value" }
    warnUnknown(xAxis, setOf("type", "data"), "xAxis.")
    warnUnknown(yAxis, setOf("type"), "yAxis.")
    val categories = xAxis.get("data")?.takeIf { it.isJsonArray }?.asJsonArray?.map { it.asString }.orEmpty()
    require(categories.size <= 1000) { "分类数量超过 1000" }
    val palette = root.get("color")?.takeIf { it.isJsonArray }?.asJsonArray?.map { colorValue(it.asString) }.orEmpty()
    val rawSeries = root.get("series") ?: error("缺少 series")
    val seriesObjects = if (rawSeries.isJsonArray) rawSeries.asJsonArray.toList() else listOf(rawSeries)
    require(seriesObjects.size in 1..8) { "series 数量须为 1–8" }
    var pointCount = 0
    val series = seriesObjects.mapIndexed { seriesIndex, element ->
        require(element.isJsonObject) { "series 必须包含对象" }
        val item = element.asJsonObject
        val type = item.text("type")
        require(type in setOf("pie", "line", "bar")) { "暂不支持 series.type=$type；可用 pie/line/bar" }
        require(!item.has("stack")) { "暂不支持 stack 堆叠，请移除后显示独立系列" }
        warnUnknown(item, setOf("type", "name", "data", "itemStyle", "lineStyle", "radius", "center", "smooth", "label", "emphasis"), "series[$seriesIndex].")
        if (item.has("smooth")) warnings.add("smooth 暂按直线连接")
        if (item.has("label")) warnings.add("label 使用原生标签，格式选项不复刻")
        if (item.has("emphasis")) warnings.add("emphasis 阴影等效果尚未映射")
        val itemStyle = item.obj("itemStyle") ?: JsonObject()
        warnUnknown(itemStyle, setOf("color"), "series[$seriesIndex].itemStyle.")
        val lineStyle = item.obj("lineStyle") ?: JsonObject()
        warnUnknown(lineStyle, setOf("color"), "series[$seriesIndex].lineStyle.")
        val rawData = item.get("data")
        require(rawData?.isJsonArray == true) { "series.data 必须是数组" }
        pointCount += rawData.asJsonArray.size()
        require(pointCount <= 2000 && rawData.asJsonArray.size() > 0) { "图表数据须非空且总数不超过 2000" }
        val data = rawData.asJsonArray.mapIndexed { index, raw ->
            val obj = raw.takeIf { it.isJsonObject }?.asJsonObject
            if (obj != null) warnUnknown(obj, setOf("name", "value", "itemStyle"), "data[$index].")
            val entry = obj?.get("value") ?: raw
            val pair = entry.takeIf { it.isJsonArray }?.asJsonArray
            require(pair == null || (pair.size() == 2 && type != "pie" && categories.isEmpty() && xAxis.text("type", "category") == "value")) { "坐标数据仅支持 value 轴的 [x,y]" }
            val value = (pair?.get(1) ?: entry).finiteNumber("data[$index].value")
            if (type == "pie") require(value >= 0f) { "饼图数值不能为负数" }
            val x = pair?.get(0)?.finiteNumber("data[$index].x") ?: index.toFloat()
            require(kotlin.math.abs(x) <= 1_000_000f) { "x 坐标绝对值不能超过 1000000" }
            val datumStyle = obj?.obj("itemStyle") ?: JsonObject()
            warnUnknown(datumStyle, setOf("color"), "data[$index].itemStyle.")
            if (type != "pie" && datumStyle.has("color")) warnings.add("直角坐标数据项颜色暂使用系列颜色")
            KoalaDatum(obj?.text("name")?.ifBlank { null } ?: categories.getOrNull(index) ?: (index + 1).toString(), value, x,
                colorValue(datumStyle.text("color")) ?: if (type == "pie") palette.getOrNull(index % palette.size.coerceAtLeast(1)) else null)
        }
        if (type == "pie") require(data.sumOf { it.value.toDouble() } > 0) { "饼图总值必须大于零" }
        if (categories.isNotEmpty() && type != "pie") require(data.size == categories.size) { "分类轴标签数量必须与数据数量一致" }
        fun fraction(element: JsonElement?, default: Float): Float {
            if (element == null) return default
            val string = element.asString
            require(string.endsWith('%')) { "radius/center 当前仅支持百分比" }
            return (string.dropLast(1).toFloatOrNull()?.div(100f) ?: error("百分比无效")).also {
                require(it.isFinite() && it in 0f..1f) { "百分比须为 0%–100%" }
            }
        }
        if (type != "pie" && (item.has("radius") || item.has("center"))) warnings.add("radius/center 仅映射饼图")
        val radius = item.get("radius")
        val radii = radius?.takeIf { it.isJsonArray }?.asJsonArray
        require(radii == null || radii.size() == 2) { "radius 数组须为 [内半径,外半径]" }
        val inner = if (radii != null) fraction(radii[0], 0f) else 0f
        val outer = fraction(radii?.get(1) ?: radius, 0.75f)
        require(outer > 0 && inner < outer) { "radius 必须满足 0 ≤ 内半径 < 外半径" }
        val center = item.get("center")?.takeIf { it.isJsonArray }?.asJsonArray
        require(!item.has("center") || center?.size() == 2) { "center 须为两个百分比" }
        val cx = fraction(center?.get(0), .5f)
        val cy = fraction(center?.get(1), .5f)
        KoalaSeries(type, item.text("name", "系列 ${seriesIndex + 1}"), data,
            colorValue(itemStyle.text("color").ifBlank { lineStyle.text("color") }) ?: if (type != "pie") palette.getOrNull(seriesIndex % palette.size.coerceAtLeast(1)) else null, inner, outer, cx, cy)
    }
    require(series.none { it.type == "pie" } || series.size == 1) { "饼图目前仅支持单系列，不能与直角坐标图混合" }
    return KoalaEChartsOption(title.text("text"), title.text("subtext"), colorValue(title.obj("textStyle")?.text("color")),
        colorValue(root.text("backgroundColor")), colorValue(legend.obj("textStyle")?.text("color")),
        legend.get("show")?.asBoolean != false, categories, series, warnings.toList())
}
