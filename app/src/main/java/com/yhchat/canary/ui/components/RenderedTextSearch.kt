package com.yhchat.canary.ui.components

import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.text.TextLayoutResult

/** A page-local index of laid out text. Hidden tabs, markup and link URLs are not results. */
class RenderedTextSearchState(val query: String) {
    internal class Target {
        val requester = BringIntoViewRequester()
        var layout: TextLayoutResult? = null
        var coordinates: LayoutCoordinates? = null
        var offsets: List<Int> = emptyList()
    }

    private data class Match(val target: Target, val offset: Int)
    private val targets = linkedSetOf<Target>()
    private var selected by mutableStateOf<Match?>(null)
    var resultCount by mutableIntStateOf(0)
        private set
    var currentResult by mutableIntStateOf(0)
        private set

    internal fun update(target: Target, layout: TextLayoutResult) {
        val changed = target.layout?.layoutInput?.text?.text != layout.layoutInput.text.text
        target.layout = layout
        if (changed) target.offsets = renderedTextMatchOffsets(layout.layoutInput.text.text, query)
        if (targets.add(target) || changed) refresh()
    }

    internal fun remove(target: Target) {
        if (targets.remove(target)) refresh()
    }

    private fun refresh() {
        resultCount = targets.sumOf { it.offsets.size }
        val active = selected
        if (active != null && (active.target !in targets || active.offset !in active.target.offsets)) {
            selected = null
            currentResult = 0
        } else if (active != null) {
            currentResult = orderedMatches().indexOf(active).let { if (it < 0) 0 else it + 1 }
        }
    }

    private fun orderedMatches(): List<Match> = targets
        .filter { it.coordinates?.isAttached == true && it.layout != null }
        .flatMap { target -> target.offsets.map { Match(target, it) } }
        .sortedWith(compareBy<Match> {
            it.target.coordinates!!.positionInRoot().y + it.target.layout!!.getBoundingBox(it.offset).top
        }.thenBy {
            it.target.coordinates!!.positionInRoot().x + it.target.layout!!.getBoundingBox(it.offset).left
        })

    /** Re-read geometry on every click: images, expanded details and tabs can change the order. */
    suspend fun move(forward: Boolean) {
        val matches = orderedMatches()
        if (matches.isEmpty()) return
        val previous = matches.indexOf(selected)
        val index = when {
            previous < 0 -> if (forward) 0 else matches.lastIndex
            forward -> (previous + 1) % matches.size
            else -> (previous - 1 + matches.size) % matches.size
        }
        val match = matches[index]
        selected = match
        currentResult = index + 1
        // A small character/line rect lets both vertical and horizontal parents reveal this occurrence.
        match.target.requester.bringIntoView(match.target.layout!!.getBoundingBox(match.offset).inflate(8f))
    }

    internal fun activeOffset(target: Target): Int? = selected?.takeIf { it.target === target }?.offset
}

internal fun renderedTextMatchOffsets(text: String, query: String): List<Int> {
    if (query.isBlank()) return emptyList()
    return buildList {
        var from = 0
        while (from < text.length) {
            val found = text.indexOf(query, from, ignoreCase = true)
            if (found < 0) break
            add(found)
            from = found + query.length
        }
    }
}

internal val LocalRenderedTextSearch = compositionLocalOf<RenderedTextSearchState?> { null }

internal class RenderedTextSearchBinding(
    val modifier: Modifier,
    val onTextLayout: (TextLayoutResult) -> Unit
)

private val emptySearchBinding = RenderedTextSearchBinding(Modifier) { }

@Composable
internal fun rememberRenderedTextSearchBinding(): RenderedTextSearchBinding {
    val state = LocalRenderedTextSearch.current
    if (state == null || state.query.isBlank()) return emptySearchBinding
    val target = remember(state) { RenderedTextSearchState.Target() }
    DisposableEffect(state, target) {
        onDispose { state.remove(target) }
    }
    val activeColor = androidx.compose.material3.MaterialTheme.colorScheme.primary
    return remember(state, target, activeColor) {
            RenderedTextSearchBinding(
                Modifier.bringIntoViewRequester(target.requester)
                    .onGloballyPositioned { target.coordinates = it }
                    .drawWithContent {
                        drawContent()
                        val offset = state.activeOffset(target)
                        val layout = target.layout
                        if (offset != null && layout != null) {
                            // Outline the active match after text drawing, retaining existing span backgrounds.
                            val end = (offset + state.query.length - 1).coerceAtMost(layout.layoutInput.text.lastIndex)
                            val startLine = layout.getLineForOffset(offset)
                            val endLine = layout.getLineForOffset(end)
                            for (line in startLine..endLine) {
                                val first = maxOf(offset, layout.getLineStart(line))
                                val last = minOf(end, layout.getLineEnd(line, visibleEnd = true) - 1)
                                if (last < first) continue
                                var rect: Rect = layout.getBoundingBox(first)
                                for (character in first + 1..last) {
                                    val next = layout.getBoundingBox(character)
                                    rect = Rect(minOf(rect.left, next.left), minOf(rect.top, next.top), maxOf(rect.right, next.right), maxOf(rect.bottom, next.bottom))
                                }
                                drawRect(activeColor, Offset(rect.left, rect.top), rect.size, style = Stroke(2f))
                            }
                        }
                    },
                onTextLayout = { state.update(target, it) }
            )
    }
}
