package com.yhchat.canary.ui.chat.ChatComponents

import android.icu.text.BreakIterator
import java.util.Locale

internal enum class EditKind { Modified, Removed, Added }

internal data class EditRange(val start: Int, val end: Int, val kind: EditKind)

internal data class MessageEditDiff(val before: List<EditRange>, val after: List<EditRange>)

// Compare user-perceived characters, then translate back to the UTF-16 offsets Compose needs.
private class Graphemes(val text: String) {
    private val offsets = IntArray(text.length + 1)
    val size: Int

    init {
        val iterator = BreakIterator.getCharacterInstance(Locale.ROOT)
        iterator.setText(text)
        var count = 0
        var end = iterator.next()
        while (end != BreakIterator.DONE) {
            offsets[++count] = end
            end = iterator.next()
        }
        size = count
    }

    operator fun get(index: Int): Int = offsets[index]

    fun matches(i: Int, other: Graphemes, j: Int): Boolean {
        val length = offsets[i + 1] - offsets[i]
        return length == other[j + 1] - other[j] && text.regionMatches(offsets[i], other.text, other[j], length)
    }
}

/** Unchanged runs on one path through the edit graph, ordered from last to first. */
private class Match(val x: Int, val y: Int, val length: Int, val previous: Match?)

// Bounded Myers search. A massive rewrite falls back to one changed middle, never truncated text.
private fun commonRuns(a: Graphemes, b: Graphemes, start: Int, endA: Int, endB: Int): Match? {
    if (start == endA || start == endB) return null
    val limit = minOf(768, (endA - start) + (endB - start))
    val center = limit + 1
    val furthest = IntArray(2 * limit + 3) { start }
    val paths = arrayOfNulls<Match>(furthest.size)
    // The common prefix has already been consumed, so distance zero ends at (start, start).
    for (distance in 1..limit) {
        for (diagonal in -distance..distance step 2) {
            val i = center + diagonal
            val insert = diagonal == -distance ||
                (diagonal != distance && furthest[i - 1] < furthest[i + 1])
            val from = if (insert) i + 1 else i - 1
            var x = furthest[from] + if (insert) 0 else 1
            var y = x - diagonal
            val x0 = x
            val y0 = y
            while (x < endA && y < endB && a.matches(x, b, y)) {
                x++
                y++
            }
            furthest[i] = x
            paths[i] = if (x == x0) paths[from] else Match(x0, y0, x - x0, paths[from])
            if (x == endA && y == endB) return paths[i]
        }
    }
    return null
}

internal fun messageEditDiff(old: String, new: String): MessageEditDiff {
    if (old == new) return MessageEditDiff(emptyList(), emptyList())
    val a = Graphemes(old)
    val b = Graphemes(new)
    var start = 0
    while (start < minOf(a.size, b.size) && a.matches(start, b, start)) start++
    var x = a.size
    var y = b.size
    while (x > start && y > start && a.matches(x - 1, b, y - 1)) {
        x--
        y--
    }

    val before = mutableListOf<EditRange>()
    val after = mutableListOf<EditRange>()
    fun markGap(left: Int, right: Int) {
        val kind = when {
            left == x -> EditKind.Added
            right == y -> EditKind.Removed
            else -> EditKind.Modified
        }
        if (left < x) before.add(EditRange(a[left], a[x], kind))
        if (right < y) after.add(EditRange(b[right], b[y], kind))
    }
    var run = commonRuns(a, b, start, x, y)
    while (run != null) {
        markGap(run.x + run.length, run.y + run.length)
        x = run.x
        y = run.y
        run = run.previous
    }
    markGap(start, start)
    return MessageEditDiff(before.asReversed(), after.asReversed())
}
