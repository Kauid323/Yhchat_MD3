package com.yhchat.canary.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import com.google.re2j.Matcher

internal data class MtsxStyle(
    val foreground: Color = Color.Unspecified,
    val background: Color = Color.Unspecified,
    val flags: String = "",
    val line: Color = Color.Unspecified,
    val reset: Boolean = false
) {
    fun span(): SpanStyle = SpanStyle(
        color = foreground,
        background = if (reset && background == Color.Unspecified) Color.Transparent else background,
        fontWeight = if ('B' in flags) FontWeight.Bold else if (reset) FontWeight.Normal else null,
        fontStyle = if ('I' in flags) FontStyle.Italic else if (reset) FontStyle.Normal else null,
        textDecoration = when {
            'U' in flags && 'S' in flags -> TextDecoration.Underline + TextDecoration.LineThrough
            'U' in flags -> TextDecoration.Underline
            'S' in flags -> TextDecoration.LineThrough
            reset -> TextDecoration.None
            else -> null
        }
    )
}

internal data class MtsxPalette(val day: MtsxStyle, val night: MtsxStyle) {
    operator fun get(dark: Boolean) = if (dark) night else day

    fun flags(value: String) = MtsxPalette(day.copy(flags = value), night.copy(flags = value))
}

/** Dynamic match colors are validated at import; malformed values in code keep the base style. */
internal class MtsxColor(expression: String, count: Int) {
    private val args = expression.removePrefix("parseColor(").removeSuffix(")").split(',').map { it.trim() }
    val base: String? = args.getOrNull(3)

    init {
        require(expression.endsWith(')') && args.size in 3..4) { "无效的 parseColor" }
        val sources = args.take(2)
        require(sources.any { it.toIntOrNull() != null } && sources.all {
            it == "auto" || it == "_" || (it.toIntOrNull() ?: -1) in 0..count
        }) { "无效的颜色捕获组" }
        require(args[2] in listOf("HEX", "HEXA", "RGB", "RGBA", "ARGB", "RGBX", "XRGB", "RGBf", "RGBAf", "ARGBf", "HSL", "HSLA", "HSV", "HSVA")) {
            "未知颜色格式 ${args[2]}"
        }
    }

    fun apply(match: Matcher, style: MtsxStyle): MtsxStyle {
        fun color(source: String): Color? {
            val index = source.toIntOrNull() ?: return null
            if (match.start(index) < 0 || match.end(index) - match.start(index) > 128) return null
            val value = match.group(index) ?: return null
            return try { parse(value, args[2]) } catch (_: IllegalArgumentException) { null }
        }
        fun contrast(color: Color) = if (color.luminance() > 0.179f) Color.Black else Color.White
        val fg = color(args[0])
        val bg = color(args[1])
        return style.copy(
            foreground = fg ?: if (args[0] == "auto" && bg != null) contrast(bg) else style.foreground,
            background = bg ?: if (args[1] == "auto" && fg != null) contrast(fg) else style.background
        )
    }

    private fun parse(value: String, format: String): Color {
        if (format.startsWith("HEX")) return mtsxHex(value, format == "HEXA")
        val parts = components.findAll(value).map { it.value }.toList()
        val order = format.removeSuffix("f")
        require(parts.size == order.length)
        fun normalized(i: Int): Float {
            val raw = parts[i]
            val f = if (raw.endsWith('%')) raw.dropLast(1).toFloat() / 100 else raw.toFloat()
            require(f in 0f..1f)
            return f
        }
        fun byte(i: Int) = parts[i].toInt().also { require(it in 0..255) } / 255f
        val alpha = when {
            'X' in order -> byte(order.indexOf('X'))
            'A' in order -> normalized(order.indexOf('A'))
            else -> 1f
        }
        if (order.startsWith("HSL")) return Color.hsl(parts[0].toFloat(), normalized(1), normalized(2), alpha)
        if (order.startsWith("HSV")) return Color.hsv(parts[0].toFloat(), normalized(1), normalized(2), alpha)
        fun channel(c: Char) = if (format.endsWith('f')) normalized(order.indexOf(c)) else byte(order.indexOf(c))
        return Color(channel('R'), channel('G'), channel('B'), alpha)
    }

    private companion object {
        val components = Regex("[+-]?(?:[0-9]*\\.)?[0-9]+%?")
    }
}

internal fun mtsxHex(value: String, alphaLast: Boolean = false): Color {
    require(value.length in listOf(3, 4, 6, 8) && value.all { it.isDigit() || it in 'a'..'f' || it in 'A'..'F' }) {
        "无效的颜色 #$value"
    }
    val hex = if (value.length < 5) value.map { "$it$it" }.joinToString("") else value
    val argb = when {
        hex.length == 6 -> "FF$hex"
        alphaLast -> hex.takeLast(2) + hex.dropLast(2)
        else -> hex
    }
    return Color(argb.toLong(16).toInt())
}

internal val mtsxBuiltInStyles = mapOf(
    "default" to "000000 A9B7C6", "string" to "067D17 6A8759",
    "strEscape" to "0037A6 CC7832", "comment" to "8C8C8C 808080",
    "meta" to "9E880D BBB529", "number" to "1750EB 6897BB",
    "keyword" to "0033B3 CC7832", "keyword2" to "800000 AE8ABE",
    "constant" to "871094 9876AA", "type" to "808000 808000",
    "label" to "7050E0 6080B0", "variable" to "1750EB 58908A",
    "operator" to "205060 508090", "propKey" to "083080 CC7832",
    "propVal" to "067D17 6A8759", "tagName" to "0030B3 E8BF6A",
    "attrName" to "174AD4 BABABA", "namespace" to "871094 9876AA",
    "error" to "F50000 BC3F3C"
).mapValues { (_, pair) ->
    MtsxPalette(MtsxStyle(mtsxHex(pair.take(6))), MtsxStyle(mtsxHex(pair.takeLast(6))))
}
