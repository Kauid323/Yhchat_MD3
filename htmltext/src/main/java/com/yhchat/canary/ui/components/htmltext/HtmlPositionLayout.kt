package com.yhchat.canary.ui.components.htmltext

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import kotlin.math.roundToInt

internal fun htmlPositionDeclarations(node: HtmlNode.Element): Map<String, String> =
    readCssDeclarations(node.attrs["style"].orEmpty()).toMap() + node.cssDeclarations

internal fun htmlIsOutOfFlow(node: HtmlNode): Boolean = node is HtmlNode.Element &&
    htmlPositionDeclarations(node)["position"]?.trim()?.lowercase() in setOf("absolute", "fixed")

/** Physical insets after horizontal-writing-mode logical properties have been mapped. */
internal data class HtmlPositionInsets(
    val left: String? = null, val top: String? = null,
    val right: String? = null, val bottom: String? = null
)

internal fun htmlPositionInsets(declarations: Map<String, String>, rtl: Boolean = false): HtmlPositionInsets {
    val edges = declarations["inset"]?.let(::splitCssLengthTokens).orEmpty()
    var top = edges.getOrNull(0)
    var right = edges.getOrNull(1) ?: top
    var bottom = edges.getOrNull(2) ?: top
    var left = edges.getOrNull(3) ?: right
    declarations["inset-block"]?.let(::splitCssLengthTokens)?.let {
        top = it.getOrNull(0); bottom = it.getOrNull(1) ?: top
    }
    declarations["inset-inline"]?.let(::splitCssLengthTokens)?.let {
        if (rtl) { right = it.getOrNull(0); left = it.getOrNull(1) ?: right }
        else { left = it.getOrNull(0); right = it.getOrNull(1) ?: left }
    }
    top = declarations["top"] ?: top; bottom = declarations["bottom"] ?: bottom
    left = declarations["left"] ?: left; right = declarations["right"] ?: right
    top = declarations["inset-block-start"] ?: top
    bottom = declarations["inset-block-end"] ?: bottom
    if (rtl) {
        right = declarations["inset-inline-start"] ?: right
        left = declarations["inset-inline-end"] ?: left
    } else {
        left = declarations["inset-inline-start"] ?: left
        right = declarations["inset-inline-end"] ?: right
    }
    return HtmlPositionInsets(left, top, right, bottom)
}

/** Resolve percentages against the containing block, including percentages inside calc(). */
internal fun htmlPositionLength(value: String?, reference: Float, context: CssLengthContext = CssLengthContext()): Float? {
    val raw = value?.trim()?.lowercase() ?: return null
    if (raw == "auto" || raw == "none") return null
    val percentages = Regex("([+-]?(?:[0-9]+(?:\\.[0-9]*)?|\\.[0-9]+))%")
    val resolved = percentages.replace(raw) { match ->
        "${match.groupValues[1].toFloat() * reference / 100f}px"
    }
    return parseCssLengthMath(resolved, context)
}

internal data class HtmlPositionAxis(val offset: Int, val size: Int)

/** CSS positioned-axis equations without margins. An explicit size wins over opposing insets. */
internal fun resolveHtmlPositionAxis(
    container: Int, leading: Float?, trailing: Float?, extent: Float?, natural: Int,
    reverse: Boolean = false
): HtmlPositionAxis {
    val size = (extent ?: if (leading != null && trailing != null) container - leading - trailing else natural.toFloat())
        .coerceIn(0f, 1_000_000f).roundToInt()
    val offset = when {
        leading != null && (!reverse || trailing == null || extent == null) -> leading
        trailing != null -> container - trailing - size
        else -> 0f
    }
    return HtmlPositionAxis(offset.coerceIn(-1_000_000f, 1_000_000f).roundToInt(), size)
}

/** Relative displacement changes painted/hit-test coordinates while retaining the flow slot. */
internal fun htmlRelativePositionModifier(node: HtmlNode.Element): Modifier {
    val declarations = htmlPositionDeclarations(node)
    if (declarations["position"]?.trim()?.lowercase() != "relative") return Modifier
    val rtl = declarations["direction"] == "rtl" || node.attrs["dir"] == "rtl"
    val insets = htmlPositionInsets(declarations, rtl)
    return Modifier.layout { measurable, constraints ->
        val child = measurable.measure(constraints)
        val width = if (constraints.hasBoundedWidth) constraints.maxWidth else child.width
        val height = if (constraints.hasBoundedHeight) constraints.maxHeight else child.height
        val context = CssLengthContext(fontSizeDp = node.style.fontSize?.value ?: 16f)
        fun length(value: String?, reference: Int) = htmlPositionLength(value, reference / density, context)?.times(density)
        val left = length(insets.left, width); val right = length(insets.right, width)
        val top = length(insets.top, height); val bottom = length(insets.bottom, height)
        val x = if (rtl) -(right ?: left?.unaryMinus() ?: 0f) else left ?: -(right ?: 0f)
        val y = top ?: -(bottom ?: 0f)
        layout(child.width, child.height) { child.place(x.roundToInt(), y.roundToInt()) }
    }
}

/** hidden/clip clip the corresponding paint axis. Scrolling is handled separately by the host. */
internal fun htmlOverflowModifier(node: HtmlNode.Element): Modifier {
    val declarations = htmlPositionDeclarations(node)
    val overflow = declarations["overflow"]?.let(::splitCssLengthTokens).orEmpty()
    val x = declarations["overflow-x"] ?: overflow.getOrNull(0)
    val y = declarations["overflow-y"] ?: overflow.getOrNull(1) ?: overflow.getOrNull(0)
    val clipX = x?.lowercase() in setOf("hidden", "clip")
    val clipY = y?.lowercase() in setOf("hidden", "clip")
    if (clipX && clipY) return Modifier.clipToBounds()
    if (!clipX && !clipY) return Modifier
    return Modifier.drawWithContent {
        clipRect(
            left = if (clipX) 0f else -1_000_000f,
            top = if (clipY) 0f else -1_000_000f,
            right = if (clipX) size.width else 1_000_000f,
            bottom = if (clipY) size.height else 1_000_000f
        ) { this@drawWithContent.drawContent() }
    }
}

/**
 * A direct-child positioned formatting context. Out-of-flow children do not contribute to height.
 * This initial native implementation uses the current box as containing block, including for fixed;
 * viewport-fixed positioning and searching through static ancestors are not implemented here.
 */
@Composable
internal fun HtmlPositionedContent(
    node: HtmlNode.Element,
    modifier: Modifier = Modifier,
    renderNormal: @Composable (List<HtmlNode>) -> Unit,
    renderChild: @Composable (HtmlNode) -> Unit
) {
    val positioned = node.children.filter(::htmlIsOutOfFlow)
    if (positioned.isEmpty()) { Box(modifier, propagateMinConstraints = true) { renderNormal(node.children) }; return }
    val normal = node.children.filterNot(::htmlIsOutOfFlow)
    val config = LocalConfiguration.current
    val context = CssLengthContext(config.screenWidthDp.toFloat(), config.screenHeightDp.toFloat(), node.style.fontSize?.value ?: 16f)
    Layout(modifier = modifier, content = {
        Box(propagateMinConstraints = true) { renderNormal(normal) }
        positioned.forEach { child -> Box(propagateMinConstraints = true) { renderChild(child) } }
    }) { measurables, constraints ->
        val flow = measurables.first().measure(constraints)
        val width = constraints.constrainWidth(if (normal.isEmpty() && constraints.hasBoundedWidth) constraints.maxWidth else flow.width)
        val height = constraints.constrainHeight(flow.height)
        val declarations = htmlPositionDeclarations(node)
        val rtl = declarations["direction"] == "rtl" || node.attrs["dir"] == "rtl"
        data class Placed(val child: androidx.compose.ui.layout.Placeable, val x: Int, val y: Int, val z: Float)
        val overlays = positioned.mapIndexed { index, item ->
            item as HtmlNode.Element
            val css = htmlPositionDeclarations(item)
            val inset = htmlPositionInsets(css, rtl)
            fun length(value: String?, reference: Int) = htmlPositionLength(value, reference / density, context)?.times(density)
            val left = length(inset.left, width); val right = length(inset.right, width)
            val top = length(inset.top, height); val bottom = length(inset.bottom, height)
            val w = length(css["width"], width) ?: item.style.width?.value?.times(density)
            val h = length(css["height"], height) ?: item.style.height?.value?.times(density)
            val fixedWidth = w ?: if (left != null && right != null) width - left - right else null
            val fixedHeight = h ?: if (top != null && bottom != null) height - top - bottom else null
            // Auto absolute widths shrink to fit their max-content contribution rather than
            // inheriting the normal block renderer's eager fillMaxWidth behavior.
            val availableWidth = (width - (left ?: 0f) - (right ?: 0f)).coerceAtLeast(0f)
            val intrinsicWidth = if (fixedWidth == null) try {
                measurables[index + 1].maxIntrinsicWidth(Constraints.Infinity).takeIf { it < Constraints.Infinity }
            } catch (_: IllegalStateException) { null } catch (_: UnsupportedOperationException) { null } else null
            val maxWidth = (fixedWidth ?: minOf(availableWidth, intrinsicWidth?.toFloat() ?: availableWidth))
                .coerceIn(0f, 262_142f).roundToInt()
            val maxHeight = (fixedHeight ?: if (constraints.hasBoundedHeight) constraints.maxHeight.toFloat() else Constraints.Infinity.toFloat())
                .let { if (it >= Constraints.Infinity.toFloat()) Constraints.Infinity else it.coerceIn(0f, 262_142f).roundToInt() }
            val child = measurables[index + 1].measure(Constraints.fitPrioritizingWidth(
                minWidth = if (fixedWidth != null) maxWidth else 0, maxWidth = maxWidth,
                minHeight = if (fixedHeight != null) maxHeight else 0, maxHeight = maxHeight
            ))
            val x = resolveHtmlPositionAxis(width, left, right, w, child.width, rtl).offset
            val y = resolveHtmlPositionAxis(height, top, bottom, h, child.height).offset
            Placed(child, x, y, css["z-index"]?.toFloatOrNull()?.takeIf { it.isFinite() } ?: 0f)
        }
        layout(width, height) {
            flow.place(0, 0)
            overlays.forEach { it.child.place(it.x, it.y, zIndex = it.z) }
        }
    }
}
