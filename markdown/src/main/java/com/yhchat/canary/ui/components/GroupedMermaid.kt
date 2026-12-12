package com.yhchat.canary.ui.components

import com.hrm.diagram.core.ir.Direction
import com.hrm.diagram.core.ir.Node
import com.hrm.diagram.core.ir.NodeShape
import com.hrm.diagram.core.ir.RichLabel
import com.hrm.diagram.core.streaming.IrPatch
import com.hrm.diagram.parser.mermaid.MermaidFlowchartParser
import com.hrm.diagram.parser.mermaid.MermaidFrontend

private val flowchartHeader = Regex("(?:graph|flowchart)[ \\t]+(?:TB|TD|BT|LR|RL);?")
private val subgraphStart = Regex("subgraph[ \\t]+(.+)")
private val labeledSubgraph = Regex("[\\p{L}\\p{N}_-]+\\s*\\[(.+)]")

/** diagram-render 1.1.0 handles clusters in DOT, but not in its Mermaid flowchart parser. */
internal fun groupedMermaidAsDot(source: String): String? {
    val lines = source.removePrefix("\uFEFF").lineSequence().iterator()
    var header = ""
    while (lines.hasNext()) {
        header = lines.next().trim()
        if (header.isNotEmpty() && !header.startsWith("%%")) break
    }
    if (!flowchartHeader.matches(header)) return null
    if (!source.lineSequence().any { subgraphStart.matches(it.trim()) }) return null

    val lexer = MermaidFrontend.createLexingSession()
    val parser = MermaidFlowchartParser()
    var offset = 0
    fun parse(line: String): List<IrPatch> {
        val tokens = lexer.feed("$line\n", offset, eos = true)
        offset += line.length + 1
        return parser.acceptLine(tokens.filterNot(MermaidFrontend::isNewlineToken)).patches
    }
    parse(header.removeSuffix(";"))
    if (!parser.headerSeen) return null

    val root = MermaidDotGroup()
    val stack = ArrayDeque<MermaidDotGroup>().apply { addLast(root) }
    val styles = mutableMapOf<String, MutableMap<String, String>>()
    var groupCount = 0
    for (raw in lines) {
        val line = raw.trim().removeSuffix(";").trimEnd()
        if (line.isEmpty() || line.startsWith("%%")) continue
        val group = subgraphStart.matchEntire(line)?.groupValues?.get(1)
        if (group != null) {
            // Bound nesting before passing it to the DOT parser's recursive cluster handling.
            if (stack.size >= 32 || group.startsWith("--")) return null
            val title = labeledSubgraph.matchEntire(group)?.groupValues?.get(1) ?: group
            val child = MermaidDotGroup(++groupCount, title.trim().removeSurrounding("\""))
            stack.last().groups += child
            stack.addLast(child)
            continue
        }
        if (line == "end") {
            if (stack.size == 1) return null
            stack.removeLast()
            continue
        }
        val style = MermaidFrontend.parseNodeStyleLine(line)
        if (style != null) {
            val decl = style.decl
            if (style.diagnostics.isNotEmpty() || decl.extras.isNotEmpty() ||
                decl.strokeDashArrayPx != null || decl.fontWeight != null || decl.italic != null
            ) return null
            for (id in style.nodeIds) {
                val attrs = styles.getOrPut(id) { linkedMapOf() }
                decl.fill?.let { attrs["fillcolor"] = rgbHex(it.argb) }
                decl.stroke?.let { attrs["color"] = rgbHex(it.argb) }
                decl.textColor?.let { attrs["fontcolor"] = rgbHex(it.argb) }
                decl.strokeWidthPx?.let { attrs["penwidth"] = it.toString() }
                decl.fontFamily?.let { attrs["fontname"] = it }
                decl.fontSizePx?.let { attrs["fontsize"] = it.toString() }
            }
            continue
        }
        for (patch in parse(line)) {
            when (patch) {
                is IrPatch.AddNode -> stack.last().nodes += patch.node
                is IrPatch.AddDiagnostic -> return null
                else -> Unit
            }
        }
    }
    if (stack.size != 1 || groupCount == 0) return null
    val graph = parser.snapshot()
    if (graph.nodes.isEmpty()) return null
    // Keep IDs separate from user text to avoid DOT keyword collisions and slug collisions.
    val ids = graph.nodes.mapIndexed { index, node -> node.id to "m$index" }.toMap()
    if (styles.keys.any { id -> graph.nodes.none { it.id.value == id } }) return null

    return buildString {
        append("digraph {\n  rankdir=")
        append(if (parser.direction == Direction.TB) "TB" else parser.direction.name)
        append(";\n")
        fun emit(group: MermaidDotGroup) {
            if (group.index != 0) {
                append("subgraph cluster_").append(group.index).append(" {\n")
                append("label=").append(dotQuoted(group.title)).append(";\n")
            }
            for (node in group.nodes) {
                val label = (node.label as? RichLabel.Plain)?.text?.removeSurrounding("\"") ?: node.id.value
                append(ids.getValue(node.id)).append(" [label=").append(dotQuoted(label))
                val attrs = styles[node.id.value]
                when (node.shape) {
                    NodeShape.RoundedBox -> append(",shape=box,style=rounded")
                    NodeShape.Circle -> append(",shape=circle")
                    NodeShape.Diamond -> append(",shape=diamond")
                    else -> append(",shape=box")
                }
                attrs?.forEach { (key, value) -> append(',').append(key).append('=').append(dotQuoted(value)) }
                append("];\n")
            }
            group.groups.forEach(::emit)
            if (group.index != 0) append("}\n")
        }
        emit(root)
        // Write edges outside clusters so cross-group endpoints do not become members of both.
        for (edge in graph.edges) {
            append(ids.getValue(edge.from)).append(" -> ").append(ids.getValue(edge.to))
            (edge.label as? RichLabel.Plain)?.let {
                append(" [label=").append(dotQuoted(it.text.removeSurrounding("\""))).append(']')
            }
            append(";\n")
        }
        append('}')
    }
}

private class MermaidDotGroup(val index: Int = 0, val title: String = "") {
    val nodes = mutableListOf<Node>()
    val groups = mutableListOf<MermaidDotGroup>()
}

private fun dotQuoted(value: String): String =
    "\"${value.replace("\\", "\\\\").replace("\"", "\\\"")}\""

private fun rgbHex(argb: Int): String = "#" + (argb and 0xffffff).toString(16).padStart(6, '0')
