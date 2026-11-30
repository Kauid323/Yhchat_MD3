package com.yhchat.canary.ui.components.htmltext

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.sp
import com.hrm.latex.renderer.Latex
import com.hrm.latex.renderer.model.LatexConfig
import com.hrm.latex.renderer.model.LatexTheme
import com.hrm.latex.renderer.model.LatexThemeColors

@Composable
internal fun HtmlMathNode(node: HtmlNode.Element, inheritedText: CssStyle) {
    val latex = remember(node) { mathMlToLatex(node) }
    val style = node.style.mergeText(inheritedText)
    val color = style.color ?: MaterialTheme.colorScheme.onSurface
    val fontSize = style.fontSize ?: 14.sp
    if (latex == null) {
        Text(mathMlText(node), style = style.toComposeTextStyle())
    } else {
        val config = remember(color, fontSize) {
            val colors = LatexThemeColors(color = color)
            LatexConfig(fontSize = fontSize, theme = LatexTheme.auto(light = colors, dark = colors), accessibilityEnabled = true)
        }
        Box(Modifier.htmlBoxModel(node.style).horizontalScroll(rememberScrollState())) {
            Latex(latex = latex, config = config)
        }
    }
}

/** Presentation MathML subset. Unknown structures fall back to visible text. */
internal fun mathMlToLatex(node: HtmlNode.Element): String? {
    var budget = 2_048
    fun convert(element: HtmlNode.Element): String? {
        if (--budget < 0) return null
        val children = element.children.filterIsInstance<HtmlNode.Element>()
        if (element.tag in setOf("mi", "mn", "mo", "mtext")) {
            val text = element.children.filterIsInstance<HtmlNode.Text>().joinToString("") { it.text }.trim()
            budget -= text.length
            if (budget < 0) return null
            val escaped = escapeMathToken(text)
            return if (element.tag == "mtext") "\\text{$escaped}" else escaped
        }
        if (element.tag == "semantics") {
            return children.firstOrNull { it.tag !in mathAnnotationTags }?.let(::convert)
        }
        val args = children.map { convert(it) ?: return null }
        return when (element.tag) {
            "math", "mrow", "mstyle" -> args.joinToString("")
            "mfrac" -> if (args.size == 2) "\\frac{${args[0]}}{${args[1]}}" else null
            "msqrt" -> "\\sqrt{${args.joinToString("")}}"
            "mroot" -> if (args.size == 2) "\\sqrt[${args[1]}]{${args[0]}}" else null
            "msub" -> if (args.size == 2) "{${args[0]}}_{${args[1]}}" else null
            "msup" -> if (args.size == 2) "{${args[0]}}^{${args[1]}}" else null
            "msubsup" -> if (args.size == 3) "{${args[0]}}_{${args[1]}}^{${args[2]}}" else null
            else -> null
        }
    }
    return convert(node)?.takeIf { it.isNotBlank() }
}

private val mathAnnotationTags = setOf("annotation", "annotation-xml")

private fun mathMlText(node: HtmlNode): String = when (node) {
    is HtmlNode.Text -> node.text.trim()
    is HtmlNode.Element -> if (node.tag in mathAnnotationTags) "" else node.children.joinToString("") { mathMlText(it) }
}

private fun escapeMathToken(text: String): String = buildString {
    text.forEach { char ->
        append(when (char) {
            '\u2212' -> "-"
            '\u00b1' -> "\\pm "
            '\u00d7' -> "\\times "
            '\u00f7' -> "\\div "
            '\u2264' -> "\\leq "
            '\u2265' -> "\\geq "
            '\u2260' -> "\\neq "
            '\\' -> "\\backslash "
            '^' -> "\\hat{}"
            '~' -> "\\sim "
            '#', '$', '%', '&', '_', '{', '}' -> "\\$char"
            else -> char.toString()
        })
    }
}
