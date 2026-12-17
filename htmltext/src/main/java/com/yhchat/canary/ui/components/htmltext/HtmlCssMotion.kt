package com.yhchat.canary.ui.components.htmltext

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import kotlin.coroutines.coroutineContext
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.tan

/** Offsets are fractions in [0, 1]; duplicate offsets cascade in stylesheet order. */
data class HtmlCssKeyframe(val offset: Float, val declarations: Map<String, String>)

internal val LocalHtmlCssKeyframes = staticCompositionLocalOf<Map<String, List<HtmlCssKeyframe>>> { emptyMap() }

/** CSS effects stay on the native painted box. Leaving composition cancels its frame coroutine. */
internal fun Modifier.htmlCssMotion(declarations: Map<String, String>): Modifier = composed {
    if (declarations.keys.none { it == "animation" || it.startsWith("animation-") || it == "transition" || it.startsWith("transition-") }) {
        val opacity = htmlCssOpacity(declarations["opacity"])
        val effects = this.htmlVisualEffects(declarations)
        return@composed if (opacity == 1f) effects else effects.graphicsLayer { alpha = opacity }
    }
    val keyframes = LocalHtmlCssKeyframes.current
    val controller = remember { HtmlCssMotionController() }
    var value by remember { mutableStateOf(HtmlCssMotionSample(htmlCssOpacity(declarations["opacity"]), parseHtmlCssTransform(declarations["transform"]), false)) }
    LaunchedEffect(declarations, keyframes) {
        controller.update(declarations, keyframes)
        val scale = coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f
        if (scale <= 0f) controller.finishForReducedMotion()
        value = controller.sample()
        if (value.active) {
            var previous = withFrameNanos { it }
            while (value.active) {
                val now = withFrameNanos { it }
                val currentScale = coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f
                if (currentScale <= 0f) controller.finishForReducedMotion()
                else controller.advance((now - previous).coerceAtLeast(0L) / 1_000_000.0 / currentScale)
                previous = now
                value = controller.sample()
            }
        }
    }
    val effects = this.htmlVisualEffects(declarations, value.transform)
    if (value.opacity == 1f) effects else effects.graphicsLayer { alpha = value.opacity }
}

internal fun htmlCssOpacity(value: String?): Float {
    val raw = value?.trim() ?: return 1f
    val number = if (raw.endsWith('%')) raw.dropLast(1).toFloatOrNull()?.div(100f) else raw.toFloatOrNull()
    return number?.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 1f
}

/** Affine matrix in CSS order: x'=a*x+c*y+tx, y'=b*x+d*y+ty. No Android dependency. */
internal data class HtmlCssMatrix(
    val a: Float = 1f, val b: Float = 0f, val c: Float = 0f,
    val d: Float = 1f, val tx: Float = 0f, val ty: Float = 0f
) {
    operator fun times(right: HtmlCssMatrix) = HtmlCssMatrix(
        a * right.a + c * right.b, b * right.a + d * right.b,
        a * right.c + c * right.d, b * right.c + d * right.d,
        a * right.tx + c * right.ty + tx, b * right.tx + d * right.ty + ty
    )
}

internal data class HtmlCssLength(val px: Float = 0f, val fraction: Float = 0f) {
    fun pixels(reference: Float, density: Float) = px * density + fraction * reference
    fun mix(other: HtmlCssLength, progress: Float) = HtmlCssLength(mix(px, other.px, progress), mix(fraction, other.fraction, progress))
}

internal sealed interface HtmlCssTransform {
    fun matrix(width: Float, height: Float, density: Float): HtmlCssMatrix
    data class Operations(val values: List<HtmlCssTransformOperation> = emptyList()) : HtmlCssTransform {
        override fun matrix(width: Float, height: Float, density: Float) = values.fold(HtmlCssMatrix()) { matrix, operation ->
            matrix * operation.matrix(width, height, density)
        }
    }
    data class Interpolated(val from: HtmlCssTransform, val to: HtmlCssTransform, val progress: Float) : HtmlCssTransform {
        override fun matrix(width: Float, height: Float, density: Float): HtmlCssMatrix =
            mixHtmlCssMatrices(from.matrix(width, height, density), to.matrix(width, height, density), progress)
    }
}

internal sealed interface HtmlCssTransformOperation {
    fun matrix(width: Float, height: Float, density: Float): HtmlCssMatrix
    data class Translate(val x: HtmlCssLength, val y: HtmlCssLength) : HtmlCssTransformOperation {
        override fun matrix(width: Float, height: Float, density: Float) = HtmlCssMatrix(tx = x.pixels(width, density), ty = y.pixels(height, density))
    }
    data class Scale(val x: Float, val y: Float) : HtmlCssTransformOperation {
        override fun matrix(width: Float, height: Float, density: Float) = HtmlCssMatrix(a = x, d = y)
    }
    data class Rotate(val degrees: Float) : HtmlCssTransformOperation {
        override fun matrix(width: Float, height: Float, density: Float): HtmlCssMatrix {
            val radians = degrees * PI / 180.0
            return HtmlCssMatrix(cos(radians).toFloat(), sin(radians).toFloat(), -sin(radians).toFloat(), cos(radians).toFloat())
        }
    }
    data class Skew(val x: Float, val y: Float) : HtmlCssTransformOperation {
        override fun matrix(width: Float, height: Float, density: Float) = HtmlCssMatrix(
            c = tan(x * PI / 180.0).toFloat(), b = tan(y * PI / 180.0).toFloat())
    }
    data class Matrix(val value: HtmlCssMatrix) : HtmlCssTransformOperation {
        override fun matrix(width: Float, height: Float, density: Float) = value.copy(tx = value.tx * density, ty = value.ty * density)
    }
}

private fun cssMotionLength(raw: String): HtmlCssLength? {
    val text = raw.trim().lowercase()
    if (text.endsWith('%')) return text.dropLast(1).toFloatOrNull()?.takeIf { it.isFinite() }?.let { HtmlCssLength(fraction = it / 100f) }
    if (text.startsWith("calc(") && text.contains('%') && !Regex("(?:min|max|clamp)\\(").containsMatchIn(text)) {
        val percentage = Regex("([+-]?(?:[0-9]+(?:\\.[0-9]*)?|\\.[0-9]+)(?:e[+-]?[0-9]+)?)%")
        fun at(reference: Float) = parseCssLengthMath(percentage.replace(text) { match ->
            ((match.groupValues[1].toFloatOrNull() ?: return@replace "invalid") * reference / 100f).toString() + "px"
        }, CssLengthContext())
        val zero = at(0f) ?: return null
        val hundred = at(100f) ?: return null
        return HtmlCssLength(zero, (hundred - zero) / 100f)
    }
    // Nonzero unitless lengths are invalid CSS transforms.
    if (text.toFloatOrNull()?.let { it != 0f } == true) return null
    return parseCssLengthMath(text, CssLengthContext())?.let { HtmlCssLength(px = it) }
}

internal fun htmlCssTransformOrigin(raw: String?, width: Float, height: Float, density: Float): Pair<Float, Float> {
    val values = raw?.trim()?.lowercase()?.let(::splitCssLengthTokens) ?: emptyList()
    if (values.isEmpty() || values.size > 3) return width / 2f to height / 2f
    var x = values[0]
    var y = values.getOrNull(1) ?: "center"
    if (x in setOf("top", "bottom") || y in setOf("left", "right")) { val first = x; x = y; y = first }
    fun coordinate(value: String, reference: Float, horizontal: Boolean): Float? = when (value) {
        "center" -> reference / 2f
        if (horizontal) "left" else "top" -> 0f
        if (horizontal) "right" else "bottom" -> reference
        else -> cssMotionLength(value)?.pixels(reference, density)
    }
    val left = coordinate(x, width, true)
    val top = coordinate(y, height, false)
    val z = values.getOrNull(2)?.let(::cssMotionLength)
    return if (left == null || top == null || (values.size == 3 && (z == null || z.fraction != 0f))) width / 2f to height / 2f else left to top
}

private fun cssMotionNumber(raw: String): Float? = raw.trim().let { text ->
    (if (text.endsWith('%')) text.dropLast(1).toFloatOrNull()?.div(100f) else text.toFloatOrNull())?.takeIf { it.isFinite() }
}

private fun cssMotionAngle(raw: String): Float? {
    val text = raw.trim().lowercase()
    // Preserve complete turns: rotate(0deg) -> rotate(360deg) must visibly spin.
    return when {
        text.endsWith("deg") -> cssMotionNumber(text.dropLast(3))
        text.endsWith("grad") -> cssMotionNumber(text.dropLast(4))?.times(0.9f)
        text.endsWith("rad") -> cssMotionNumber(text.dropLast(3))?.times(180f / PI.toFloat())
        text.endsWith("turn") -> cssMotionNumber(text.dropLast(4))?.times(360f)
        else -> cssMotionNumber(text)?.takeIf { it == 0f }
    }?.takeIf { it.isFinite() }
}

/** Unknown/3D transform functions invalidate the list rather than silently changing transform order. */
internal fun parseHtmlCssTransform(raw: String?): HtmlCssTransform {
    val text = raw?.trim() ?: return HtmlCssTransform.Operations()
    if (text.isEmpty() || text.equals("none", true)) return HtmlCssTransform.Operations()
    val operations = mutableListOf<HtmlCssTransformOperation>()
    var cursor = 0
    fun invalid() = HtmlCssTransform.Operations()
    while (cursor < text.length) {
        while (cursor < text.length && text[cursor].isWhitespace()) cursor++
        if (cursor == text.length) break
        val start = cursor
        while (cursor < text.length && text[cursor].isLetterOrDigit()) cursor++
        val name = text.substring(start, cursor).lowercase()
        if (text.getOrNull(cursor) != '(') return invalid()
        val argsStart = ++cursor
        var depth = 1
        while (cursor < text.length && depth > 0) {
            if (text[cursor] == '(') depth++ else if (text[cursor] == ')') depth--
            if (depth > 0) cursor++
        }
        if (depth != 0) return invalid()
        val content = text.substring(argsStart, cursor++)
        val args = if (splitCssTopLevel(content, ',').size > 1) splitCssTopLevel(content, ',').map { it.trim() } else splitCssLengthTokens(content)
        fun length(index: Int) = args.getOrNull(index)?.let(::cssMotionLength)
        fun number(index: Int) = args.getOrNull(index)?.let(::cssMotionNumber)
        fun angle(index: Int) = args.getOrNull(index)?.let(::cssMotionAngle)
        val zero = HtmlCssLength()
        val operation = when (name) {
            "translate" -> if (args.size in 1..2) length(0)?.let { x -> (if (args.size == 1) zero else length(1))?.let { HtmlCssTransformOperation.Translate(x, it) } } else null
            "translatex" -> if (args.size == 1) length(0)?.let { HtmlCssTransformOperation.Translate(it, zero) } else null
            "translatey" -> if (args.size == 1) length(0)?.let { HtmlCssTransformOperation.Translate(zero, it) } else null
            "translate3d" -> if (args.size == 3 && length(2) == zero) length(0)?.let { x -> length(1)?.let { HtmlCssTransformOperation.Translate(x, it) } } else null
            "scale" -> if (args.size in 1..2) number(0)?.let { x -> (if (args.size == 1) x else number(1))?.let { HtmlCssTransformOperation.Scale(x, it) } } else null
            "scalex" -> if (args.size == 1) number(0)?.let { HtmlCssTransformOperation.Scale(it, 1f) } else null
            "scaley" -> if (args.size == 1) number(0)?.let { HtmlCssTransformOperation.Scale(1f, it) } else null
            "scale3d" -> if (args.size == 3 && number(2) == 1f) number(0)?.let { x -> number(1)?.let { HtmlCssTransformOperation.Scale(x, it) } } else null
            "rotate", "rotatez" -> if (args.size == 1) angle(0)?.let { HtmlCssTransformOperation.Rotate(it) } else null
            "skew" -> if (args.size in 1..2) angle(0)?.let { x -> (if (args.size == 1) 0f else angle(1))?.let { HtmlCssTransformOperation.Skew(x, it) } } else null
            "skewx" -> if (args.size == 1) angle(0)?.let { HtmlCssTransformOperation.Skew(it, 0f) } else null
            "skewy" -> if (args.size == 1) angle(0)?.let { HtmlCssTransformOperation.Skew(0f, it) } else null
            "matrix" -> if (args.size == 6 && args.all { cssMotionNumber(it) != null }) args.map { cssMotionNumber(it)!! }.let { HtmlCssTransformOperation.Matrix(HtmlCssMatrix(it[0], it[1], it[2], it[3], it[4], it[5])) } else null
            else -> null
        } ?: return invalid()
        operations.add(operation)
    }
    return HtmlCssTransform.Operations(operations)
}

internal fun interpolateHtmlCssTransforms(from: HtmlCssTransform, to: HtmlCssTransform, progress: Float): HtmlCssTransform {
    if (progress == 0f || from == to) return from
    if (progress == 1f) return to
    if (from is HtmlCssTransform.Operations && to is HtmlCssTransform.Operations) {
        fun identity(operation: HtmlCssTransformOperation) = when (operation) {
            is HtmlCssTransformOperation.Translate -> HtmlCssTransformOperation.Translate(HtmlCssLength(), HtmlCssLength())
            is HtmlCssTransformOperation.Scale -> HtmlCssTransformOperation.Scale(1f, 1f)
            is HtmlCssTransformOperation.Rotate -> HtmlCssTransformOperation.Rotate(0f)
            is HtmlCssTransformOperation.Skew -> HtmlCssTransformOperation.Skew(0f, 0f)
            is HtmlCssTransformOperation.Matrix -> HtmlCssTransformOperation.Matrix(HtmlCssMatrix())
        }
        val left = if (from.values.isEmpty()) to.values.map(::identity) else from.values
        val right = if (to.values.isEmpty()) from.values.map(::identity) else to.values
        if (left.size == right.size && left.indices.all { left[it]::class == right[it]::class }) {
            return HtmlCssTransform.Operations(left.indices.map { index ->
                val a = left[index]; val b = right[index]
                when {
                    a is HtmlCssTransformOperation.Translate && b is HtmlCssTransformOperation.Translate -> HtmlCssTransformOperation.Translate(a.x.mix(b.x, progress), a.y.mix(b.y, progress))
                    a is HtmlCssTransformOperation.Scale && b is HtmlCssTransformOperation.Scale -> HtmlCssTransformOperation.Scale(mix(a.x, b.x, progress), mix(a.y, b.y, progress))
                    a is HtmlCssTransformOperation.Rotate && b is HtmlCssTransformOperation.Rotate -> HtmlCssTransformOperation.Rotate(mix(a.degrees, b.degrees, progress))
                    a is HtmlCssTransformOperation.Skew && b is HtmlCssTransformOperation.Skew -> HtmlCssTransformOperation.Skew(mix(a.x, b.x, progress), mix(a.y, b.y, progress))
                    else -> return HtmlCssTransform.Interpolated(from, to, progress)
                }
            })
        }
    }
    return HtmlCssTransform.Interpolated(from, to, progress)
}

private data class CssDecomposedMatrix(val x: Float, val y: Float, val rotation: Float, val sx: Float, val sy: Float, val skew: Float)
private fun decompose(matrix: HtmlCssMatrix): CssDecomposedMatrix? {
    var sx = hypot(matrix.a, matrix.b)
    if (sx < 0.000001f) return null
    var a = matrix.a / sx; var b = matrix.b / sx
    var skew = a * matrix.c + b * matrix.d
    var c = matrix.c - a * skew; var d = matrix.d - b * skew
    val sy = hypot(c, d)
    if (sy < 0.000001f) return null
    c /= sy; d /= sy; skew /= sy
    if (a * d - b * c < 0f) { sx = -sx; a = -a; b = -b; skew = -skew }
    return CssDecomposedMatrix(matrix.tx, matrix.ty, atan2(b, a), sx, sy, skew)
}

private fun mixHtmlCssMatrices(from: HtmlCssMatrix, to: HtmlCssMatrix, progress: Float): HtmlCssMatrix {
    val a = decompose(from) ?: return if (progress < 0.5f) from else to
    val b = decompose(to) ?: return if (progress < 0.5f) from else to
    var turn = b.rotation - a.rotation
    if (turn > PI) turn -= (2 * PI).toFloat() else if (turn < -PI) turn += (2 * PI).toFloat()
    val rotation = a.rotation + turn * progress
    val sx = mix(a.sx, b.sx, progress); val sy = mix(a.sy, b.sy, progress)
    val skew = mix(a.skew, b.skew, progress)
    val cosine = cos(rotation); val sine = sin(rotation)
    return HtmlCssMatrix(cosine * sx, sine * sx, (cosine * skew - sine) * sy, (sine * skew + cosine) * sy,
        mix(a.x, b.x, progress), mix(a.y, b.y, progress))
}

private fun mix(a: Float, b: Float, progress: Float) = a + (b - a) * progress

internal sealed interface HtmlCssEasing {
    fun value(progress: Float): Float
    data object Linear : HtmlCssEasing { override fun value(progress: Float) = progress }
    data class Cubic(val x1: Float, val y1: Float, val x2: Float, val y2: Float) : HtmlCssEasing {
        override fun value(progress: Float): Float {
            if (progress <= 0f) return 0f
            if (progress >= 1f) return 1f
            fun curve(t: Float, p1: Float, p2: Float): Float { val rest = 1f - t; return 3f * rest * rest * t * p1 + 3f * rest * t * t * p2 + t * t * t }
            var lo = 0f; var hi = 1f
            repeat(24) { val mid = (lo + hi) / 2; if (curve(mid, x1, x2) < progress) lo = mid else hi = mid }
            return curve((lo + hi) / 2, y1, y2)
        }
    }
    data class Steps(val count: Int, val position: String) : HtmlCssEasing {
        override fun value(progress: Float): Float {
            val jumps = count + when (position) { "jump-none" -> -1; "jump-both" -> 1; else -> 0 }
            var step = floor(progress * count).toInt()
            if (position == "jump-start" || position == "jump-both") step++
            return (step.toFloat() / jumps).coerceIn(0f, 1f)
        }
    }
}

internal fun parseHtmlCssEasing(raw: String): HtmlCssEasing? = when (val text = raw.trim().lowercase()) {
    "linear" -> HtmlCssEasing.Linear
    "ease" -> HtmlCssEasing.Cubic(0.25f, 0.1f, 0.25f, 1f)
    "ease-in" -> HtmlCssEasing.Cubic(0.42f, 0f, 1f, 1f)
    "ease-out" -> HtmlCssEasing.Cubic(0f, 0f, 0.58f, 1f)
    "ease-in-out" -> HtmlCssEasing.Cubic(0.42f, 0f, 0.58f, 1f)
    "step-start" -> HtmlCssEasing.Steps(1, "jump-start")
    "step-end" -> HtmlCssEasing.Steps(1, "jump-end")
    else -> when {
        text.startsWith("cubic-bezier(") && text.endsWith(')') -> splitCssTopLevel(text.substring(13, text.lastIndex), ',').map { it.trim().toFloatOrNull() }.let { values ->
            if (values.size == 4 && values.all { it != null && it.isFinite() } && values[0]!! in 0f..1f && values[2]!! in 0f..1f)
                HtmlCssEasing.Cubic(values[0]!!, values[1]!!, values[2]!!, values[3]!!) else null
        }
        text.startsWith("steps(") && text.endsWith(')') -> splitCssTopLevel(text.substring(6, text.lastIndex), ',').let { values ->
            val count = values.firstOrNull()?.trim()?.toIntOrNull()
            val position = when (val value = values.getOrNull(1)?.trim() ?: "end") { "start" -> "jump-start"; "end" -> "jump-end"; else -> value }
            if (values.size in 1..2 && count != null && count > 0 && (position != "jump-none" || count > 1) && position in setOf("jump-start", "jump-end", "jump-none", "jump-both")) HtmlCssEasing.Steps(count, position) else null
        }
        else -> null
    }
}

internal data class HtmlCssTiming(val durationMs: Double = 0.0, val delayMs: Double = 0.0, val easing: HtmlCssEasing = HtmlCssEasing.Cubic(0.25f, 0.1f, 0.25f, 1f))
internal data class HtmlCssAnimation(
    val name: String, val timing: HtmlCssTiming, val iterations: Double = 1.0,
    val direction: String = "normal", val fill: String = "none", val paused: Boolean = false
)

private fun cssMotionTime(raw: String): Double? {
    val text = raw.trim().lowercase()
    return when { text.endsWith("ms") -> text.dropLast(2).toDoubleOrNull(); text.endsWith('s') -> text.dropLast(1).toDoubleOrNull()?.times(1000); else -> null }?.takeIf { it.isFinite() }
}

internal fun parseHtmlCssAnimation(declarations: Map<String, String>): HtmlCssAnimation? {
    val shorthand = declarations["animation"] ?: ""
    if (splitCssTopLevel(shorthand, ',').size > 1 || declarations.filterKeys { it.startsWith("animation-") }.values.any { splitCssTopLevel(it, ',').size > 1 }) return null
    var name: String? = null; var duration: Double? = null; var delay: Double? = null
    var iterations = 1.0; var direction = "normal"; var fill = "none"; var paused = false
    var easing: HtmlCssEasing = parseHtmlCssEasing("ease")!!
    for (part in splitCssLengthTokens(shorthand)) {
        val time = cssMotionTime(part); val curve = parseHtmlCssEasing(part)
        when {
            time != null -> if (duration == null && time >= 0) duration = time else if (duration != null && delay == null) delay = time else return null
            curve != null -> easing = curve
            part == "infinite" -> iterations = Double.POSITIVE_INFINITY
            part.toDoubleOrNull()?.let { it >= 0 && it.isFinite() } == true -> iterations = part.toDouble()
            part in setOf("normal", "reverse", "alternate", "alternate-reverse") -> direction = part
            part in setOf("forwards", "backwards", "both") -> fill = part
            part in setOf("running", "paused") -> paused = part == "paused"
            part == "none" -> fill = "none"
            name == null -> name = part
            else -> return null
        }
    }
    declarations["animation-name"]?.let { name = it.trim() }
    declarations["animation-duration"]?.let { duration = cssMotionTime(it)?.takeIf { value -> value >= 0 } ?: return null }
    declarations["animation-delay"]?.let { delay = cssMotionTime(it) ?: return null }
    declarations["animation-timing-function"]?.let { easing = parseHtmlCssEasing(it) ?: return null }
    declarations["animation-iteration-count"]?.trim()?.let { iterations = if (it == "infinite") Double.POSITIVE_INFINITY else it.toDoubleOrNull()?.takeIf { number -> number.isFinite() && number >= 0 } ?: return null }
    declarations["animation-direction"]?.trim()?.let { if (it !in setOf("normal", "reverse", "alternate", "alternate-reverse")) return null; direction = it }
    declarations["animation-fill-mode"]?.trim()?.let { if (it !in setOf("none", "forwards", "backwards", "both")) return null; fill = it }
    declarations["animation-play-state"]?.trim()?.let { if (it !in setOf("running", "paused")) return null; paused = it == "paused" }
    val resolvedName = name?.takeUnless { it.isBlank() || it == "none" } ?: return null
    return HtmlCssAnimation(resolvedName, HtmlCssTiming(duration ?: 0.0, delay ?: 0.0, easing), iterations, direction, fill, paused)
}

internal fun parseHtmlCssTransitions(declarations: Map<String, String>): Map<String, HtmlCssTiming> {
    val result = linkedMapOf<String, HtmlCssTiming>()
    val shorthand = mutableListOf<Pair<String, HtmlCssTiming>>()
    fun assign(property: String, timing: HtmlCssTiming) {
        when (property) { "all" -> { result["opacity"] = timing; result["transform"] = timing }; "opacity", "transform" -> result[property] = timing }
    }
    for (item in splitCssTopLevel(declarations["transition"] ?: "all 0s", ',')) {
        var property = "all"; var duration: Double? = null; var delay: Double? = null
        var easing: HtmlCssEasing = parseHtmlCssEasing("ease")!!
        var valid = true
        for (part in splitCssLengthTokens(item)) {
            val time = cssMotionTime(part); val curve = parseHtmlCssEasing(part)
            when { time != null -> if (duration == null && time >= 0) duration = time else if (duration != null && delay == null) delay = time else valid = false
                curve != null -> easing = curve
                else -> property = part
            }
        }
        if (valid) {
            val timing = HtmlCssTiming(duration ?: 0.0, delay ?: 0.0, easing)
            assign(property, timing)
            shorthand.add(property to timing)
        }
    }
    if (declarations.keys.any { it in setOf("transition-property", "transition-duration", "transition-delay", "transition-timing-function") }) {
        val properties = declarations["transition-property"]?.let { splitCssTopLevel(it, ',').map { value -> value.trim() } }
            ?: shorthand.map { it.first }.ifEmpty { listOf("all") }
        val duration = declarations["transition-duration"]?.let { splitCssTopLevel(it, ',') }
        val delay = declarations["transition-delay"]?.let { splitCssTopLevel(it, ',') }
        val easing = declarations["transition-timing-function"]?.let { splitCssTopLevel(it, ',') }
        result.clear()
        properties.forEachIndexed { index, property ->
            val base = shorthand.getOrNull(if (shorthand.isEmpty()) 0 else index % shorthand.size)?.second ?: HtmlCssTiming()
            val d = if (duration == null) base.durationMs else cssMotionTime(duration[index % duration.size])?.takeIf { it >= 0 } ?: return@forEachIndexed
            val wait = if (delay == null) base.delayMs else cssMotionTime(delay[index % delay.size]) ?: return@forEachIndexed
            val curve = if (easing == null) base.easing else parseHtmlCssEasing(easing[index % easing.size]) ?: return@forEachIndexed
            assign(property, HtmlCssTiming(d, wait, curve))
        }
    }
    return result
}

/** null progress means animation has no effect in the current before/after phase. */
internal data class HtmlCssAnimationPosition(val progress: Float?, val active: Boolean)
internal fun htmlCssAnimationPosition(animation: HtmlCssAnimation, elapsedMs: Double, forceFinish: Boolean = false): HtmlCssAnimationPosition {
    val time = elapsedMs - animation.timing.delayMs
    val duration = animation.timing.durationMs
    fun directed(iteration: Double, progress: Float): Float {
        val reverse = animation.direction == "reverse" || animation.direction == "alternate-reverse"
        val alternate = animation.direction.startsWith("alternate") && iteration % 2.0 >= 1.0
        return if (reverse.xor(alternate)) 1f - progress else progress
    }
    if (time < 0 && !forceFinish) return HtmlCssAnimationPosition(if (animation.fill == "backwards" || animation.fill == "both") directed(0.0, 0f) else null, !animation.paused)
    val finished = forceFinish || duration == 0.0 || animation.iterations == 0.0 || time >= duration * animation.iterations
    if (finished) {
        val iterations = if (animation.iterations.isFinite()) animation.iterations else 1.0
        val last = (ceil(iterations) - 1).coerceAtLeast(0.0)
        val fraction = if (iterations == 0.0) 0f else (iterations - last).toFloat()
        return HtmlCssAnimationPosition(if (animation.fill == "forwards" || animation.fill == "both" || forceFinish) directed(last, fraction) else null, false)
    }
    val iteration = floor(time / duration)
    return HtmlCssAnimationPosition(directed(iteration, ((time / duration) - iteration).toFloat()), !animation.paused)
}

internal data class HtmlCssMotionSample(val opacity: Float, val transform: HtmlCssTransform, val active: Boolean)

/** Frame-independent timeline so CSS timing, interruptions and fill modes have deterministic tests. */
internal class HtmlCssMotionController {
    private var nowMs = 0.0
    private var initialized = false
    private var opacity = 1f
    private var transform: HtmlCssTransform = HtmlCssTransform.Operations()
    private data class OpacityTransition(val from: Float, val to: Float, val start: Double, val timing: HtmlCssTiming)
    private data class TransformTransition(val from: HtmlCssTransform, val to: HtmlCssTransform, val start: Double, val timing: HtmlCssTiming)
    private var opacityTransition: OpacityTransition? = null
    private var transformTransition: TransformTransition? = null
    private var animation: HtmlCssAnimation? = null
    private var frames: List<HtmlCssKeyframe> = emptyList()
    private var animationElapsed = 0.0
    private var reducedMotion = false

    fun update(declarations: Map<String, String>, keyframes: Map<String, List<HtmlCssKeyframe>>) {
        val current = baseSample()
        val nextOpacity = htmlCssOpacity(declarations["opacity"])
        val nextTransform = parseHtmlCssTransform(declarations["transform"])
        val transitions = parseHtmlCssTransitions(declarations)
        if (initialized && nextOpacity != opacity) {
            val timing = transitions["opacity"]
            opacityTransition = timing?.takeIf { it.durationMs + it.delayMs > 0.0 }?.let { OpacityTransition(current.opacity, nextOpacity, nowMs, it) }
        } else if (transitions["opacity"] == null) opacityTransition = null
        if (initialized && nextTransform != transform) {
            val timing = transitions["transform"]
            transformTransition = timing?.takeIf { it.durationMs + it.delayMs > 0.0 }?.let { TransformTransition(current.transform, nextTransform, nowMs, it) }
        } else if (transitions["transform"] == null) transformTransition = null
        opacity = nextOpacity; transform = nextTransform
        val nextAnimation = parseHtmlCssAnimation(declarations)
        val variables = declarations.filterKeys { it.startsWith("--") }
        val nextFrames = (nextAnimation?.let { keyframes[it.name] } ?: emptyList()).map { frame ->
            val source = frame.declarations.entries.joinToString(";") { (name, value) -> "$name:$value" }
            frame.copy(declarations = readCssDeclarations(resolveCssVariables(source, variables).declarations).toMap())
        }.filter { "opacity" in it.declarations || "transform" in it.declarations }
        if (animation?.copy(paused = false) != nextAnimation?.copy(paused = false) || nextFrames != frames) {
            animationElapsed = 0.0
        }
        animation = nextAnimation
        frames = nextFrames
        initialized = true
        reducedMotion = false
    }

    fun advance(milliseconds: Double) {
        if (!milliseconds.isFinite() || milliseconds < 0) return
        nowMs += milliseconds
        if (animation?.paused != true) animationElapsed += milliseconds
    }

    fun finishForReducedMotion() { reducedMotion = true }

    private fun fraction(start: Double, timing: HtmlCssTiming): Float {
        if (reducedMotion) return 1f
        val elapsed = nowMs - start - timing.delayMs
        if (elapsed < 0) return 0f
        if (timing.durationMs <= 0) return 1f
        return timing.easing.value((elapsed / timing.durationMs).toFloat().coerceIn(0f, 1f))
    }

    private fun baseSample(): HtmlCssMotionSample {
        val alpha = opacityTransition?.let { mix(it.from, it.to, fraction(it.start, it.timing)) } ?: opacity
        val effect = transformTransition?.let { interpolateHtmlCssTransforms(it.from, it.to, fraction(it.start, it.timing)) } ?: transform
        val active = !reducedMotion && ((opacityTransition?.let { nowMs < it.start + it.timing.delayMs + it.timing.durationMs } == true) ||
            (transformTransition?.let { nowMs < it.start + it.timing.delayMs + it.timing.durationMs } == true))
        return HtmlCssMotionSample(alpha.coerceIn(0f, 1f), effect, active)
    }

    fun sample(): HtmlCssMotionSample {
        val base = baseSample()
        val spec = animation ?: return base
        if (frames.isEmpty()) return base
        val position = htmlCssAnimationPosition(spec, animationElapsed, reducedMotion)
        val progress = position.progress ?: return base.copy(active = base.active || position.active)
        fun points(property: String, underlying: String): List<Pair<Float, Map<String, String>>> {
            val values = linkedMapOf<Float, MutableMap<String, String>>()
            for (frame in frames) if (frame.offset.isFinite() && frame.offset in 0f..1f && property in frame.declarations) {
                values.getOrPut(frame.offset) { linkedMapOf() }.putAll(frame.declarations)
            }
            if (values.isEmpty()) return emptyList()
            if (0f !in values) values[0f] = mutableMapOf(property to underlying)
            if (1f !in values) values[1f] = mutableMapOf(property to underlying)
            return values.entries.sortedBy { it.key }.map { it.key to it.value }
        }
        fun segment(points: List<Pair<Float, Map<String, String>>>): Triple<Map<String, String>, Map<String, String>, Float>? {
            if (points.isEmpty()) return null
            val right = points.indexOfFirst { it.first > progress }.let { if (it < 0) points.lastIndex else it }
            val left = (right - 1).coerceAtLeast(0)
            val a = points[left]; val b = points[right]
            val local = if (a.first == b.first) 1f else ((progress - a.first) / (b.first - a.first)).coerceIn(0f, 1f)
            val curve = a.second["animation-timing-function"]?.let(::parseHtmlCssEasing) ?: spec.timing.easing
            return Triple(a.second, b.second, curve.value(local))
        }
        val alpha = segment(points("opacity", opacity.toString()))?.let { (a, b, part) -> mix(htmlCssOpacity(a["opacity"]), htmlCssOpacity(b["opacity"]), part).coerceIn(0f, 1f) } ?: base.opacity
        val transforms = points("transform", "none")
        // Omitted endpoints use the current underlying transform, not identity.
        fun frameTransform(declarations: Map<String, String>) = if (declarations["__underlying"] == "true") transform else parseHtmlCssTransform(declarations["transform"])
        val transformFrames = transforms.map { point ->
            if (frames.none { it.offset == point.first && "transform" in it.declarations }) point.first to (point.second + ("__underlying" to "true")) else point
        }
        val effect = segment(transformFrames)?.let { (a, b, part) -> interpolateHtmlCssTransforms(frameTransform(a), frameTransform(b), part) } ?: base.transform
        return HtmlCssMotionSample(alpha, effect, base.active || position.active)
    }
}
