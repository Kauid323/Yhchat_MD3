package com.yhchat.canary.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import com.google.re2j.Matcher
import com.google.re2j.Pattern

internal sealed interface MtsxRule {
    class Match(
        val pattern: Pattern,
        val styles: Map<Int, String> = emptyMap(),
        val children: Map<Int, List<MtsxRule>> = emptyMap(),
        val dynamic: Map<Int, MtsxColor> = emptyMap()
    ) : MtsxRule
    class Ref(val name: String) : MtsxRule
    class Group(val mode: String, val style: String?, val rules: List<MtsxRule>) : MtsxRule
    class Block(
        val start: MtsxRule, val end: MtsxRule, val style: String?, val body: String?,
        val required: Boolean, val endFirst: Boolean, val priority: Int,
        val rules: List<MtsxRule>, val failures: Set<MtsxRule> = emptySet(),
        val syntax: ((Matcher?) -> String?)? = null, val missing: String? = null
    ) : MtsxRule
}

/** Immutable after construction. Match cursors, output and limits are local to one code block. */
internal class MtsxEngine(source: String) {
    private val syntax = MtsxParser(source)
    val name: String = syntax.names.first()
    val extensions: List<String> = syntax.names.drop(1)

    fun highlight(
        code: String,
        dark: Boolean,
        resolve: (String) -> MtsxEngine? = { null }
    ): AnnotatedString {
        if (code.isEmpty() || code.length > 65536) return AnnotatedString(code)
        return try {
            Session(code, dark, resolve).render(syntax)
        } catch (_: Limit) {
            AnnotatedString(code)
        } catch (_: StackOverflowError) {
            AnnotatedString(code)
        }
    }

    private class Limit : RuntimeException()
    private class Hit(val end: Int, val matcher: Matcher? = null)
    private class Paint(val start: Int, var end: Int, var style: MtsxStyle)
    private class Cursor(val matcher: Matcher, var from: Int = -1, var next: Int = -1)

    private class Session(val code: String, val dark: Boolean, val resolve: (String) -> MtsxEngine?) {
        private val paints = mutableListOf<Paint>()
        private var steps = 1_500_000
        private var searchCost = 40_000_000L
        private val begin = System.nanoTime()

        private fun checkBudget(depth: Int) {
            if (--steps < 0 || depth > 48 || paints.size > 8192 || searchCost < 0 ||
                (steps % 256 == 0 && System.nanoTime() - begin > 500_000_000L)) throw Limit()
        }

        fun render(parser: MtsxParser): AnnotatedString {
            Scope(parser, code, 0).scan(parser.rules, 0)
            return buildAnnotatedString {
                append(code)
                if (paints.any { it.style.line != Color.Unspecified } || parser.lines.isNotEmpty()) {
                    val colored = paints.filter { it.style.line != Color.Unspecified }.sortedBy { it.start }
                    var index = 0
                    var offset = 0
                    for (line in code.lineSequence()) {
                        val end = offset + line.length
                        while (index < colored.size && colored[index].end <= offset) index++
                        val bg = colored.getOrNull(index)?.takeIf { it.start < end }?.style?.line
                            ?: parser.lines.firstOrNull {
                                searchCost -= (line.length + 1L) * it.first.programSize()
                                checkBudget(0)
                                it.first.matcher(line).matches()
                            }?.let { parser.styles.getValue(it.second)[dark].foreground }
                        if (bg != null && line.isNotEmpty()) addStyle(SpanStyle(background = bg), offset, end)
                        offset = end + if (code.startsWith("\r\n", end)) 2 else 1
                    }
                }
                for (paint in paints) if (paint.end > paint.start) {
                    addStyle(paint.style.span(), paint.start, paint.end)
                }
            }
        }

        // Isolate captures and end-first bodies so anchors and boundaries cannot see outside them.
        private inner class Scope(val parser: MtsxParser, val text: String, val base: Int) {
            private val cache = mutableMapOf<Pattern, Cursor>()

            private fun paint(name: String?, start: Int, end: Int = start): Paint? {
                if (name == null) return null
                val style = parser.styles.getValue(name.removePrefix("!!"))[dark]
                val actual = if (!name.startsWith("!!")) style else style.copy(
                    reset = true,
                    foreground = if (style.foreground == Color.Unspecified) mtsxBuiltInStyles.getValue("default")[dark].foreground else style.foreground
                )
                return Paint(base + start, base + end, actual).also { paints.add(it) }
            }

            fun scan(rules: List<MtsxRule>, depth: Int) {
                var pos = 0
                while (pos < text.length) {
                    checkBudget(depth)
                    pos = choose(rules, pos, depth)?.end ?: pos + 1
                }
            }

            private fun choose(rules: List<MtsxRule>, pos: Int, depth: Int, empty: Boolean = false): Hit? {
                for (rule in rules) {
                    val result = at(rule, pos, depth, empty)
                    if (result != null) return result
                }
                return null
            }

            // Speculative groups/blocks append only. Roll back their entire output on failure.
            private fun at(rule: MtsxRule, pos: Int, depth: Int, empty: Boolean = false): Hit? {
                checkBudget(depth)
                val mark = paints.size
                val hit = when (rule) {
                    is MtsxRule.Ref -> choose(parser.definitions.getValue(rule.name), pos, depth + 1, empty)
                    is MtsxRule.Match -> match(rule, pos, depth, empty)
                    is MtsxRule.Group -> {
                        val layer = paint(rule.style, pos)
                        val result = if (rule.mode == "select") choose(rule.rules, pos, depth + 1, empty)
                        else link(rule, pos, depth + 1)
                        if (result != null) layer?.end = base + result.end
                        result
                    }
                    is MtsxRule.Block -> block(rule, pos, depth + 1)
                }
                if (hit != null && (empty || hit.end > pos)) return hit
                if (paints.size > mark) paints.subList(mark, paints.size).clear()
                return null
            }

            private fun link(rule: MtsxRule.Group, pos: Int, depth: Int): Hit? {
                var next = pos
                for ((index, child) in rule.rules.withIndex()) {
                    val result = at(child, next, depth, true)
                    if (result == null) {
                        if (index == 0 || rule.mode == "linkAll") return null
                        break
                    }
                    next = result.end
                }
                return Hit(next)
            }

            private fun match(rule: MtsxRule.Match, pos: Int, depth: Int, empty: Boolean): Hit? {
                val pattern = rule.pattern
                val cursor = cache.getOrPut(pattern) { Cursor(pattern.matcher(text)) }
                // Cache the next occurrence including misses. Backtracking to before 'from' invalidates it.
                if (pos < cursor.from || cursor.next < pos) {
                    if ((text.length - pos + 1L) * pattern.programSize() > 40_000_000L) throw Limit()
                    cursor.from = pos
                    cursor.next = if (cursor.matcher.find(pos)) cursor.matcher.start() else Int.MAX_VALUE
                    val until = if (cursor.next == Int.MAX_VALUE) text.length else cursor.matcher.end()
                    searchCost -= (until - pos + 1L) * pattern.programSize()
                }
                if (cursor.next != pos) return null
                val matcher = cursor.matcher
                if (!empty && matcher.end() == pos) return null
                for ((group, name) in rule.styles) {
                    if (matcher.start(group) >= 0 && matcher.end(group) > matcher.start(group)) {
                        val dynamic = rule.dynamic[group]
                        if (dynamic == null) paint(name, matcher.start(group), matcher.end(group))
                        else {
                            val layer = paint(dynamic.base, matcher.start(group), matcher.end(group))
                                ?: Paint(base + matcher.start(group), base + matcher.end(group), MtsxStyle()).also { paints.add(it) }
                            layer.style = dynamic.apply(matcher, layer.style)
                        }
                    }
                }
                for ((group, children) in rule.children) {
                    if (matcher.start(group) >= 0 && matcher.end(group) > matcher.start(group)) {
                        Scope(parser, matcher.group(group)!!, base + matcher.start(group)).scan(children, depth + 1)
                    }
                }
                return Hit(matcher.end(), matcher)
            }

            private fun block(rule: MtsxRule.Block, pos: Int, depth: Int): Hit? {
                val layer = paint(rule.style, pos)
                val opening = at(rule.start, pos, depth, true) ?: return null
                val target = rule.syntax?.invoke(opening.matcher)?.let(resolve)?.syntax
                val bodyName = if (rule.syntax != null && target == null) rule.missing ?: rule.body else rule.body
                val body = paint(bodyName, opening.end)
                val nested = if (target == null || rule.endFirst) null else Scope(target, text, base)
                val count = if (nested == null) rule.rules.size else 1
                val priority = rule.priority.coerceAtMost(count)
                var p = opening.end
                var closing: Hit? = null
                search@ while (p <= text.length) {
                    checkBudget(depth)
                    if (rule.endFirst) {
                        closing = at(rule.end, p, depth, true)
                        if (closing != null) break
                    } else {
                        for (i in 0..count) {
                            if (i == priority) {
                                closing = at(rule.end, p, depth, true)
                                if (closing != null) break@search
                            }
                            if (i == count) break
                            if (p == text.length) continue
                            val result = if (nested != null) nested.choose(nested.parser.rules, p, depth)
                            else {
                                val child = rule.rules[i]
                                val fail = child in rule.failures
                                val hit = at(child, p, depth, fail)
                                if (fail && hit != null) return null
                                hit
                            }
                            if (result != null) {
                                p = result.end
                                continue@search
                            }
                        }
                    }
                    if (p == text.length) break
                    p++
                }
                if (closing == null && rule.required) return null
                if (rule.endFirst && p > opening.end) {
                    val child = Scope(target ?: parser, text.substring(opening.end, p), base + opening.end)
                    child.scan(target?.rules ?: rule.rules, depth)
                }
                val end = closing?.end ?: text.length
                layer?.end = base + end
                body?.end = base + p
                return Hit(end)
            }
        }
    }
}
