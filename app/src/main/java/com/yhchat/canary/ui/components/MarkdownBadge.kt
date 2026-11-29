package com.yhchat.canary.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.google.gson.GsonBuilder
import com.google.gson.JsonElement
import com.google.gson.Strictness
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import java.io.StringReader

private data class MarkdownBadgeOptions(val text: String, val type: String)
private val badgeTypes = setOf("tip", "info", "note", "warning", "danger", "important", "caution")

/** Only the static Badge component is mapped to Compose; other component names stay visible. */
@Composable
internal fun MarkdownComponentFence(info: String, source: String) {
    val parsed = remember(info, source) { runCatching { parseMarkdownBadge(info, source) } }
    val badge = parsed.getOrNull()
    if (badge == null) {
        Column {
            Text(
                "组件未渲染：${parsed.exceptionOrNull()?.message ?: "配置无效"}",
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall
            )
            SelectionContainer {
                Text(
                    text = source.take(16 * 1024),
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    softWrap = false
                )
            }
        }
        return
    }
    val scheme = MaterialTheme.colorScheme
    val (background, foreground) = when (badge.type) {
        "danger", "caution" -> scheme.errorContainer to scheme.onErrorContainer
        "warning", "important" -> scheme.tertiaryContainer to scheme.onTertiaryContainer
        "info", "note" -> scheme.secondaryContainer to scheme.onSecondaryContainer
        else -> scheme.primaryContainer to scheme.onPrimaryContainer
    }
    Surface(color = background, contentColor = foreground, shape = RoundedCornerShape(6.dp)) {
        Text(badge.text, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp))
    }
}

private fun parseMarkdownBadge(info: String, source: String): MarkdownBadgeOptions {
    val parts = info.trim().split(Regex("\\s+"))
    require(parts.size == 2 && parts[0] == "component" && parts[1] == "Badge") {
        "当前原生 component 仅支持 Badge，其他组件保留源码"
    }
    require(source.length <= 16 * 1024) { "Badge 配置超过 16384 字符" }
    val values = if (source.trimStart().startsWith('{')) parseBadgeJson(source) else parseBadgeYaml(source)
    require(values.keys.all { it == "text" || it == "type" }) { "Badge 仅支持静态 text/type 属性" }
    val text = values["text"] ?: error("Badge 缺少字符串 text")
    require(text.length <= 2048) { "Badge text 超过 2048 字符" }
    val type = values["type"] ?: "tip"
    require(type in badgeTypes) { "不支持的 Badge type：$type" }
    return MarkdownBadgeOptions(text, type)
}

private fun parseBadgeJson(source: String): Map<String, String> {
    // Even rejected nested objects must not cause an unbounded recursive Gson parse.
    var quoted = false
    var escaped = false
    var depth = 0
    source.forEach { char ->
        if (quoted) {
            if (escaped) escaped = false else if (char == '\\') escaped = true else if (char == '"') quoted = false
        } else when (char) {
            '"' -> quoted = true
            '{', '[' -> { depth++; require(depth <= 8) { "Badge JSON 嵌套过深" } }
            '}', ']' -> depth--
        }
    }
    val gson = GsonBuilder().setStrictness(Strictness.STRICT).create()
    return JsonReader(StringReader(source)).use { reader ->
        reader.strictness = Strictness.STRICT
        val root = gson.fromJson<JsonElement>(reader, JsonElement::class.java)
        require(reader.peek() == JsonToken.END_DOCUMENT) { "Badge JSON 后存在多余内容" }
        require(root != null && root.isJsonObject) { "Badge 配置必须是 JSON 对象" }
        root.asJsonObject.entrySet().associate { (key, value) ->
            require(value.isJsonPrimitive && value.asJsonPrimitive.isString) { "Badge $key 必须是字符串" }
            key to value.asString
        }
    }
}

/** A deliberately limited YAML mapping of string scalars, not a general YAML interpreter. */
private fun parseBadgeYaml(source: String): Map<String, String> {
    val values = linkedMapOf<String, String>()
    source.lineSequence().forEach { rawLine ->
        val line = rawLine.trim()
        if (line.isEmpty() || line.startsWith('#')) return@forEach
        require(!rawLine.startsWith(' ') && !rawLine.startsWith('\t')) { "Badge YAML 仅支持顶层字符串标量" }
        val colon = line.indexOf(':')
        require(colon > 0) { "Badge YAML 需使用 text: 内容 / type: tip" }
        val key = line.substring(0, colon).trim()
        require(key == "text" || key == "type") { "Badge 不支持属性：$key" }
        require(key !in values) { "Badge YAML 属性重复：$key" }
        val raw = line.substring(colon + 1).trim()
        require(raw.isNotEmpty()) { "Badge YAML $key 缺少值，请用引号表示空字符串" }
        values[key] = badgeYamlScalar(raw)
    }
    return values
}

private fun badgeYamlScalar(raw: String): String {
    if (raw.startsWith('"')) {
        var end = 1
        while (end < raw.length) {
            if (raw[end] == '\\') { end += 2; continue }
            if (raw[end] == '"') break
            end++
        }
        require(end < raw.length) { "Badge YAML 字符串未闭合" }
        require(raw.substring(end + 1).trim().let { it.isEmpty() || it.startsWith('#') }) { "Badge YAML 引号后有非注释内容" }
        return parseBadgeJson("{\"text\":" + raw.substring(0, end + 1) + "}").getValue("text")
    }
    if (raw.startsWith('\'')) {
        val output = StringBuilder()
        var cursor = 1
        while (cursor < raw.length) {
            if (raw[cursor] == '\'') {
                if (raw.getOrNull(cursor + 1) == '\'') { output.append('\''); cursor += 2; continue }
                require(raw.substring(cursor + 1).trim().let { it.isEmpty() || it.startsWith('#') }) { "Badge YAML 引号后有非注释内容" }
                return output.toString()
            }
            output.append(raw[cursor++])
        }
        error("Badge YAML 字符串未闭合")
    }
    val value = raw.replace(Regex("\\s+#.*$"), "").trimEnd()
    require(value.firstOrNull() !in listOf('|', '>', '[', '{', '&', '*', '!') && ": " !in value) {
        "Badge YAML 仅支持简单字符串，不支持块、对象、数组、标签或别名"
    }
    require(value.lowercase() !in setOf("null", "~", "true", "false") && value.toDoubleOrNull() == null) {
        "Badge YAML text/type 必须是字符串；数字或布尔文本请加引号"
    }
    return value
}
