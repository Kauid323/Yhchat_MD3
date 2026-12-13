package com.yhchat.canary.ui.components.htmltext

import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RenderEffect as AndroidRenderEffect
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.tan

/** Applies to the painted box, excluding outer margins, without changing layout. */
internal fun Modifier.htmlVisualEffects(declarations: Map<String, String>): Modifier {
    val transforms = parseEffectList(declarations["transform"], ::parseTransform)
    val filters = parseEffectList(declarations["filter"], ::parseFilter)
    val clip = parseEffectList(declarations["clip-path"], ::parseClip).singleOrNull()
    if (transforms.isEmpty() && filters.isEmpty() && clip == null) return this

    val nativeFilters = Build.VERSION.SDK_INT >= 31
    val paintedBox = if (transforms.isEmpty() && clip == null && nativeFilters) this else drawWithCache {
        val width = size.width
        val height = size.height
        val pixelDensity = density
        val clipPath = clip?.path(width, height, pixelDensity)
        val legacyPaints = if (nativeFilters) emptyList() else filters.asReversed().mapNotNull { filter ->
            filter.colorFilter()?.let { color -> Paint().apply { colorFilter = color } }
        }
        onDrawWithContent {
            val canvas = drawContext.canvas.nativeCanvas
            val save = canvas.save()
            try {
                if (transforms.isNotEmpty()) {
                    // Canvas concatenates in CSS order around the border-box center.
                    canvas.translate(width / 2f, height / 2f)
                    for (transform in transforms) when (transform) {
                        is VisualTransform.Rotate -> canvas.rotate(transform.degrees)
                        is VisualTransform.Scale -> canvas.scale(transform.x, transform.y)
                        is VisualTransform.SkewX -> canvas.skew(transform.factor, 0f)
                        is VisualTransform.TranslateY -> canvas.translate(0f, transform.offset.pixels(height, pixelDensity))
                    }
                    canvas.translate(-width / 2f, -height / 2f)
                }
                clipPath?.let { canvas.clipPath(it) }
                // Restoring the nested layers applies color filters left to right.
                for (paint in legacyPaints) canvas.saveLayer(null, paint)
                drawContent()
            } finally {
                canvas.restoreToCount(save)
            }
        }
    }
    // Clip the output of the filter layer rather than clipping its input.
    return if (nativeFilters && filters.isNotEmpty()) paintedBox.graphicsLayer {
        renderEffect = visualRenderEffect(filters, density)
    } else paintedBox
}

@RequiresApi(31)
private fun visualRenderEffect(filters: List<VisualFilter>, density: Float): RenderEffect? {
    var effect: AndroidRenderEffect? = null
    for (filter in filters) {
        val input = effect
        when (filter) {
            is VisualFilter.Blur -> {
                val radius = (filter.dp * density).coerceAtMost(256f)
                if (radius > 0f) effect = if (input == null) {
                    AndroidRenderEffect.createBlurEffect(radius, radius, Shader.TileMode.DECAL)
                } else {
                    AndroidRenderEffect.createBlurEffect(radius, radius, input, Shader.TileMode.DECAL)
                }
            }
            else -> {
                val color = filter.colorFilter() ?: continue
                effect = if (input == null) AndroidRenderEffect.createColorFilterEffect(color)
                else AndroidRenderEffect.createColorFilterEffect(color, input)
            }
        }
    }
    return effect?.asComposeRenderEffect()
}

private sealed interface VisualTransform {
    data class Rotate(val degrees: Float) : VisualTransform
    data class Scale(val x: Float, val y: Float) : VisualTransform
    data class SkewX(val factor: Float) : VisualTransform
    data class TranslateY(val offset: VisualLength) : VisualTransform
}

private fun parseTransform(name: String, value: String): VisualTransform? = when (name) {
    "rotate" -> parseAngle(value)?.let { VisualTransform.Rotate(it) }
    "scale" -> parseScale(value)
    "skewx" -> parseAngle(value)?.let {
        VisualTransform.SkewX(tan(it.toDouble() * PI / 180.0).toFloat().coerceIn(-1024f, 1024f))
    }
    "translatey" -> parseVisualLength(value)?.let { VisualTransform.TranslateY(it) }
    else -> null
}

private fun parseScale(value: String): VisualTransform.Scale? {
    val args = splitCssTopLevel(value, ',')
    if (args.size !in 1..2) return null
    val x = parseRatio(args[0])?.takeIf { abs(it) <= 100f } ?: return null
    val y = if (args.size == 1) x else parseRatio(args[1])?.takeIf { abs(it) <= 100f } ?: return null
    return VisualTransform.Scale(x, y)
}

private fun parseAngle(value: String): Float? {
    val text = value.trim()
    val degrees = when {
        text.endsWith("deg") -> parseVisualNumber(text.dropLast(3))
        text.endsWith("grad") -> parseVisualNumber(text.dropLast(4))?.times(0.9f)
        text.endsWith("rad") -> parseVisualNumber(text.dropLast(3))?.times(180f / PI.toFloat())
        text.endsWith("turn") -> parseVisualNumber(text.dropLast(4))?.times(360f)
        else -> parseVisualNumber(text)?.takeIf { it == 0f }
    }
    return degrees?.takeIf { it.isFinite() }?.rem(360f)
}

private sealed interface VisualFilter {
    data class Grayscale(val amount: Float) : VisualFilter
    data class Contrast(val amount: Float) : VisualFilter
    data class Blur(val dp: Float) : VisualFilter
}

private fun parseFilter(name: String, value: String): VisualFilter? = when (name) {
    "grayscale" -> (if (value.isBlank()) 1f else parseRatio(value))?.takeIf { it >= 0f }
        ?.let { VisualFilter.Grayscale(it.coerceAtMost(1f)) }
    "contrast" -> (if (value.isBlank()) 1f else parseRatio(value))?.takeIf { it >= 0f }
        ?.let { VisualFilter.Contrast(it.coerceAtMost(100f)) }
    "blur" -> (if (value.isBlank()) VisualLength(0f) else parseVisualLength(value))
        ?.takeIf { !it.percent && it.value >= 0f }?.let { VisualFilter.Blur(it.value) }
    else -> null
}

private fun VisualFilter.colorFilter(): ColorMatrixColorFilter? = when (this) {
    is VisualFilter.Grayscale -> if (amount == 0f) null else {
        val r = 0.2126f * amount
        val g = 0.7152f * amount
        val b = 0.0722f * amount
        val keep = 1f - amount
        ColorMatrixColorFilter(floatArrayOf(
            keep + r, g, b, 0f, 0f,
            r, keep + g, b, 0f, 0f,
            r, g, keep + b, 0f, 0f,
            0f, 0f, 0f, 1f, 0f
        ))
    }
    is VisualFilter.Contrast -> if (amount == 1f) null else {
        val shift = (1f - amount) * 127.5f
        ColorMatrixColorFilter(floatArrayOf(
            amount, 0f, 0f, 0f, shift,
            0f, amount, 0f, 0f, shift,
            0f, 0f, amount, 0f, shift,
            0f, 0f, 0f, 1f, 0f
        ))
    }
    is VisualFilter.Blur -> null
}

private data class VisualLength(val value: Float, val percent: Boolean = false) {
    fun pixels(reference: Float, density: Float): Float = value * (if (percent) reference else density)
}

private val cssVisualNumber = Regex("[+-]?(?:[0-9]+(?:\\.[0-9]*)?|\\.[0-9]+)(?:e[+-]?[0-9]+)?")

private fun parseVisualNumber(value: String): Float? = if (cssVisualNumber.matches(value)) {
    value.toFloatOrNull()?.takeIf { it.isFinite() }
} else null

private fun parseRatio(value: String): Float? {
    val text = value.trim()
    return if (text.endsWith('%')) parseVisualNumber(text.dropLast(1))?.div(100f) else parseVisualNumber(text)
}

private fun parseVisualLength(value: String): VisualLength? {
    val text = value.trim()
    if (text.endsWith('%')) {
        val ratio = parseRatio(text)?.takeIf { abs(it) <= 100f } ?: return null
        return VisualLength(ratio, percent = true)
    }
    val dp = parseCssLengthMath(text, CssLengthContext())?.takeIf { abs(it) <= 10_000f } ?: return null
    if (dp != 0f && parseVisualNumber(text) != null) return null
    return VisualLength(dp)
}

private data class VisualPosition(val x: VisualLength, val y: VisualLength)

private sealed interface VisualClip {
    fun path(width: Float, height: Float, density: Float): Path

    data class Polygon(val points: List<VisualPosition>, val evenOdd: Boolean) : VisualClip {
        override fun path(width: Float, height: Float, density: Float) = Path().apply {
            if (evenOdd) fillType = Path.FillType.EVEN_ODD
            points.forEachIndexed { index, point ->
                val x = point.x.pixels(width, density)
                val y = point.y.pixels(height, density)
                if (index == 0) moveTo(x, y) else lineTo(x, y)
            }
            close()
        }
    }

    data class Inset(val offsets: List<VisualLength>, val corners: List<VisualPosition>?) : VisualClip {
        override fun path(width: Float, height: Float, density: Float) = Path().apply {
            val left = offsets[3].pixels(width, density)
            val top = offsets[0].pixels(height, density)
            val right = width - offsets[1].pixels(width, density)
            val bottom = height - offsets[2].pixels(height, density)
            if (right <= left || bottom <= top) return@apply
            if (corners == null) {
                addRect(left, top, right, bottom, Path.Direction.CW)
            } else {
                val insetWidth = right - left
                val insetHeight = bottom - top
                val radii = FloatArray(8)
                corners.forEachIndexed { index, point ->
                    radii[2 * index] = point.x.pixels(insetWidth, density)
                    radii[2 * index + 1] = point.y.pixels(insetHeight, density)
                }
                val scale = minOf(1f,
                    insetWidth / maxOf(radii[0] + radii[2], radii[4] + radii[6]),
                    insetHeight / maxOf(radii[1] + radii[7], radii[3] + radii[5]))
                for (index in radii.indices) radii[index] *= scale
                addRoundRect(left, top, right, bottom, radii, Path.Direction.CW)
            }
        }
    }
}

private fun parseClip(name: String, args: String): VisualClip? = when (name) {
    "polygon" -> parsePolygon(args)
    "inset" -> parseInset(args)
    else -> null
}

private fun parsePolygon(value: String): VisualClip.Polygon? {
    val args = splitCssTopLevel(value, ',').map { it.trim() }
    val fillRule = args.firstOrNull()?.takeIf { it == "evenodd" || it == "nonzero" }
    val points = if (fillRule == null) args else args.drop(1)
    if (points.size !in 3..128) return null
    return VisualClip.Polygon(points.map { point ->
        val coords = splitCssLengthTokens(point)
        if (coords.size != 2) return null
        VisualPosition(parseVisualLength(coords[0]) ?: return null, parseVisualLength(coords[1]) ?: return null)
    }, evenOdd = fillRule == "evenodd")
}

private fun parseInset(value: String): VisualClip.Inset? {
    val tokens = splitCssLengthTokens(value)
    val round = tokens.indexOf("round")
    val offsets = parseFourLengths(if (round < 0) tokens else tokens.take(round)) ?: return null
    if (round < 0) return VisualClip.Inset(offsets, null)
    val axes = splitCssTopLevel(tokens.drop(round + 1).joinToString(" "), '/')
    if (axes.size !in 1..2) return null
    val xs = parseFourLengths(splitCssLengthTokens(axes[0])) ?: return null
    val ys = if (axes.size == 1) xs else parseFourLengths(splitCssLengthTokens(axes[1])) ?: return null
    if (xs.any { it.value < 0f } || ys.any { it.value < 0f }) return null
    return VisualClip.Inset(offsets, xs.zip(ys, ::VisualPosition))
}

private fun parseFourLengths(tokens: List<String>): List<VisualLength>? {
    if (tokens.size !in 1..4) return null
    val values = tokens.map { parseVisualLength(it) ?: return null }
    return listOf(values[0], values.getOrElse(1) { values[0] },
        values.getOrElse(2) { values[0] }, values.getOrElse(3) { values.getOrElse(1) { values[0] } })
}

private fun <T> parseEffectList(value: String?, parseFunction: (String, String) -> T?): List<T> {
    if (value.isNullOrBlank() || value.length > 4096) return emptyList()
    val text = value.trim().lowercase()
    val result = mutableListOf<T>()
    var index = 0
    while (index < text.length) {
        if (result.size >= 8) return emptyList()
        val nameStart = index
        while (index < text.length && text[index] in 'a'..'z') index++
        if (index == nameStart || text.getOrNull(index) != '(') return emptyList()
        val name = text.substring(nameStart, index)
        val argsStart = ++index
        var nesting = 1
        while (index < text.length && nesting > 0) {
            when (text[index++]) {
                '(' -> nesting++
                ')' -> nesting--
            }
        }
        if (nesting != 0) return emptyList()
        result += parseFunction(name, text.substring(argsStart, index - 1)) ?: return emptyList()
        while (text.getOrNull(index)?.isWhitespace() == true) index++
    }
    return result
}
