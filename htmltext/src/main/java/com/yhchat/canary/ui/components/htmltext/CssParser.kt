package com.yhchat.canary.ui.components.htmltext

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * CSS 样式数据类
 */
data class CssStyle(
    val color: Color? = null,
    val backgroundColor: Color? = null,
    val fontSize: TextUnit? = null,
    val fontWeight: FontWeight? = null,
    val fontStyle: FontStyle? = null,
    val textDecoration: TextDecoration? = null,
    val textAlign: TextAlign? = null,
    val width: Dp? = null,
    val maxWidth: Dp? = null,
    val minWidth: Dp? = null,
    val height: Dp? = null,
    val minHeight: Dp? = null,
    val maxHeight: Dp? = null,
    /**
     * 百分比宽高。
     *
     * 这段 HTML 里 `width:24px` 是绝对的，但真实世界的富文本经常写 `width:100%`、
     * `border-radius:50%`。百分比没法在解析期换算成 Dp（要知道父容器宽度），
     * 所以单独存一份，由渲染层用 BoxWithConstraints 的可用宽度去解析。
     */
    val widthPercent: Float? = null,
    val heightPercent: Float? = null,
    val margin: Dp? = null,
    val marginTop: Dp? = null,
    val marginRight: Dp? = null,
    val marginBottom: Dp? = null,
    val marginLeft: Dp? = null,
    /** margin: auto —— 用于水平居中 */
    val marginAuto: Boolean = false,
    val padding: Dp? = null,
    val paddingTop: Dp? = null,
    val paddingRight: Dp? = null,
    val paddingBottom: Dp? = null,
    val paddingLeft: Dp? = null,
    val borderRadius: Dp? = null,
    /** border-radius: 50% —— 圆形头像就靠它 */
    val borderRadiusIsCircle: Boolean = false,
    val border: String? = null,
    val borderTop: String? = null,
    val borderRight: String? = null,
    val borderBottom: String? = null,
    val borderLeft: String? = null,
    val boxShadow: String? = null,
    val lineHeight: TextUnit? = null,
    val lineHeightMultiplier: Float? = null,
    val fontFamily: String? = null,
    val backgroundGradient: List<Color>? = null,
    val display: String? = null,
    val flexDirection: String? = null,
    val alignItems: String? = null,
    val gap: Dp? = null,
    val gridTemplateColumns: String? = null,
    val rowGap: Dp? = null,
    val columnGap: Dp? = null,
    val justifyItems: String? = null,
    val flex: Float? = null,
    val flexGrow: Float? = null,
    val flexShrink: Float? = null,
    val flexWrap: String? = null,
    val justifyContent: String? = null,
    val objectFit: String? = null,
    val wordWrap: String? = null,
    val whiteSpace: String? = null,
    val borderCollapse: String? = null,
    val borderSpacing: Dp? = null,
    val listStyleType: String? = null,
    val transition: String? = null,
    val outline: String? = null,
    /**
     * `color: inherit` —— 显式要求继承父级颜色。
     *
     * 必须和"没写 color"区分开：链接默认会被染成主题色并加下划线，
     * 而 `color:inherit;text-decoration:none` 是作者明确要求"看起来像普通文字"。
     * 两者都解析成 `color == null` 的话，这个意图就丢了。
     */
    val colorInherit: Boolean = false,
    val backgroundImage: String? = null,
    val backgroundImageSize: String? = null,
    val maxWidthPercent: Float? = null
)

/**
 * CSS 解析器
 */
object CssParser {

    private data class BoxValues(
        val top: Dp? = null,
        val right: Dp? = null,
        val bottom: Dp? = null,
        val left: Dp? = null
    )

    /**
     * 解析 style 属性字符串
     */
    fun parseStyle(styleString: String, darkTheme: Boolean = false, viewportWidthDp: Float? = null, viewportHeightDp: Float? = null, fontSizeDp: Float = 16f, rootFontSizeDp: Float = 16f): CssStyle {
        val inheritedLengths = CssLengthContext(viewportWidthDp, viewportHeightDp, fontSizeDp, rootFontSizeDp)
        val properties = mutableMapOf<String, String>()

        // 分割 CSS 属性
        val importantProperties = mutableSetOf<String>()
        readCssDeclarations(styleString).flatMap { (name, value) -> expandLogicalDeclaration(name, value) }.forEach { (property, rawValue) ->
            val important = Regex("(?i)\\s*!important\\s*$").containsMatchIn(rawValue)
            val value = rawValue.replace(Regex("(?i)\\s*!important\\s*$"), "").trim()
            if (important || property !in importantProperties) {
                properties[property] = value
                if (important) importantProperties.add(property)
            }
        }

        val resolvedFontSize = properties["font-size"]?.let { parseFontSize(it, inheritedLengths) }
        val lengths = inheritedLengths.copy(fontSizeDp = resolvedFontSize?.value ?: fontSizeDp)
        val marginBox = parseBoxValues(properties["margin"], lengths)
        val paddingBox = parseBoxValues(properties["padding"], lengths)
        val parsedLineHeight = properties["line-height"]?.let { parseLineHeight(it, lengths) }
        val flexParts = properties["flex"]?.let { parseFlexShorthand(it) }
        val listStyleType = properties["list-style-type"]
            ?: properties["list-style"]?.let { parseListStyleType(it) }
        val backgroundShorthand = properties["background"]
        val imageValue = properties["background-image"] ?: backgroundShorthand
        val resolvedBackgroundColor = properties["background-color"]?.let { parseColor(it, darkTheme) }
            ?: backgroundShorthand?.let { parseBackgroundColor(it, darkTheme) }
        val radiusRaw = properties["border-radius"]
        val colorRaw = properties["color"]?.trim()

        return CssStyle(
            color = colorRaw?.let { parseColor(it, darkTheme) },
            // color:inherit 单独记下来：它要求"跟随父级"，不能当作"没设置"
            colorInherit = colorRaw?.equals("inherit", ignoreCase = true) == true,
            backgroundColor = resolvedBackgroundColor,
            fontSize = resolvedFontSize,
            fontWeight = properties["font-weight"]?.let { parseFontWeight(it) },
            fontStyle = properties["font-style"]?.let { parseFontStyle(it) },
            textDecoration = properties["text-decoration"]?.let { parseTextDecoration(it) },
            textAlign = properties["text-align"]?.let { parseTextAlign(it) },
            width = properties["width"]?.let { parseDimension(it, lengths) },
            maxWidth = properties["max-width"]?.let { parseDimension(it, lengths) },
            minWidth = properties["min-width"]?.let { parseDimension(it, lengths) },
            height = properties["height"]?.let { parseDimension(it, lengths) },
            maxHeight = properties["max-height"]?.let { parseDimension(it, lengths) },
            minHeight = properties["min-height"]?.let { parseDimension(it, lengths) },
            widthPercent = properties["width"]?.let { parsePercent(it) },
            heightPercent = properties["height"]?.let { parsePercent(it) },
            margin = properties["margin"]?.let { parseSingleDimension(it, lengths) },
            marginTop = properties["margin-top"]?.let { parseDimension(it, lengths) } ?: marginBox.top,
            marginRight = properties["margin-right"]?.let { parseDimension(it, lengths) } ?: marginBox.right,
            marginBottom = properties["margin-bottom"]?.let { parseDimension(it, lengths) } ?: marginBox.bottom,
            marginLeft = properties["margin-left"]?.let { parseDimension(it, lengths) } ?: marginBox.left,
            // margin:0 auto 是块级居中的写法，Android 上没有 auto 的概念，
            // 记一个标记让渲染层用 CenterHorizontally 代替
            marginAuto = properties["margin-left"]?.equals("auto", true) == true &&
                properties["margin-right"]?.equals("auto", true) == true,
            padding = properties["padding"]?.let { parseSingleDimension(it, lengths) },
            paddingTop = properties["padding-top"]?.let { parseDimension(it, lengths) } ?: paddingBox.top,
            paddingRight = properties["padding-right"]?.let { parseDimension(it, lengths) } ?: paddingBox.right,
            paddingBottom = properties["padding-bottom"]?.let { parseDimension(it, lengths) } ?: paddingBox.bottom,
            paddingLeft = properties["padding-left"]?.let { parseDimension(it, lengths) } ?: paddingBox.left,
            borderRadius = radiusRaw?.let { parseDimension(it, lengths) },
            // border-radius:50% 换算不出 Dp（要看元素尺寸），单独标记成圆形
            borderRadiusIsCircle = radiusRaw?.let { it.contains("%") && (parsePercent(it) ?: 0f) >= 50f } == true,
            border = properties["border"],
            borderTop = properties["border-top"],
            borderRight = properties["border-right"],
            borderBottom = properties["border-bottom"],
            borderLeft = properties["border-left"],
            boxShadow = properties["box-shadow"],
            lineHeight = parsedLineHeight?.first,
            lineHeightMultiplier = parsedLineHeight?.second,
            fontFamily = properties["font-family"],
            backgroundGradient = properties["background"]?.let { parseGradient(it, darkTheme) }
                ?: properties["background-image"]?.let { parseGradient(it, darkTheme) },
            display = properties["display"],
            flexDirection = properties["flex-direction"],
            alignItems = properties["align-items"],
            justifyItems = properties["justify-items"],
            gridTemplateColumns = properties["grid-template-columns"],
            rowGap = properties["row-gap"]?.let { parseDimension(it, lengths) }?.takeIf { it.value >= 0f },
            columnGap = properties["column-gap"]?.let { parseDimension(it, lengths) }?.takeIf { it.value >= 0f },
            gap = properties["row-gap"]?.let { parseDimension(it, lengths) }?.takeIf { it.value >= 0f },
            flex = properties["flex"]?.toFloatOrNull() ?: flexParts?.first,
            flexGrow = properties["flex-grow"]?.toFloatOrNull() ?: flexParts?.first,
            flexShrink = properties["flex-shrink"]?.toFloatOrNull() ?: flexParts?.second,
            flexWrap = properties["flex-wrap"],
            justifyContent = properties["justify-content"],
            objectFit = properties["object-fit"],
            wordWrap = properties["word-wrap"],
            whiteSpace = properties["white-space"],
            borderCollapse = properties["border-collapse"],
            borderSpacing = properties["border-spacing"]?.let { parseSingleDimension(it, lengths) },
            listStyleType = listStyleType,
            transition = properties["transition"],
            outline = properties["outline"],
            backgroundImage = imageValue?.let(::parseBackgroundImage),
            backgroundImageSize = properties["background-size"]?.lowercase()
                ?: backgroundShorthand?.let { splitCssTopLevel(it, '/').getOrNull(1) }
                    ?.let(::splitCssLengthTokens)?.firstOrNull()?.lowercase(),
            maxWidthPercent = properties["max-width"]?.let(::parsePercent)
        )
    }

    private fun parseBackgroundImage(value: String): String? {
        // Only a single URL layer. Quoted URLs may contain whitespace, parentheses and commas.
        val layer = splitCssTopLevel(value, ',').singleOrNull() ?: return null
        val token = splitCssLengthTokens(splitCssTopLevel(layer, '/').first()).firstOrNull {
            it.startsWith("url(", ignoreCase = true) && it.endsWith(')')
        } ?: return null
        val argument = token.substring(4, token.lastIndex).trim()
        val unquoted = when {
            argument.length >= 2 && argument.first() in "\"'" && argument.last() == argument.first() ->
                argument.substring(1, argument.lastIndex)
            argument.none { it.isWhitespace() || it in "()\"'" } -> argument
            else -> return null
        }
        return decodeCssUrlEscapes(unquoted).takeIf { it.isNotBlank() && it.length <= 8192 }
    }

    /** Horizontal writing mode, LTR. Expand before priority resolution so aliases share a cascade. */
    private fun expandLogicalDeclaration(name: String, raw: String): List<Pair<String, String>> {
        val important = Regex("(?i)\\s*!important\\s*$").find(raw)
        val value = if (important == null) raw else raw.substring(0, important.range.first).trim()
        val suffix = if (important == null) "" else " !important"
        fun pairs(names: List<String>, values: List<String>) = names.mapIndexed { index, key -> key to (values[index] + suffix) }
        val mapped = when (name) {
            "inline-size" -> "width"; "block-size" -> "height"
            "min-inline-size" -> "min-width"; "max-inline-size" -> "max-width"
            "min-block-size" -> "min-height"; "max-block-size" -> "max-height"
            else -> name.replace("inline-start", "left").replace("inline-end", "right")
                .replace("block-start", "top").replace("block-end", "bottom")
        }
        val tokens = splitCssLengthTokens(value)
        if (name == "gap" && tokens.size in 1..2) {
            return pairs(listOf("row-gap", "column-gap"), listOf(tokens[0], tokens.getOrElse(1) { tokens[0] }))
        }
        if (name == "place-items" && tokens.size in 1..2) {
            return pairs(listOf("align-items", "justify-items"), listOf(tokens[0], tokens.getOrElse(1) { tokens[0] }))
        }
        for (kind in listOf("margin", "padding")) {
            if (name == kind && tokens.size in 1..4) {
                val sides = when (tokens.size) {
                    1 -> List(4) { tokens[0] }
                    2 -> listOf(tokens[0],tokens[1],tokens[0],tokens[1])
                    3 -> listOf(tokens[0],tokens[1],tokens[2],tokens[1])
                    else -> tokens
                }
                return pairs(listOf("$kind-top","$kind-right","$kind-bottom","$kind-left"),sides)
            }
            if ((name == "$kind-inline" || name == "$kind-block") && tokens.size in 1..2) {
                val ends = if(name.endsWith("inline")) listOf("left","right") else listOf("top","bottom")
                return pairs(ends.map { "$kind-$it" },listOf(tokens[0],tokens.getOrElse(1) { tokens[0] }))
            }
        }
        if (name == "border") return pairs(listOf("border-top","border-right","border-bottom","border-left"),List(4) { value })
        if (name == "border-inline" || name == "border-block") {
            val ends=if(name.endsWith("inline")) listOf("left","right") else listOf("top","bottom")
            return pairs(ends.map { "border-$it" },List(2) { value })
        }
        return listOf(mapped to raw)
    }

    private fun parseBackgroundColor(value: String, darkTheme: Boolean): Color? {
        parseColor(value, darkTheme)?.let { return it }
        val lastLayer = splitCssTopLevel(value, ',').last()
        return splitCssTopLevel(lastLayer, '/').asReversed().firstNotNullOfOrNull { part ->
            splitCssLengthTokens(part).asReversed().firstNotNullOfOrNull { parseColor(it, darkTheme) }
        }
    }

    private fun parseBoxValues(value: String?, lengths: CssLengthContext): BoxValues {
        if (value.isNullOrBlank()) return BoxValues()
        val tokens = splitCssLengthTokens(value)
        if (tokens.size !in 1..4) return BoxValues()
        val parts = tokens.map { parseDimension(it, lengths) ?: return BoxValues() }
        if (parts.isEmpty()) return BoxValues()
        return when (parts.size) {
            1 -> BoxValues(parts[0], parts[0], parts[0], parts[0])
            2 -> BoxValues(parts[0], parts[1], parts[0], parts[1])
            3 -> BoxValues(parts[0], parts[1], parts[2], parts[1])
            else -> BoxValues(parts[0], parts[1], parts[2], parts[3])
        }
    }

    private fun parseLineHeight(value: String, lengths: CssLengthContext): Pair<TextUnit?, Float?> {
        val trimmed = value.trim().lowercase()
        return when {
            trimmed == "normal" -> null to null
            trimmed.endsWith("px") || trimmed.endsWith("sp") || trimmed.endsWith("em") || trimmed.endsWith("pt") ->
                parseFontSize(trimmed, lengths) to null
            trimmed.endsWith("%") -> {
                val percent = trimmed.removeSuffix("%").toFloatOrNull()?.takeIf { it.isFinite() && it >= 0f }
                null to percent?.div(100f)
            }
            else -> {
                val number = trimmed.toFloatOrNull()?.takeIf { it.isFinite() && it >= 0f }
                if (number != null) {
                    null to number
                } else {
                    parseFontSize(trimmed, lengths) to null
                }
            }
        }
    }

    private fun parseFlexShorthand(value: String): Pair<Float, Float>? {
        val normalized = value.trim().lowercase()
        if (normalized.isEmpty()) return null
        return when (normalized) {
            "none" -> 0f to 0f
            "auto" -> 1f to 1f
            "initial" -> 0f to 1f
            else -> {
                val tokens = normalized.split(Regex("\\s+")).filter { it.isNotBlank() }
                val grow = tokens.getOrNull(0)?.toFloatOrNull()
                val shrink = tokens.getOrNull(1)?.toFloatOrNull()
                when {
                    grow != null && shrink != null -> grow to shrink
                    grow != null -> grow to 1f
                    else -> null
                }
            }
        }
    }

    private fun parseListStyleType(value: String): String? {
        val normalized = value.trim().lowercase()
        if (normalized.isEmpty()) return null
        return when {
            normalized.contains("none") -> "none"
            normalized.contains("disc") -> "disc"
            normalized.contains("circle") -> "circle"
            normalized.contains("square") -> "square"
            normalized.contains("decimal") -> "decimal"
            else -> null
        }
    }

    /**
     * 解析渐变背景
     */
    private fun parseGradient(value: String, darkTheme: Boolean): List<Color>? {
        val source = value.trim()
        if (!source.startsWith("linear-gradient(", true) || !source.endsWith(')')) return null
        val stops = splitCssTopLevel(source.substringAfter('(').dropLast(1), ',')
        val colors = stops.mapNotNull { stop ->
            val token = stop.trim()
            parseColor(token, darkTheme) ?: run {
                // Stop positions follow a complete color function, never split its spaces.
                var depth = 0
                var end = token.length
                for (index in token.indices) {
                    when (token[index]) {
                        '(' -> depth++
                        ')' -> depth--
                        ' ', '\t' -> if (depth == 0) { end = index; break }
                    }
                }
                parseColor(token.substring(0, end), darkTheme)
            }
        }
        return colors.takeIf { it.size >= 2 }
    }

    /**
     * 解析颜色值
     */
    fun parseColor(colorString: String, darkTheme: Boolean = false): Color? =
        parseCssColorValue(colorString, darkTheme)

    /**
     * 解析命名颜色
     */
    private fun parseNamedColor(colorName: String): Color? {
        return when (colorName.lowercase()) {
            "red" -> Color.Red
            "green" -> Color.Green
            "blue" -> Color.Blue
            "black" -> Color.Black
            "white" -> Color.White
            "gray", "grey" -> Color.Gray
            "yellow" -> Color.Yellow
            "cyan" -> Color.Cyan
            "magenta" -> Color.Magenta
            "transparent" -> Color.Transparent
            else -> null
        }
    }

    /**
     * 解析字体大小
     */
    private fun parseFontSize(sizeString: String, lengths: CssLengthContext): TextUnit? {
        val size = sizeString.trim().lowercase()
        val value = when (size) {
            "xx-small" -> 9f; "x-small" -> 10f; "small" -> 12f; "medium" -> 16f
            "large" -> 20f; "x-large" -> 24f; "xx-large" -> 32f
            "smaller" -> lengths.fontSizeDp / 1.2f
            "larger" -> lengths.fontSizeDp * 1.2f
            else -> if (size.endsWith('%')) size.dropLast(1).toFloatOrNull()?.times(lengths.fontSizeDp / 100f)
                else parseCssLengthMath(size, lengths)
        }
        return value?.takeIf { it.isFinite() && it >= 0f }?.sp
    }
    /**
     * 解析字体粗细
     */
    private fun parseFontWeight(weightString: String): FontWeight? {
        return when (weightString.trim().lowercase()) {
            "normal" -> FontWeight.Normal
            "bold" -> FontWeight.Bold
            "bolder" -> FontWeight.ExtraBold
            "lighter" -> FontWeight.Light
            "100" -> FontWeight.Thin
            "200" -> FontWeight.ExtraLight
            "300" -> FontWeight.Light
            "400" -> FontWeight.Normal
            "500" -> FontWeight.Medium
            "600" -> FontWeight.SemiBold
            "700" -> FontWeight.Bold
            "800" -> FontWeight.ExtraBold
            "900" -> FontWeight.Black
            else -> null
        }
    }

    /**
     * 解析字体样式
     */
    private fun parseFontStyle(styleString: String): FontStyle? {
        return when (styleString.trim().lowercase()) {
            "normal" -> FontStyle.Normal
            "italic" -> FontStyle.Italic
            "oblique" -> FontStyle.Italic // Compose 不支持 oblique，使用 italic 代替
            else -> null
        }
    }

    /**
     * 解析文本装饰
     */
    private fun parseTextDecoration(decorationString: String): TextDecoration? {
        return when (decorationString.trim().lowercase()) {
            "none" -> TextDecoration.None
            "underline" -> TextDecoration.Underline
            "line-through" -> TextDecoration.LineThrough
            else -> null
        }
    }

    /**
     * 解析文本对齐
     */
    private fun parseTextAlign(alignString: String): TextAlign? {
        return when (alignString.trim().lowercase()) {
            "left" -> TextAlign.Left
            "center" -> TextAlign.Center
            "right" -> TextAlign.Right
            "justify" -> TextAlign.Justify
            else -> null
        }
    }

    /**
     * 解析尺寸值（px、dp、sp、em等）
     */
    private fun parseSingleDimension(dimensionString: String, lengths: CssLengthContext): Dp? {
        val tokens = splitCssLengthTokens(dimensionString)
        return if (tokens.size == 1) parseDimension(tokens[0], lengths) else null
    }
    /**
     * 解析百分比，返回 0..1 的小数。
     *
     * 和 [parseDimension] 分开：百分比在解析期无法换算成 Dp，必须交给渲染层
     * 结合父容器宽度处理。以前这里直接返回 null，导致 `width:100%`、
     * `border-radius:50%` 这些写法全部静默失效。
     */
    private fun parsePercent(dimensionString: String): Float? {
        val trimmed = dimensionString.trim()
        if (!trimmed.endsWith("%")) return null
        return trimmed.removeSuffix("%").toFloatOrNull()?.div(100f)?.coerceIn(0f, 1f)
    }

    /** margin 里出现 auto 就认为是「水平居中」 */
    private fun isAutoHorizontalMargin(value: String): Boolean {
        return value.split(Regex("\\s+")).any { it.equals("auto", ignoreCase = true) }
    }

    private fun parseDimension(dimensionString: String, lengths: CssLengthContext): Dp? =
        parseCssLengthMath(dimensionString, lengths)?.dp
    /**
     * 将 CSS 样式转换为 Compose SpanStyle
     */
    fun cssToSpanStyle(cssStyle: CssStyle): SpanStyle {
        return SpanStyle(
            color = cssStyle.color ?: Color.Unspecified,
            fontSize = cssStyle.fontSize ?: TextUnit.Unspecified,
            fontWeight = cssStyle.fontWeight,
            fontStyle = cssStyle.fontStyle,
            textDecoration = cssStyle.textDecoration
        )
    }
}
