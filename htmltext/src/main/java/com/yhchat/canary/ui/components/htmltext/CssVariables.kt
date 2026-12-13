package com.yhchat.canary.ui.components.htmltext

/** Values in [variables] are computed in this element's context, never raw inherited var() text. */
internal data class ResolvedCssVariables(val variables: Map<String, String>, val declarations: String)

private const val CSS_VARIABLE_MAX_INPUT = 512 * 1024
private const val CSS_VARIABLE_MAX_VALUE = 16 * 1024
private const val CSS_VARIABLE_MAX_OUTPUT = 256 * 1024
private const val CSS_VARIABLE_MAX_COUNT = 512
private const val CSS_VARIABLE_MAX_DEPTH = 64
private const val CSS_VARIABLE_MAX_WORK = 2 * 1024 * 1024
private val variableImportant = Regex("!\\s*important\\s*$", RegexOption.IGNORE_CASE)

private data class VariableDeclaration(val name: String, val value: String, val important: Boolean, val order: Int)
private data class VariableCall(val end: Int, val name: String, val fallback: String?)

/**
 * Resolve the already specificity/source-ordered author declarations on one element.
 * Custom properties inherit computed values: a child changing --y cannot rebind an
 * inherited --x that was computed from var(--y) on its parent.
 *
 * Undefined/cyclic variables invalidate a declaration unless that use supplies a
 * fallback. Cycles include references inside otherwise unused fallbacks, as required
 * by the custom-property dependency graph. Invalid local variables shadow inherited
 * ones. This does not evaluate calc(), registered @property syntax, or CSS escapes in
 * custom-property identifiers; the ordinary CSS parser retains its existing scope.
 */
internal fun resolveCssVariables(style: String, inherited: Map<String, String>): ResolvedCssVariables {
    if (style.length > CSS_VARIABLE_MAX_INPUT) return ResolvedCssVariables(emptyMap(), "")
    return try {
        CssVariableResolver(style, inherited).resolve()
    } catch (_: CssVariableBudgetExceeded) {
        // Deterministic bounded fallback, not a partially computed cascade.
        ResolvedCssVariables(emptyMap(), "")
    }
}

private class CssVariableBudgetExceeded : RuntimeException()

private class CssVariableResolver(style: String, inherited: Map<String, String>) {
    private var work = 0
    private fun spend(amount: Int = 1) {
        work += amount
        if (work > CSS_VARIABLE_MAX_WORK) throw CssVariableBudgetExceeded()
    }
    private val parents = linkedMapOf<String, String>()
    private val winners = linkedMapOf<String, VariableDeclaration>()
    private val custom = linkedMapOf<String, VariableDeclaration>()
    private val computed = mutableMapOf<String, String?>()
    private val cyclic = mutableSetOf<String>()

    init {
        var parentSize = 0
        inherited.entries.take(CSS_VARIABLE_MAX_COUNT).forEach { (name, value) ->
            parentSize += name.length + value.length
            if (parentSize > CSS_VARIABLE_MAX_OUTPUT) throw CssVariableBudgetExceeded()
            if (name.startsWith("--") && value.length <= CSS_VARIABLE_MAX_VALUE) parents[name] = value
        }
        val declarations = readCssDeclarations(style)
        if (declarations.size > 4096) throw CssVariableBudgetExceeded()
        declarations.forEachIndexed { order, (name, rawValue) ->
            spend(rawValue.length)
            // !important is a declaration priority only when outside quotes / groups.
            val suffix = variableImportant.find(rawValue)
            val important = suffix != null && isTopLevel(rawValue, suffix.range.first)
            val value = if (important) rawValue.substring(0, suffix!!.range.first).trimEnd() else rawValue
            val previous = winners[name]
            if (previous == null || important || !previous.important) {
                winners[name] = VariableDeclaration(name, value, important, order)
            }
        }
        winners.values.filter { it.name.startsWith("--") }.forEach { custom[it.name] = it }
        if (custom.size > CSS_VARIABLE_MAX_COUNT) throw CssVariableBudgetExceeded()
    }

    fun resolve(): ResolvedCssVariables {
        findCycles()
        val variables = LinkedHashMap(parents)
        custom.keys.forEach { name ->
            val value = resolveVariable(name, 0)
            if (value == null) variables.remove(name) else variables[name] = value
        }
        if (variables.size > CSS_VARIABLE_MAX_COUNT || variables.entries.sumOf { it.key.length + it.value.length } > CSS_VARIABLE_MAX_OUTPUT) {
            throw CssVariableBudgetExceeded()
        }
        val output = StringBuilder()
        winners.values.sortedBy { it.order }.forEach { declaration ->
            if (declaration.name.startsWith("--")) return@forEach
            val value = expand(declaration.value, 0) ?: return@forEach
            if (value.isBlank()) return@forEach
            val rendered = declaration.name + ":" + value + (if (declaration.important) " !important" else "") + ";"
            if (output.length + rendered.length > CSS_VARIABLE_MAX_OUTPUT) throw CssVariableBudgetExceeded()
            output.append(rendered)
        }
        return ResolvedCssVariables(variables.toMap(), output.toString())
    }

    private fun findCycles() {
        val edges = custom.mapValues { (_, declaration) ->
            val refs = linkedSetOf<String>()
            walkVariables(declaration.value) { call -> refs.add(call.name) }
            refs.filter { it in custom }
        }
        val visited = mutableSetOf<String>()
        val path = mutableListOf<String>()
        fun visit(name: String) {
            spend()
            val at = path.indexOf(name)
            if (at >= 0) { cyclic.addAll(path.subList(at, path.size)); return }
            if (!visited.add(name)) return
            if (path.size >= CSS_VARIABLE_MAX_DEPTH) throw CssVariableBudgetExceeded()
            path.add(name)
            edges[name].orEmpty().forEach(::visit)
            path.removeAt(path.lastIndex)
        }
        custom.keys.forEach(::visit)
    }

    private fun resolveVariable(name: String, depth: Int): String? {
        spend()
        if (name !in custom) return parents[name]
        if (computed.containsKey(name)) return computed[name]
        if (name in cyclic || depth > CSS_VARIABLE_MAX_DEPTH) return null
        val raw = custom.getValue(name).value
        val result = when (raw.trim().lowercase()) {
            "inherit", "unset" -> parents[name]
            "initial" -> null
            // No lower author/user origin is modeled here; revert falls back to inherited state.
            "revert", "revert-layer" -> parents[name]
            else -> expand(raw, depth + 1)
        }
        computed[name] = result
        return result
    }

    private fun expand(value: String, depth: Int): String? {
        if (depth > CSS_VARIABLE_MAX_DEPTH || value.length > CSS_VARIABLE_MAX_VALUE) return null
        val out = StringBuilder()
        var index = 0
        var quote: Char? = null
        while (index < value.length) {
            spend()
            val char = value[index]
            if (char == '\\') {
                out.append(char)
                if (++index < value.length) out.append(value[index++])
                continue
            }
            if (quote != null) {
                out.append(char)
                if (char == quote) quote = null
                index++
            } else if (char == '\'' || char == '"') {
                quote = char; out.append(char); index++
            } else if (isVarStart(value, index)) {
                val call = parseCall(value, index) ?: return null
                val replacement = resolveVariable(call.name, depth + 1)
                    ?: call.fallback?.let { expand(it, depth + 1) } ?: return null
                if (out.length + replacement.length > CSS_VARIABLE_MAX_VALUE) return null
                out.append(replacement)
                index = call.end
            } else {
                out.append(char); index++
            }
            if (out.length > CSS_VARIABLE_MAX_VALUE) return null
        }
        val resolved = out.toString()
        return if (quote == null && isValidTokenValue(resolved)) resolved else null
    }

    private fun walkVariables(value: String, onCall: (VariableCall) -> Unit) {
        var index = 0
        var quote: Char? = null
        while (index < value.length) {
            spend()
            val char = value[index]
            if (char == '\\') { index += 2; continue }
            if (quote != null) { if (char == quote) quote = null; index++; continue }
            if (char == '\'' || char == '"') { quote = char; index++; continue }
            if (isVarStart(value, index)) parseCall(value, index)?.let(onCall)
            // Do not skip the arguments: fallback references also participate in cycles.
            index++
        }
    }

    private fun isVarStart(value: String, index: Int): Boolean =
        value.regionMatches(index, "var(", 0, 4, ignoreCase = true) &&
            (index == 0 || !(value[index - 1].isLetterOrDigit() || value[index - 1] == '_' || value[index - 1] == '-'))

    private fun parseCall(value: String, start: Int): VariableCall? {
        val stack = ArrayDeque<Char>()
        stack.addLast(')')
        var quote: Char? = null
        var comma = -1
        var index = start + 4
        while (index < value.length) {
            spend()
            val char = value[index]
            if (char == '\\') { index += 2; continue }
            if (quote != null) { if (char == quote) quote = null; index++; continue }
            if (char == '\'' || char == '"') { quote = char; index++; continue }
            when (char) {
                '(' -> stack.addLast(')')
                '[' -> stack.addLast(']')
                '{' -> stack.addLast('}')
                ')', ']', '}' -> {
                    if (stack.lastOrNull() != char) return null
                    stack.removeLast()
                    if (stack.isEmpty()) {
                        val name = value.substring(start + 4, if (comma < 0) index else comma).trim()
                        if (name.length <= 2 || !name.startsWith("--") || name.any { it.isWhitespace() || it in "(),[]{}\\\"'" }) return null
                        return VariableCall(index + 1, name, if (comma < 0) null else value.substring(comma + 1, index))
                    }
                }
                ',' -> if (stack.size == 1 && comma < 0) comma = index
            }
            if (stack.size > CSS_VARIABLE_MAX_DEPTH) return null
            index++
        }
        return null
    }

    /** Substitution must not manufacture another declaration or a new !important priority. */
    private fun isValidTokenValue(value: String): Boolean {
        val stack = ArrayDeque<Char>()
        var quote: Char? = null
        var index = 0
        while (index < value.length) {
            spend()
            val char = value[index]
            if (char == '\\') { index += 2; continue }
            if (quote != null) {
                if (char == quote) quote = null
                else if (char == '\n' || char == '\r') return false
            } else when (char) {
                '\'', '"' -> quote = char
                '(' -> stack.addLast(')')
                '[' -> stack.addLast(']')
                '{' -> stack.addLast('}')
                ')', ']', '}' -> {
                    if (stack.lastOrNull() != char) return false
                    stack.removeLast()
                }
                ';', '!' -> if (stack.isEmpty()) return false
            }
            if (stack.size > CSS_VARIABLE_MAX_DEPTH) return false
            index++
        }
        return quote == null && stack.isEmpty()
    }

    private fun isTopLevel(value: String, end: Int): Boolean {
        var quote: Char? = null
        var depth = 0
        var index = 0
        while (index < end) {
            spend()
            val char = value[index]
            if (char == '\\') { index += 2; continue }
            if (quote != null) { if (char == quote) quote = null }
            else when (char) {
                '\'', '"' -> quote = char
                '(', '[', '{' -> depth++
                ')', ']', '}' -> depth--
            }
            index++
        }
        return quote == null && depth == 0
    }
}
