package com.yhchat.canary.ui.components.htmltext

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.foundation.clickable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import kotlinx.coroutines.channels.Channel

internal const val NATIVE_LAYOUT_ATTRIBUTE = "data-native-html-node"
internal const val NATIVE_LAYOUT_ANNOTATION = "NativeHtmlLayout"
internal val LocalNativeHtmlLayout = staticCompositionLocalOf<NativeHtmlLayout?> { null }
internal val LocalHtmlNativeEventCallback = staticCompositionLocalOf<((String) -> Unit)?> { null }

/** Main-thread measurements; coordinates remain relative to the document, not the scrolled window. */
internal class NativeHtmlLayout {
    private class Entry(var coordinates: LayoutCoordinates? = null, var ranges: Map<String, Rect>? = null)
    private val entries = linkedMapOf<Any, Entry>()
    val changes = Channel<Unit>(Channel.CONFLATED)
    var root: LayoutCoordinates? = null
        set(value) { field = value; changed() }
    private fun changed() { changes.trySend(Unit) }
    fun place(owner: Any, coordinates: LayoutCoordinates) {
        entries.getOrPut(owner) { Entry() }.coordinates = coordinates
        changed()
    }
    fun text(owner: Any, layout: TextLayoutResult) {
        val ranges = linkedMapOf<String, Rect>()
        val text = layout.layoutInput.text
        text.getStringAnnotations(NATIVE_LAYOUT_ANNOTATION, 0, text.length).forEach { annotation ->
            if (annotation.start < annotation.end) {
                val bounds = layout.getPathForRange(annotation.start, annotation.end).getBounds()
                ranges[annotation.item] = ranges[annotation.item]?.let {
                    Rect(minOf(it.left, bounds.left), minOf(it.top, bounds.top),
                        maxOf(it.right, bounds.right), maxOf(it.bottom, bounds.bottom))
                } ?: bounds
            }
        }
        entries.getOrPut(owner) { Entry() }.ranges = ranges
        changed()
    }
    fun remove(owner: Any) { entries.remove(owner); changed() }
    fun snapshot(density: Float): Map<String, List<Double>> {
        val document = root?.takeIf { it.isAttached } ?: return emptyMap()
        val result = linkedMapOf<String, List<Double>>()
        fun add(token: String, bounds: Rect) {
            if (result.size >= 12_000 || !bounds.left.isFinite() || !bounds.top.isFinite() ||
                !bounds.width.isFinite() || !bounds.height.isFinite()) return
            val previous = result[token]
            val left = bounds.left.toDouble() / density
            val top = bounds.top.toDouble() / density
            val right = bounds.right.toDouble() / density
            val bottom = bounds.bottom.toDouble() / density
            if (previous == null) result[token] = listOf(left, top, right-left, bottom-top)
            else {
                val x = minOf(left, previous[0]); val y = minOf(top, previous[1])
                result[token] = listOf(x, y, maxOf(right, previous[0]+previous[2])-x,
                    maxOf(bottom, previous[1]+previous[3])-y)
            }
        }
        entries.forEach { (owner, entry) ->
            val coordinates = entry.coordinates?.takeIf { it.isAttached } ?: return@forEach
            if (owner is String) {
                add(owner, document.localBoundingBoxOf(coordinates, clipBounds = false))
            } else entry.ranges?.forEach { (token, bounds) ->
                val corners = listOf(bounds.topLeft, bounds.topRight, bounds.bottomLeft, bounds.bottomRight)
                    .map { document.localPositionOf(coordinates, it) }
                add(token, Rect(corners.minOf { it.x }, corners.minOf { it.y },
                    corners.maxOf { it.x }, corners.maxOf { it.y }))
            }
        }
        return result
    }
}

@Composable
internal fun rememberNativeHtmlLayout(onBounds: ((Map<String, List<Double>>) -> Unit)?): NativeHtmlLayout? {
    if (onBounds == null) return null
    val layout = remember { NativeHtmlLayout() }
    val callback = rememberUpdatedState(onBounds)
    val density = LocalDensity.current.density
    LaunchedEffect(layout, density) {
        var previous: Map<String, List<Double>>? = null
        for (change in layout.changes) {
            withFrameNanos { }
            val bounds = layout.snapshot(density)
            if (bounds != previous) { previous = bounds; callback.value?.invoke(bounds) }
        }
    }
    DisposableEffect(layout) {
        onDispose { callback.value?.invoke(emptyMap()) }
    }
    return layout
}

@Composable
internal fun nativeHtmlLayoutModifier(layout: NativeHtmlLayout, owner: Any): Modifier {
    DisposableEffect(layout, owner) { onDispose { layout.remove(owner) } }
    return Modifier.onPlaced { layout.place(owner, it) }
}

@Composable
internal fun nativeHtmlNodeModifier(node: HtmlNode.Element): Modifier {
    val layout = LocalNativeHtmlLayout.current
    val token = node.attrs[NATIVE_LAYOUT_ATTRIBUTE]
    val callback = LocalHtmlNativeEventCallback.current
    val event = node.attrs["data-native-event-href"]?.takeIf { it.startsWith("native-html-js:") }
    val bounds = if (layout != null && token != null) nativeHtmlLayoutModifier(layout, token) else Modifier
    val positioned = htmlRelativePositionModifier(node).then(bounds).then(htmlOverflowModifier(node))
    return if (event != null && callback != null) positioned.clickable(enabled = "disabled" !in node.attrs) { callback(event) } else positioned
}
