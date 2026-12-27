package com.yhchat.canary.ui.components.htmltext

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/** A CSS-pixel box's main-axis contributions, before flexible lengths are resolved. */
internal data class HtmlFlexLength(
    val basis: Float,
    val grow: Float = 0f,
    val shrink: Float = 1f,
    val minimum: Int = 0,
    val maximum: Int = Int.MAX_VALUE
) {
    val hypothetical: Float get() = basis.coerceIn(minimum.toFloat(), maximum.toFloat())
}

/**
 * CSS Flexbox §9.7: distribute free space, freeze min/max violations, then redistribute.
 * Negative space uses shrink * flex-basis, rather than treating shrink as a Row weight.
 * A grow-factor sum below one intentionally leaves part of positive free space unused.
 */
internal fun resolveHtmlFlexLengths(items: List<HtmlFlexLength>, available: Int?): List<Int> {
    if (items.isEmpty()) return emptyList()
    if (available == null) return items.map { it.hypothetical.roundToInt() }
    val growing = items.sumOf { it.hypothetical.toDouble() } < available.toDouble()
    val target = DoubleArray(items.size) { items[it].basis.toDouble() }
    val frozen = BooleanArray(items.size)
    items.forEachIndexed { index, item ->
        val factor = if (growing) item.grow else item.shrink
        if (factor <= 0f || (growing && item.basis > item.hypothetical) ||
            (!growing && item.basis < item.hypothetical)) {
            frozen[index] = true
            target[index] = item.hypothetical.toDouble()
        }
    }
    fun freeSpace(): Double = available - items.indices.sumOf { index ->
        if (frozen[index]) target[index] else items[index].basis.toDouble()
    }
    val initialFreeSpace = freeSpace()
    for (iteration in 0..items.size) {
        if (frozen.all { it }) break
        val unfrozen = items.indices.filter { !frozen[it] }
        var remaining = freeSpace()
        val factorSum = unfrozen.sumOf { (if (growing) items[it].grow else items[it].shrink).toDouble() }
        if (factorSum < 1.0) {
            val partial = initialFreeSpace * factorSum
            if (abs(partial) < abs(remaining)) remaining = partial
        }
        val weight = unfrozen.sumOf { index ->
            val item = items[index]
            if (growing) item.grow.toDouble() else item.shrink.toDouble() * item.basis
        }
        val violations = DoubleArray(items.size)
        unfrozen.forEach { index ->
            val item = items[index]
            val share = if (weight == 0.0) 0.0 else remaining *
                (if (growing) item.grow.toDouble() else item.shrink.toDouble() * item.basis) / weight
            val proposed = item.basis + share
            target[index] = proposed.coerceIn(item.minimum.toDouble(), item.maximum.toDouble())
            violations[index] = target[index] - proposed
        }
        val totalViolation = unfrozen.sumOf { violations[it] }
        unfrozen.forEach { index ->
            if (abs(totalViolation) < 0.0001 || (totalViolation > 0 && violations[index] > 0) ||
                (totalViolation < 0 && violations[index] < 0)) frozen[index] = true
        }
    }
    // Preserve the rounded aggregate so a 1px rounding error cannot wrap the final item.
    val result = IntArray(items.size) { floor(target[it]).toInt().coerceIn(items[it].minimum, items[it].maximum) }
    var remainder = (target.sum().roundToInt() - result.sum()).coerceAtLeast(0)
    items.indices.sortedByDescending { target[it] - floor(target[it]) }.forEach { index ->
        if (remainder > 0 && result[index] < items[index].maximum) { result[index]++; remainder-- }
    }
    return result.toList()
}

/** Lines use hypothetical (min/max-clamped) sizes, before flex shrinking/growing. */
internal fun htmlFlexLineIndices(sizes: List<Float>, limit: Int?, gap: Int, wrap: Boolean): List<List<Int>> {
    if (sizes.isEmpty()) return emptyList()
    val lines = mutableListOf<MutableList<Int>>()
    var current = mutableListOf<Int>()
    var occupied = 0f
    sizes.forEachIndexed { index, size ->
        if (wrap && limit != null && current.isNotEmpty() && occupied + gap + size > limit + 0.01f) {
            lines.add(current); current = mutableListOf(); occupied = 0f
        }
        if (current.isNotEmpty()) occupied += gap
        current.add(index); occupied += size
    }
    lines.add(current)
    return lines
}

/** Main/cross-axis packing. The returned pair is the first offset and extra inter-item space. */
internal fun htmlFlexPacking(mode: String?, freeSpace: Float, count: Int): Pair<Float, Float> {
    if (count == 0) return 0f to 0f
    return when (mode?.lowercase()) {
        "center" -> freeSpace / 2f to 0f
        "end", "flex-end", "right" -> freeSpace to 0f
        "space-between" -> 0f to if (count > 1) freeSpace.coerceAtLeast(0f) / (count - 1) else 0f
        "space-around" -> if (freeSpace >= 0) freeSpace / (2 * count) to freeSpace / count else freeSpace / 2f to 0f
        "space-evenly" -> if (freeSpace >= 0) freeSpace / (count + 1) to freeSpace / (count + 1) else freeSpace / 2f to 0f
        else -> 0f to 0f
    }
}

private data class FlexChildSpec(val node: HtmlNode, val declarations: Map<String, String>)
private fun flexChildDeclarations(node: HtmlNode): Map<String, String> {
    val element = node as? HtmlNode.Element ?: return emptyMap()
    // Parsed/cascaded declarations take precedence; attrs is useful for authored fixture trees.
    return readCssDeclarations(element.attrs["style"].orEmpty()).toMap() + element.cssDeclarations
}

private fun flexBasisDeclaration(declarations: Map<String, String>): String? {
    declarations["flex-basis"]?.let { return it }
    val shorthand = declarations["flex"]?.trim()?.lowercase() ?: return null
    if (shorthand == "none" || shorthand == "auto" || shorthand == "initial") return "auto"
    val parts = splitCssLengthTokens(shorthand)
    // A one-number flex shorthand sets a zero basis; a sole length is a basis.
    if (parts.size == 1) return if (parts[0].toFloatOrNull() != null) "0%" else parts[0]
    return parts.firstOrNull { it.toFloatOrNull() == null } ?: "0%"
}

private fun flexIntrinsic(measurable: Measurable, width: Boolean, minimum: Boolean, other: Int): Int? = try {
    (if (width) {
        if (minimum) measurable.minIntrinsicWidth(other) else measurable.maxIntrinsicWidth(other)
    } else {
        if (minimum) measurable.minIntrinsicHeight(other) else measurable.maxIntrinsicHeight(other)
    }).takeIf { it in 1 until FLEX_MAX_INTRINSIC && it <= MAX_REASONABLE_INTRINSIC }
} catch (_: IllegalStateException) {
    // Existing media/Grid content uses SubcomposeLayout, whose intrinsic API is unsupported.
    null
} catch (_: UnsupportedOperationException) {
    null
}

private const val FLEX_MAX_INTRINSIC = Constraints.Infinity - 1
// A real phone layout cannot use a multi-million-pixel flex item. Values this
// large are Compose's unbounded-intrinsic sentinel leaking through a wrapper.
private const val MAX_REASONABLE_INTRINSIC = 1_000_000

/**
 * Compose's default intrinsic policy walks the whole descendant tree.  That is
 * a poor fit for an HTML flex item: a nested flex/grid or media node can start
 * another intrinsic pass (and SubcomposeLayout-backed images reject it).  The
 * tree estimate below is bounded and is already used as the fallback for those
 * nodes, so only query Compose for genuinely simple text/inline subtrees.
 */
internal fun canUseHtmlFlexIntrinsic(node: HtmlNode): Boolean = when (node) {
    is HtmlNode.Text -> true
    is HtmlNode.Element -> {
        if (node.tag in setOf("img", "picture", "object", "embed", "canvas", "video", "audio", "iframe", "details", "table")) {
            false
        } else if (node.style.display?.lowercase() in setOf("flex", "inline-flex", "grid", "inline-grid")) {
            false
        } else {
            node.children.all(::canUseHtmlFlexIntrinsic)
        }
    }
}

/**
 * Approximate the CSS min-content contribution for complex descendants whose
 * Compose intrinsic API is unavailable. Blink computes this from its inline
 * layout tree; here we preserve the key invariant: break at whitespace (and
 * between CJK characters), but never shrink an unbreakable word below its width.
 */
internal fun estimateHtmlFlexMinContentWidth(node: HtmlNode, inheritedFont: Float = 16f): Float {
    if (node is HtmlNode.Text) {
        var run = 0f
        var widest = 0f
        var index = 0
        while (index < node.text.length) {
            val codePoint = Character.codePointAt(node.text, index)
            val charCount = Character.charCount(codePoint)
            val glyph = node.text.substring(index, index + charCount)
            val glyphWidth = estimateHtmlFlexContentWidth(HtmlNode.Text(glyph), inheritedFont)
            val cjkBreak = codePoint in 0x2e80..0xa4cf || codePoint in 0xac00..0xd7af || codePoint in 0xf900..0xfaff
            if (Character.isWhitespace(codePoint)) {
                widest = maxOf(widest, run)
                run = 0f
            } else if (cjkBreak) {
                widest = maxOf(widest, run, glyphWidth)
                run = 0f
            } else {
                run += glyphWidth
            }
            index += charCount
        }
        return maxOf(widest, run)
    }
    node as HtmlNode.Element
    if (node.isHiddenHtmlNode()) return 0f
    node.style.width?.let { return it.value }
    node.attrs["width"]?.removeSuffix("px")?.toFloatOrNull()?.let { if (it.isFinite() && it >= 0f) return it }
    val font = node.style.fontSize?.value ?: inheritedFont
    val children = node.children.filterNot { it is HtmlNode.Element && it.isHiddenHtmlNode() }
    val widths = children.map { estimateHtmlFlexMinContentWidth(it, font) }
    val row = node.style.display in setOf("flex", "inline-flex") &&
        node.style.flexDirection !in setOf("column", "column-reverse")
    val wraps = node.style.flexWrap in setOf("wrap", "wrap-reverse")
    val inline = children.all { it is HtmlNode.Text || (it is HtmlNode.Element && isInlineTag(it.tag)) }
    val content = when {
        node.tag in setOf("svg", "img", "input") && children.isEmpty() -> font
        row && !wraps -> widths.sum() + (node.style.columnGap ?: node.style.gap)?.value.orZero() * (widths.size - 1).coerceAtLeast(0)
        row || !inline -> widths.maxOrNull() ?: 0f
        else -> widths.sum()
    }
    val horizontal = (node.style.paddingLeft ?: node.style.padding)?.value.orZero() +
        (node.style.paddingRight ?: node.style.padding)?.value.orZero() +
        (node.style.marginLeft ?: node.style.margin)?.value.orZero() +
        (node.style.marginRight ?: node.style.margin)?.value.orZero()
    return (content + horizontal).coerceAtLeast(node.style.minWidth?.value ?: 0f)
}

/**
 * Last-resort max-content contribution for SubcomposeLayout-backed descendants.
 * Prefer real intrinsics; this avoids assigning every small icon an equal row share.
 */
internal fun estimateHtmlFlexContentWidth(node: HtmlNode, inheritedFont: Float = 16f): Float {
    if (node is HtmlNode.Text) return node.text.sumOf { character ->
        when {
            character.isWhitespace() -> .33
            character.code in 0x2e80..0xa4cf || character.code in 0xac00..0xd7af || character.code in 0xf900..0xfaff -> 1.0
            Character.isLowSurrogate(character) -> 0.0
            Character.isHighSurrogate(character) -> 1.0
            else -> .55
        }
    }.toFloat() * inheritedFont
    node as HtmlNode.Element
    if (node.isHiddenHtmlNode()) return 0f
    node.style.width?.let { return it.value }
    node.attrs["width"]?.removeSuffix("px")?.toFloatOrNull()?.let { if (it.isFinite() && it >= 0f) return it }
    val font = node.style.fontSize?.value ?: inheritedFont
    val contributions = node.children.map { estimateHtmlFlexContentWidth(it, font) }
    val row = node.style.display in setOf("flex", "inline-flex") &&
        node.style.flexDirection !in setOf("column", "column-reverse")
    val inline = node.children.all { it is HtmlNode.Text || (it is HtmlNode.Element && isInlineTag(it.tag)) }
    val content = when {
        node.tag in setOf("svg", "img", "input") && contributions.isEmpty() -> font
        row || inline -> contributions.sum() + if (row) (node.style.columnGap ?: node.style.gap)?.value.orZero() * (contributions.size - 1).coerceAtLeast(0) else 0f
        else -> contributions.maxOrNull() ?: 0f
    }
    val horizontal = (node.style.paddingLeft ?: node.style.padding)?.value.orZero() +
        (node.style.paddingRight ?: node.style.padding)?.value.orZero() +
        (node.style.marginLeft ?: node.style.margin)?.value.orZero() +
        (node.style.marginRight ?: node.style.margin)?.value.orZero()
    return (content + horizontal).coerceAtLeast(node.style.minWidth?.value ?: 0f)
}

private fun Float?.orZero(): Float = this ?: 0f

/** Content height fallback for a flexible child whose SubcomposeLayout has no intrinsics. */
internal fun estimateHtmlFlexContentHeight(node: HtmlNode, availableWidth: Float?, inheritedFont: Float = 16f): Float {
    if (node is HtmlNode.Text) {
        if (node.text.isEmpty()) return 0f
        val lines = node.text.split('\n').sumOf { line ->
            val width = estimateHtmlFlexContentWidth(HtmlNode.Text(line), inheritedFont)
            (availableWidth?.takeIf { it > 0f }?.let { ceil(width / it).toInt() } ?: 1).coerceAtLeast(1)
        }
        return lines * inheritedFont * 1.2f
    }
    node as HtmlNode.Element
    if (node.isHiddenHtmlNode()) return 0f
    node.style.height?.let { return it.value }
    node.attrs["height"]?.removeSuffix("px")?.toFloatOrNull()?.let { if (it.isFinite() && it >= 0f) return it }
    val font = node.style.fontSize?.value ?: inheritedFont
    val horizontalPadding = (node.style.paddingLeft ?: node.style.padding)?.value.orZero() +
        (node.style.paddingRight ?: node.style.padding)?.value.orZero()
    val width = node.style.width?.value ?: availableWidth?.let { (it - horizontalPadding).coerceAtLeast(1f) }
    val row = node.style.display in setOf("flex", "inline-flex") &&
        node.style.flexDirection !in setOf("column", "column-reverse")
    val visible = node.children.filterNot { it is HtmlNode.Element && it.isHiddenHtmlNode() }
    val inline = visible.all { it is HtmlNode.Text || (it is HtmlNode.Element && isInlineTag(it.tag)) }
    val content = when {
        node.tag in setOf("svg", "img", "input", "br") && visible.isEmpty() -> font * 1.2f
        inline && visible.isNotEmpty() -> {
            val contentWidth = visible.sumOf { estimateHtmlFlexContentWidth(it, font).toDouble() }.toFloat()
            val lineCount = width?.takeIf { it > 0f }?.let { ceil(contentWidth / it).toInt().coerceAtLeast(1) } ?: 1
            val lineHeight = node.style.lineHeight?.value ?: font * (node.style.lineHeightMultiplier ?: 1.2f)
            maxOf(lineCount * lineHeight, visible.maxOfOrNull { estimateHtmlFlexContentHeight(it, width, font) } ?: 0f)
        }
        row -> visible.maxOfOrNull { estimateHtmlFlexContentHeight(it, width, font) } ?: 0f
        else -> visible.sumOf { estimateHtmlFlexContentHeight(it, width, font).toDouble() }.toFloat() +
            (node.style.rowGap ?: node.style.gap)?.value.orZero() * (visible.size - 1).coerceAtLeast(0)
    }
    val vertical = (node.style.paddingTop ?: node.style.padding)?.value.orZero() +
        (node.style.paddingBottom ?: node.style.padding)?.value.orZero() +
        (node.style.marginTop ?: node.style.margin)?.value.orZero() +
        (node.style.marginBottom ?: node.style.margin)?.value.orZero()
    return (content + vertical).coerceAtLeast(node.style.minHeight?.value ?: 0f)
}

/** Whether an auto-size column item must be measured naturally before flex allocation. */
internal fun htmlFlexMeasureNaturalColumn(
    row: Boolean, mainBounded: Boolean, missingContentBasis: Boolean, grow: Float
): Boolean = !row && (!mainBounded || (missingContentBasis && grow <= 0f))

/**
 * Native flex formatting context. Uses a real measure policy, not Compose Row weights:
 * flex-basis/min/max, weighted shrink, order, both gaps, wrap and per-item alignment.
 * Each child is measured exactly once; intrinsic queries obtain content contributions.
 */
@Composable
internal fun HtmlFlexLayout(
    node: HtmlNode.Element,
    modifier: Modifier = Modifier,
    render: @Composable (HtmlNode, Boolean) -> Unit
) {
    val children = remember(node) {
        htmlFlexItems(node.children, node.style.whiteSpace)
            .map { FlexChildSpec(it, flexChildDeclarations(it)) }
            .sortedBy { it.declarations["order"]?.toIntOrNull() ?: 0 }
    }
    val direction = node.style.flexDirection?.lowercase().orEmpty()
    val row = direction !in setOf("column", "column-reverse")
    val reverse = direction.endsWith("-reverse")
    val wrapping = node.style.flexWrap?.lowercase() in setOf("wrap", "wrap-reverse")
    val wrapReverse = node.style.flexWrap?.equals("wrap-reverse", true) == true
    val containerAlign = node.style.alignItems?.lowercase() ?: "stretch"
    Layout(
        modifier = modifier,
        content = {
            children.forEach { child ->
                val align = child.declarations["align-self"]?.takeUnless { it == "auto" } ?: containerAlign
                // Fixed row main-axis constraints propagate to inner blocks; column nonstretch
                // items retain their natural width rather than eagerly filling the container.
                Box(propagateMinConstraints = true) { render(child.node, !row && align != "stretch" && align != "normal") }
            }
        }
    ) { measurables, constraints ->
        val mainMax = if (row) constraints.maxWidth else constraints.maxHeight
        val crossMax = if (row) constraints.maxHeight else constraints.maxWidth
        val mainMin = if (row) constraints.minWidth else constraints.minHeight
        val crossMin = if (row) constraints.minHeight else constraints.minWidth
        val boundedMain = mainMax.takeUnless { it == Constraints.Infinity }
        val boundedCross = crossMax.takeUnless { it == Constraints.Infinity }
        val definiteMain = mainMin == mainMax
        val rowGap = (node.style.rowGap ?: node.style.gap)?.roundToPx()?.coerceAtLeast(0) ?: 0
        val columnGap = (node.style.columnGap ?: node.style.gap)?.roundToPx()?.coerceAtLeast(0) ?: 0
        val mainGap = if (row) columnGap else rowGap
        val crossGap = if (row) rowGap else columnGap
        fun dimension(raw: String?, available: Int?): Int? {
            val value = raw?.trim()?.lowercase() ?: return null
            if (value.endsWith('%')) return available?.let { total ->
                value.dropLast(1).toFloatOrNull()?.takeIf { it.isFinite() }?.let { (it * total / 100f).roundToInt().coerceAtLeast(0) }
            }
            return parseCssLengthMath(value, CssLengthContext(fontSizeDp = node.style.fontSize?.value ?: 16f))
                ?.takeIf { it >= 0f }?.let { (it * density).roundToInt().coerceIn(0, FLEX_MAX_INTRINSIC) }
        }
        fun stylePixels(value: androidx.compose.ui.unit.Dp?) = value?.roundToPx()?.coerceIn(0, FLEX_MAX_INTRINSIC)
        val placeables = arrayOfNulls<androidx.compose.ui.layout.Placeable>(children.size)
        val lengths = children.mapIndexed { index, child ->
            val style = (child.node as? HtmlNode.Element)?.style
            val mainName = if (row) "width" else "height"
            val explicit = dimension(child.declarations[mainName], boundedMain) ?: stylePixels(if (row) style?.width else style?.height)
                ?: (if (row) style?.widthPercent else style?.heightPercent)?.let { percent -> boundedMain?.let { (it * percent).roundToInt() } }
            val basisDeclaration = flexBasisDeclaration(child.declarations)
            val declaredBasis = dimension(basisDeclaration, boundedMain)
                ?: explicit?.takeUnless { basisDeclaration == "content" }
            // A resolved CSS basis/size needs no intrinsic query. These queries can recurse
            // through nested flex layouts and SubcomposeLayout-backed media.
            val safeIntrinsic = canUseHtmlFlexIntrinsic(child.node)
            val intrinsic = if (declaredBasis == null && safeIntrinsic) {
                flexIntrinsic(measurables[index], row, false, boundedCross ?: Constraints.Infinity)
            } else null
            val contentMinimum = if (safeIntrinsic) {
                flexIntrinsic(measurables[index], row, true, boundedCross ?: Constraints.Infinity)
            } else null
            val knownBasis = declaredBasis ?: intrinsic
            // Fallback tree walking is expensive for nested cards; only do it when Compose
            // cannot provide an intrinsic and CSS did not already specify the basis.
            val basis = knownBasis ?: ((if (row) {
                estimateHtmlFlexContentWidth(child.node, node.style.fontSize?.value ?: 16f)
            } else {
                estimateHtmlFlexContentHeight(child.node, boundedCross?.div(density), node.style.fontSize?.value ?: 16f)
            }) * density).roundToInt()
            val minimumRaw = child.declarations["min-$mainName"]
            val styleMinimum = stylePixels(if (row) style?.minWidth else style?.minHeight)
            // The CSS automatic minimum protects unbreakable content, unless explicitly zeroed
            // or the flex item has scrolling/clipped overflow.
            val minContentFallback = if (contentMinimum == null) {
                ((estimateHtmlFlexMinContentWidth(child.node, node.style.fontSize?.value ?: 16f) * density)
                    .roundToInt().coerceIn(0, FLEX_MAX_INTRINSIC))
            } else contentMinimum
            val automaticMinimum = if (child.declarations["overflow"] in setOf("hidden", "scroll", "auto")) 0
                else minOf(minContentFallback, explicit ?: Int.MAX_VALUE)
            val minimum = dimension(minimumRaw, boundedMain) ?: styleMinimum ?: automaticMinimum
            val maximum = (dimension(child.declarations["max-$mainName"], boundedMain)
                ?: stylePixels(if (row) style?.maxWidth else style?.maxHeight) ?: FLEX_MAX_INTRINSIC).coerceAtLeast(minimum)
            val shorthand = child.declarations["flex"]?.trim()?.lowercase()
            val parts = shorthand?.let(::splitCssLengthTokens).orEmpty()
            val grow = child.declarations["flex-grow"]?.toFloatOrNull() ?: style?.flexGrow ?: style?.flex
                ?: if (shorthand == "auto") 1f else parts.firstOrNull()?.toFloatOrNull() ?: 0f
            val shrink = child.declarations["flex-shrink"]?.toFloatOrNull() ?: style?.flexShrink
                ?: if (shorthand == "none") 0f else parts.getOrNull(1)?.toFloatOrNull() ?: 1f
            // SubcomposeLayout cannot provide an intrinsic auto height. A nongrowing
            // item is measured naturally once even in a bounded column, then frozen
            // at that actual size. This fallback preserves content rather than forcing
            // it to zero; it can overflow instead of flex-shrinking that cached item.
            // Growing auto items use the content estimate above, so their single actual
            // measure can still receive the final allocated flex height.
            val naturalMain = if (htmlFlexMeasureNaturalColumn(row, boundedMain != null, knownBasis == null, grow)) {
                val align = child.declarations["align-self"]?.takeUnless { it == "auto" } ?: containerAlign
                val explicitCross = style?.width != null || style?.widthPercent != null ||
                    child.declarations["width"]?.let { it != "auto" } == true
                val minWidth = if (align in setOf("normal", "stretch") && !explicitCross) boundedCross ?: 0 else 0
                val naturalMax = if (maximum == FLEX_MAX_INTRINSIC) Constraints.Infinity else maximum
                measurables[index].measure(Constraints.fitPrioritizingWidth(minWidth, crossMax, minimum, naturalMax)).also {
                    placeables[index] = it
                }.height
            } else null
            if (naturalMain != null) HtmlFlexLength(naturalMain.toFloat(), grow = 0f, shrink = 0f, minimum = naturalMain, maximum = naturalMain)
            else HtmlFlexLength(basis.toFloat(), grow.takeIf { it.isFinite() && it >= 0f } ?: 0f,
                shrink.takeIf { it.isFinite() && it >= 0f } ?: 1f, minimum, maximum)
        }
        val lines = htmlFlexLineIndices(lengths.map { it.hypothetical }, boundedMain, mainGap, wrapping)
        val childMain = IntArray(children.size)
        lines.forEach { indices ->
            val space = boundedMain?.takeIf { definiteMain || indices.sumOf { lengths[it].hypothetical.toDouble() } + mainGap * (indices.size - 1) > it }
                ?.let { (it - mainGap * (indices.size - 1)).coerceAtLeast(0) }
            val resolved = resolveHtmlFlexLengths(indices.map { lengths[it] }, space)
            indices.forEachIndexed { local, index -> childMain[index] = resolved[local] }
        }
        val crossEstimates = children.mapIndexed { index, child ->
            val style = (child.node as? HtmlNode.Element)?.style
            dimension(child.declarations[if (row) "height" else "width"], boundedCross)
                ?: stylePixels(if (row) style?.height else style?.width)
                ?: if (canUseHtmlFlexIntrinsic(child.node)) {
                    flexIntrinsic(measurables[index], !row, false, childMain[index]) ?: 0
                } else 0
        }
        val lineCross = lines.map { indices -> indices.maxOfOrNull { crossEstimates[it] } ?: 0 }.toMutableList()
        // A single line occupies the definite cross size; align-content distributes multiline
        // tracks independently of align-items (which aligns the boxes inside those tracks).
        if (lines.size == 1 && boundedCross != null && crossMin == crossMax) lineCross[0] = boundedCross
        var crossExtent = lineCross.sum() + crossGap * (lines.size - 1).coerceAtLeast(0)
        val initialCross = maxOf(crossMin, crossExtent).let { if (boundedCross != null) it.coerceAtMost(boundedCross) else it }
        val alignContent = node.cssDeclarations["align-content"]?.lowercase() ?: "stretch"
        if ((alignContent == "stretch" || alignContent == "normal") && initialCross > crossExtent && lines.isNotEmpty()) {
            val extra = initialCross - crossExtent
            lineCross.indices.forEach { line -> lineCross[line] += extra / lines.size + if (line < extra % lines.size) 1 else 0 }
        }
        lines.forEachIndexed { line, indices ->
            indices.forEach { index ->
                val child = children[index]
                val style = (child.node as? HtmlNode.Element)?.style
                val align = child.declarations["align-self"]?.lowercase()?.takeUnless { it == "auto" } ?: containerAlign
                val explicitCross = (if (row) style?.height != null || style?.heightPercent != null else style?.width != null || style?.widthPercent != null) ||
                    child.declarations[if (row) "height" else "width"]?.let { it !in setOf("auto", "initial", "unset") } == true
                val stretch = align in setOf("stretch", "normal") && !explicitCross
                val crossName = if (row) "height" else "width"
                val authoredMinCross = dimension(child.declarations["min-$crossName"], boundedCross)
                    ?: stylePixels(if (row) style?.minHeight else style?.minWidth) ?: 0
                val authoredMaxCross = dimension(child.declarations["max-$crossName"], boundedCross)
                    ?: stylePixels(if (row) style?.maxHeight else style?.maxWidth) ?: Constraints.Infinity
                val maxCross = minOf(boundedCross ?: Constraints.Infinity, authoredMaxCross.coerceAtLeast(authoredMinCross))
                val minimumCross = maxOf(if (stretch) lineCross[line] else 0, authoredMinCross).coerceAtMost(maxCross)
                val childConstraints = if (row) Constraints(childMain[index], childMain[index], minimumCross, maxCross)
                    else Constraints(minimumCross, maxCross, childMain[index], childMain[index])
                val measured = placeables[index] ?: measurables[index].measure(childConstraints)
                placeables[index] = measured
                lineCross[line] = maxOf(lineCross[line], if (row) measured.height else measured.width)
            }
        }
        val naturalMain = lines.maxOfOrNull { indices -> indices.sumOf { childMain[it] } + mainGap * (indices.size - 1).coerceAtLeast(0) } ?: 0
        val finalMain = naturalMain.coerceAtLeast(mainMin).let { if (boundedMain != null) it.coerceAtMost(boundedMain) else it }
        crossExtent = lineCross.sum() + crossGap * (lines.size - 1).coerceAtLeast(0)
        val finalCross = maxOf(crossMin, crossExtent).let { if (boundedCross != null) it.coerceAtMost(boundedCross) else it }
        val width = constraints.constrainWidth(if (row) finalMain else finalCross)
        val height = constraints.constrainHeight(if (row) finalCross else finalMain)
        val crossPacking = htmlFlexPacking(alignContent, (finalCross - crossExtent).toFloat(), lines.size)
        layout(width, height) {
            var crossCursor = crossPacking.first
            lines.forEachIndexed { line, indices ->
                val occupied = indices.sumOf { childMain[it] } + mainGap * (indices.size - 1).coerceAtLeast(0)
                val packing = htmlFlexPacking(node.style.justifyContent, (finalMain - occupied).toFloat(), indices.size)
                var cursor = packing.first
                indices.forEach { index ->
                    val placeable = requireNotNull(placeables[index])
                    val childCross = if (row) placeable.height else placeable.width
                    val align = children[index].declarations["align-self"]?.lowercase()?.takeUnless { it == "auto" } ?: containerAlign
                    val offset = when (align) { "center" -> (lineCross[line] - childCross) / 2f
                        "end", "flex-end", "self-end" -> (lineCross[line] - childCross).toFloat()
                        else -> 0f }
                    val mainPosition = if (reverse) finalMain - cursor - childMain[index] else cursor
                    val crossPosition = if (wrapReverse) finalCross - crossCursor - childCross - offset else crossCursor + offset
                    if (row) placeable.placeRelative(mainPosition.roundToInt(), crossPosition.roundToInt())
                    else placeable.placeRelative(crossPosition.roundToInt(), mainPosition.roundToInt())
                    cursor += childMain[index] + mainGap + packing.second
                }
                crossCursor += lineCross[line] + crossGap + crossPacking.second
            }
        }
    }
}
