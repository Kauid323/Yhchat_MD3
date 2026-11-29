package com.yhchat.canary.ui.components.htmltext

/** All dimensions are CSS pixels (mapped to dp by the native renderer). */
internal data class CssLengthContext(
    val viewportWidthDp: Float? = null,
    val viewportHeightDp: Float? = null,
    val fontSizeDp: Float = 16f,
    val rootFontSizeDp: Float = 16f
)

/** Bounded CSS math with dimensional checking; unresolved percentages are deliberately rejected. */
internal fun parseCssLengthMath(source: String, context: CssLengthContext): Float? {
    if (source.length > 4096) return null
    val trimmed = source.trim()
    val function = Regex("(?i)^(calc|min|max|clamp)\\(").containsMatchIn(trimmed)
    if (!function && !trimmed.matches(Regex("(?i)[+-]?(?:[0-9]+(?:\\.[0-9]*)?|\\.[0-9]+)(?:e[+-]?[0-9]+)?(?:px|dp|sp|pt|rem|em|vw|vh|vmin|vmax)?"))) return null
    return try {
        val parser = CssMathParser(source, context)
        val result = parser.parse()
        // Retain the renderer's legacy unitless pixel convention only for a bare literal.
        if (!result.length && result.value != 0.0 && !source.trim().matches(Regex("[+-]?(?:[0-9]+(?:\\.[0-9]*)?|\\.[0-9]+)(?:[eE][+-]?[0-9]+)?"))) null
        else result.value.toFloat().takeIf { it.isFinite() }
    } catch (_: InvalidCssMath) { null }
}

private class InvalidCssMath : RuntimeException()
private data class CssMathValue(val value: Double, val length: Boolean)
private class CssMathParser(private val source: String, private val context: CssLengthContext) {
    private var index = 0
    private var operations = 0
    private fun fail(): Nothing = throw InvalidCssMath()
    private fun check(value: Double, length: Boolean): CssMathValue {
        if (++operations > 1024 || !value.isFinite() || kotlin.math.abs(value) > 1e9) fail()
        return CssMathValue(value, length)
    }
    private fun spaces() { while (index < source.length && source[index].isWhitespace()) index++ }
    fun parse(): CssMathValue {
        spaces()
        val result = expression(0)
        spaces()
        if (index != source.length) fail()
        return result
    }
    private fun expression(depth: Int): CssMathValue {
        var left = product(depth)
        while (true) {
            spaces()
            val operator = source.getOrNull(index)
            if (operator != '+' && operator != '-') return left
            index++
            val right = product(depth)
            if (left.length != right.length) fail()
            left = check(if (operator == '+') left.value + right.value else left.value - right.value, left.length)
        }
    }
    private fun product(depth: Int): CssMathValue {
        var left = atom(depth)
        while (true) {
            spaces()
            val operator = source.getOrNull(index)
            if (operator != '*' && operator != '/') return left
            index++
            val right = atom(depth)
            left = if (operator == '*') {
                if (left.length && right.length) fail()
                check(left.value * right.value, left.length || right.length)
            } else {
                if (right.length || right.value == 0.0) fail()
                check(left.value / right.value, left.length)
            }
        }
    }
    private fun atom(depth: Int): CssMathValue {
        if (depth > 32 || ++operations > 1024) fail()
        spaces()
        val character = source.getOrNull(index) ?: fail()
        if (character == '+' || character == '-') {
            index++
            val value = atom(depth + 1)
            return check(if (character == '-') -value.value else value.value, value.length)
        }
        if (character == '(') {
            index++
            val value = expression(depth + 1)
            spaces()
            if (source.getOrNull(index++) != ')') fail()
            return value
        }
        if (character.isLetter()) {
            val start = index
            while (source.getOrNull(index)?.isLetter() == true) index++
            val name = source.substring(start, index).lowercase()
            if (source.getOrNull(index++) != '(' || name !in setOf("calc", "min", "max", "clamp")) fail()
            val args = mutableListOf<CssMathValue>()
            while (true) {
                if (args.size >= 64) fail()
                args.add(expression(depth + 1))
                spaces()
                when (source.getOrNull(index++)) { ')' -> break; ',' -> Unit; else -> fail() }
            }
            if (args.any { it.length != args.first().length }) fail()
            val value = when (name) {
                "calc" -> { if (args.size != 1) fail(); args[0].value }
                "min" -> args.minOf { it.value }
                "max" -> args.maxOf { it.value }
                else -> { if (args.size != 3) fail(); maxOf(args[0].value, minOf(args[1].value, args[2].value)) }
            }
            return check(value, args[0].length)
        }
        val start = index
        while (source.getOrNull(index)?.isDigit() == true) index++
        if (source.getOrNull(index) == '.') { index++; while (source.getOrNull(index)?.isDigit() == true) index++ }
        if (index == start) fail()
        if (source.getOrNull(index) in listOf('e', 'E')) {
            var end = index + 1
            if (source.getOrNull(end) in listOf('+', '-')) end++
            if (source.getOrNull(end)?.isDigit() == true) {
                index = end + 1
                while (source.getOrNull(index)?.isDigit() == true) index++
            }
        }
        val number = source.substring(start, index).toDoubleOrNull() ?: fail()
        val unitStart = index
        while (source.getOrNull(index)?.isLetter() == true) index++
        val unit = source.substring(unitStart, index).lowercase()
        fun finite(value: Float?): Double = value?.takeIf { it.isFinite() && it >= 0f }?.toDouble() ?: fail()
        val scale = when (unit) {
            "" -> 1.0
            "px", "dp", "sp" -> 1.0
            "pt" -> 4.0 / 3.0
            "em" -> finite(context.fontSizeDp)
            "rem" -> finite(context.rootFontSizeDp)
            "vw" -> finite(context.viewportWidthDp) / 100.0
            "vh" -> finite(context.viewportHeightDp) / 100.0
            "vmin" -> minOf(finite(context.viewportWidthDp), finite(context.viewportHeightDp)) / 100.0
            "vmax" -> maxOf(finite(context.viewportWidthDp), finite(context.viewportHeightDp)) / 100.0
            else -> fail()
        }
        return check(number * scale, unit.isNotEmpty())
    }
}

/** Whitespace at the top level only, retaining calc/min/max/clamp expressions as one token. */
internal fun splitCssLengthTokens(value: String): List<String> =
    splitCssTopLevel(value.replace('\t', ' ').replace('\n', ' ').replace('\r', ' '), ' ')
        .map { it.trim() }.filter { it.isNotEmpty() }
