package com.yhchat.canary.ui.components.htmltext

import android.util.LruCache
import com.yhchat.canary.ui.components.LocalRenderedTextSearch
import com.yhchat.canary.ui.components.highlightRenderedText
import com.yhchat.canary.ui.components.rememberRenderedTextSearchBinding

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.repeatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.decode.SvgDecoder

/**
 * HTML 的渲染源：[Tree] 表示可以交给高级渲染器正常渲染，
 * [PlainText] 表示内容过大/过复杂，已降级为纯文本以避免崩溃。
 */
private sealed interface HtmlRenderSource {
    data class Tree(val root: HtmlNode.Element) : HtmlRenderSource
    data class PlainText(val text: String) : HtmlRenderSource
}

/**
 * 准备渲染源。
 *
 * 会拦截下面这些危险输入，否则它们会导致 OOM 或递归栈溢出（表现为打开聊天就闪退）：
 *  - 超长 HTML（粘贴整页网页）；
 *  - 节点数量过多的 HTML；
 *  - 嵌套层数过深的 HTML。
 */
private fun prepareHtmlRenderSource(
    html: String,
    externalStylesheets: Map<String, String>,
    darkTheme: Boolean,
    viewportWidthDp: Float,
    viewportHeightDp: Float,
    parseLimits: HtmlParseLimits,
    baseUrl: String?
): HtmlRenderSource {
    if (parseLimits.maxInputLength != null && html.length > parseLimits.maxInputLength) {
        return HtmlRenderSource.PlainText(buildPlainTextFallback(html, parseLimits))
    }
    val root = runCatching {
        parseHtmlTree(html, externalStylesheets, darkTheme, viewportWidthDp, viewportHeightDp, parseLimits, baseUrl = baseUrl)
    }.getOrNull() ?: return HtmlRenderSource.PlainText(buildPlainTextFallback(html, parseLimits))
    if (isHtmlTreeTooComplex(root, parseLimits)) {
        return HtmlRenderSource.PlainText(buildPlainTextFallback(html, parseLimits))
    }
    return HtmlRenderSource.Tree(root)
}

/**
 * 构造降级用的纯文本，最多处理一段有限的原始内容，避免对大字符串做正则替换。
 */
private fun buildPlainTextFallback(html: String, parseLimits: HtmlParseLimits): String {
    val rawLimit = parseLimits.maxInputLength ?: html.length
    val raw = truncateAtSafeBoundary(html, rawLimit)
    val text = runCatching { htmlToPlainText(raw, rawLimit) }.getOrDefault("")
    val truncated = html.length > rawLimit || text.length > HTML_PLAIN_TEXT_LIMIT
    val shown = truncateAtSafeBoundary(text, HTML_PLAIN_TEXT_LIMIT)
    return if (truncated) "$shown\n\n…（内容过长，仅展示开头部分）" else shown
}

private data class HtmlRenderRequest(
    val html: String,
    val externalStylesheets: Map<String, String>,
    val darkTheme: Boolean,
    val viewportWidthDp: Float,
    val viewportHeightDp: Float,
    val parseLimits: HtmlParseLimits,
    val baseUrl: String?
)

private data class PreparedHtmlRender(
    val request: HtmlRenderRequest,
    val source: HtmlRenderSource,
    val visibleChildCount: Int = Int.MAX_VALUE
)

/** Parsed trees are read-only after construction; retain a bounded set across lazy-row disposal. */
private object HtmlRenderSourceCache {
    private const val MAX_CACHE_WEIGHT = 1_000_000
    private val cache = object : LruCache<HtmlRenderRequest, HtmlRenderSource>(MAX_CACHE_WEIGHT) {
        override fun sizeOf(key: HtmlRenderRequest, value: HtmlRenderSource): Int {
            val characterCount = key.html.length.toLong() + key.externalStylesheets.entries.sumOf {
                it.key.length.toLong() + it.value.length.toLong()
            }
            return (characterCount.coerceAtLeast(1L) * 4L)
                .coerceAtMost(MAX_CACHE_WEIGHT.toLong())
                .toInt()
        }
    }

    fun get(request: HtmlRenderRequest): HtmlRenderSource? = synchronized(cache) { cache.get(request) }

    fun getOrPrepare(request: HtmlRenderRequest, prepare: () -> HtmlRenderSource): HtmlRenderSource {
        get(request)?.let { return it }
        val source = prepare()
        synchronized(cache) { cache.put(request, source) }
        return source
    }
}

private const val HTML_RENDER_BATCH_SIZE = 32

/**
 * Jsoup repairs ordinary documents into #root > html > body. In that shape the
 * root has only one child, so slicing root.children would still compose the
 * entire body in the first frame. Keep the wrapper elements and slice the
 * body's direct children instead.
 */
private fun progressiveHtmlChildCount(root: HtmlNode.Element): Int {
    val html = root.children.singleOrNull() as? HtmlNode.Element
    val body = html?.children?.firstOrNull { it is HtmlNode.Element && it.tag == "body" } as? HtmlNode.Element
    return body?.children?.size ?: root.children.size
}

private fun HtmlNode.Element.withProgressiveChildren(visibleCount: Int): HtmlNode.Element {
    val html = children.singleOrNull() as? HtmlNode.Element
    val body = html?.children?.firstOrNull { it is HtmlNode.Element && it.tag == "body" } as? HtmlNode.Element
    if (html != null && body != null) {
        val clippedBody = body.copy(children = body.children.take(visibleCount).toMutableList())
        return copy(
            children = mutableListOf<HtmlNode>(
                html.copy(
                    children = html.children.map { child -> if (child === body) clippedBody else child }.toMutableList()
                )
            )
        )
    }
    val directBody = children.singleOrNull() as? HtmlNode.Element
    if (directBody?.tag == "body") {
        return copy(children = mutableListOf(directBody.copy(children = directBody.children.take(visibleCount).toMutableList())))
    }
    return copy(children = children.take(visibleCount).toMutableList())
}

@Composable
fun AdvancedHtmlRenderer(
    html: String,
    modifier: Modifier = Modifier,
    onImageClick: ((String) -> Unit)? = null,
    onLinkClick: ((String) -> Unit)? = null,
    color: Color = MaterialTheme.colorScheme.onSurface,
    style: TextStyle = MaterialTheme.typography.bodyMedium,
    baseUrl: String? = null,
    parseLimits: HtmlParseLimits = HtmlParseLimits.Message,
    pageZoom: Float = 1f,
    onStylesheetDiagnostics: ((List<String>) -> Unit)? = null,
    onLayoutBounds: ((Map<String, List<Double>>) -> Unit)? = null
) {
    val nativeLayout = rememberNativeHtmlLayout(onLayoutBounds)
    val reportStylesheets by rememberUpdatedState(onStylesheetDiagnostics)
    val stylesheetLoader = remember(baseUrl, parseLimits) { StylesheetLoader(parseLimits) }
    var stylesheetSources by remember(stylesheetLoader) { mutableStateOf<StylesheetRequest?>(null) }
    var loadedSources by remember(stylesheetLoader) { mutableStateOf<StylesheetRequest?>(null) }
    var stylesheetResult by remember(stylesheetLoader) { mutableStateOf(StylesheetResult()) }
    LaunchedEffect(html, baseUrl, parseLimits) {
        stylesheetSources = withContext(Dispatchers.Default) { stylesheetRequest(html, baseUrl, parseLimits) }
    }
    // DOM text/click snapshots with identical style sources do not cancel downloads.
    LaunchedEffect(stylesheetSources, stylesheetLoader) {
        val sources = stylesheetSources ?: return@LaunchedEffect
        reportStylesheets?.invoke(listOf("CSS：正在加载样式表…"))
        val result = stylesheetLoader.load(sources) { partial ->
            withContext(Dispatchers.Main) {
                loadedSources = sources
                stylesheetResult = partial
                reportStylesheets?.invoke(listOf("CSS：已加载 ${partial.loadedCount} 个外部样式表，继续加载…") + partial.diagnostics)
            }
        }
        loadedSources = sources
        stylesheetResult = result
        reportStylesheets?.invoke(listOf("CSS：加载完成，${result.loadedCount} 个外部样式表") + result.diagnostics)
    }
    val externalStylesheets = if (loadedSources == stylesheetSources) stylesheetResult.sheets else emptyMap()
    val darkTheme = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val zoom = pageZoom.takeIf { it.isFinite() }?.coerceIn(0.5f, 2f) ?: 1f
    val viewportWidthDp = LocalConfiguration.current.screenWidthDp.toFloat() / zoom
    val viewportHeightDp = LocalConfiguration.current.screenHeightDp.toFloat() / zoom
    val request = HtmlRenderRequest(html, externalStylesheets, darkTheme, viewportWidthDp, viewportHeightDp, parseLimits, baseUrl)
    // Keep the previous layout while a DOM snapshot parses; collapsing it resets native scroll.
    var prepared by remember(baseUrl, parseLimits) {
        val cached = HtmlRenderSourceCache.get(request)
        val firstBatch = (cached as? HtmlRenderSource.Tree)?.let {
            minOf(progressiveHtmlChildCount(it.root), HTML_RENDER_BATCH_SIZE)
        } ?: Int.MAX_VALUE
        mutableStateOf(cached?.let { PreparedHtmlRender(request, it, firstBatch) })
    }
    LaunchedEffect(request) {
        val cached = HtmlRenderSourceCache.get(request)
        val replacingLayout = prepared != null
        val source = withContext(Dispatchers.Default) {
            cached ?: HtmlRenderSourceCache.getOrPrepare(request) {
                prepareHtmlRenderSource(
                    request.html,
                    request.externalStylesheets,
                    request.darkTheme,
                    request.viewportWidthDp,
                    request.viewportHeightDp,
                    request.parseLimits,
                    request.baseUrl
                )
            }
        }
        when (source) {
            is HtmlRenderSource.PlainText -> prepared = PreparedHtmlRender(request, source)
            is HtmlRenderSource.Tree -> {
                val childCount = progressiveHtmlChildCount(source.root)
                val firstBatchSize = if (replacingLayout) childCount else minOf(childCount, HTML_RENDER_BATCH_SIZE)
                // Give the scroll frame that triggered parsing a chance to present before rendering the tree.
                if (cached == null) withFrameNanos { }
                prepared = PreparedHtmlRender(request, source, firstBatchSize)
                var visibleCount = firstBatchSize
                while (visibleCount < childCount) {
                    withFrameNanos { }
                    visibleCount = minOf(visibleCount + HTML_RENDER_BATCH_SIZE, childCount)
                    prepared = PreparedHtmlRender(request, source, visibleCount)
                }
            }
        }
    }
    val currentPrepared = prepared
    val source = currentPrepared?.source
    if (source == null) {
        SelectionContainer(modifier) { Text("…", color = color, style = style) }
        return
    }
    when (source) {
        is HtmlRenderSource.PlainText -> {
            SelectionContainer(modifier) { Text(source.text, color = color, style = style) }
        }
        is HtmlRenderSource.Tree -> {
            val defaultText = CssStyle(
                fontSize = style.fontSize.takeIf { it != TextUnit.Unspecified } ?: 14.sp,
                lineHeight = style.lineHeight.takeIf { it != TextUnit.Unspecified },
                fontWeight = style.fontWeight,
                color = color.takeIf { it != Color.Unspecified } ?: MaterialTheme.colorScheme.onSurface
            )
            CompositionLocalProvider(
                LocalHtmlMediaBaseUrl provides (baseUrl ?: LocalHtmlMediaBaseUrl.current),
                LocalNativeHtmlLayout provides nativeLayout
            ) {
                SelectionContainer(modifier) {
                    Column(if (nativeLayout == null) Modifier else Modifier.onGloballyPositioned { nativeLayout.root = it }) {
                        RenderInlineFlow(
                            source.root.withProgressiveChildren(currentPrepared.visibleChildCount).children,
                            defaultText,
                            onImageClick,
                            onLinkClick
                        )
                    }
                }
            }
        }
    }
}

/**
 * CSS 的 shrink-to-fit 上下文：横向 flex 项目、inline-block 的宽度由内容决定。
 * 这里面的块级子元素只能撑满这个收缩后的盒子，不能用 fillMaxWidth 撑到外层最大宽度，
 * 否则 `<li><a style="display:block">` 这类胶囊会被拉成一整行。
 */
private val LocalHtmlShrinkToFit = staticCompositionLocalOf { false }

/** 块级元素默认撑满父级；处于 shrink-to-fit 上下文时按内容宽度。 */
@Composable
private fun htmlFillWidth(): Modifier =
    if (LocalHtmlShrinkToFit.current) Modifier else Modifier.fillMaxWidth()

@Composable
private fun HtmlShrinkToFit(enabled: Boolean, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalHtmlShrinkToFit provides enabled, content = content)
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun HtmlFlexNode(
    node: HtmlNode.Element,
    inheritedText: CssStyle,
    onImageClick: ((String) -> Unit)?,
    onLinkClick: ((String) -> Unit)?
) {
    val direction = node.style.flexDirection?.lowercase().orEmpty()
    val isRow = direction !in setOf("column", "column-reverse")
    val gap = (node.style.gap ?: 0.dp).coerceAtLeast(0.dp)
    val children = remember(node, inheritedText.whiteSpace) {
        htmlFlexItems(node.children, inheritedText.whiteSpace).let {
            if (direction.endsWith("-reverse")) it.reversed() else it
        }
    }
    val horizontalArrangement = when (node.style.justifyContent?.lowercase()) {
        "center" -> Arrangement.spacedBy(gap, Alignment.CenterHorizontally)
        "end", "flex-end", "right" -> Arrangement.spacedBy(gap, Alignment.End)
        "space-between" -> Arrangement.SpaceBetween
        "space-around" -> Arrangement.SpaceAround
        "space-evenly" -> Arrangement.SpaceEvenly
        else -> Arrangement.spacedBy(gap)
    }
    val verticalAlignment = when (node.style.alignItems?.lowercase()) {
        "center" -> Alignment.CenterVertically
        "end", "flex-end" -> Alignment.Bottom
        else -> Alignment.Top
    }
    val fillWidth = htmlFillWidth()
    // 纵向 flex 默认 align-items:stretch，项目撑满；指定 start/center/end 时按内容宽度。
    val columnItemsShrink = node.style.alignItems?.lowercase() in setOf("start", "flex-start", "center", "end", "flex-end")
    @Composable
    fun renderChild(child: HtmlNode, shrink: Boolean = isRow || columnItemsShrink) {
        HtmlShrinkToFit(shrink) {
            RenderHtmlNode(child, inheritedText, onImageClick, onLinkClick, avoidFillMaxWidth = shrink)
        }
    }
    if (isRow && node.style.flexWrap?.equals("wrap", ignoreCase = true) == true) {
        FlowRow(
            modifier = Modifier.htmlBoxModel(node.style, node.cssDeclarations, nativeHtmlNodeModifier(node))
                .then(if (node.style.width == null && node.style.widthPercent == null) fillWidth else Modifier),
            horizontalArrangement = horizontalArrangement,
            verticalArrangement = Arrangement.spacedBy(gap)
        ) {
            children.forEach { child -> Box { renderChild(child) } }
        }
    } else if (isRow) {
        Row(
            modifier = Modifier.htmlBoxModel(node.style, node.cssDeclarations, nativeHtmlNodeModifier(node))
                .then(if (node.style.width == null && node.style.widthPercent == null) fillWidth else Modifier),
            horizontalArrangement = horizontalArrangement,
            verticalAlignment = verticalAlignment
        ) {
            children.forEach { child ->
                val childStyle = (child as? HtmlNode.Element)?.style
                val grow = childStyle?.flexGrow ?: childStyle?.flex ?: 0f
                val grows = grow.isFinite() && grow > 0f
                Box(Modifier.then(if (grows) Modifier.weight(grow) else Modifier)) {
                    // flex-grow 项目宽度由 weight 决定，里面的块级元素应撑满它。
                    renderChild(child, shrink = !grows)
                }
            }
        }
    } else {
        Column(
            modifier = Modifier.htmlBoxModel(node.style, node.cssDeclarations, nativeHtmlNodeModifier(node))
                .then(if (node.style.width == null && node.style.widthPercent == null) fillWidth else Modifier),
            verticalArrangement = when (node.style.justifyContent?.lowercase()) {
                "center" -> Arrangement.spacedBy(gap, Alignment.CenterVertically)
                "end", "flex-end" -> Arrangement.spacedBy(gap, Alignment.Bottom)
                "space-between" -> Arrangement.SpaceBetween
                "space-around" -> Arrangement.SpaceAround
                "space-evenly" -> Arrangement.SpaceEvenly
                else -> Arrangement.spacedBy(gap)
            },
            horizontalAlignment = when (node.style.alignItems?.lowercase()) {
                "center" -> Alignment.CenterHorizontally
                "end", "flex-end" -> Alignment.End
                else -> Alignment.Start
            }
        ) {
            children.forEach { child -> renderChild(child) }
        }
    }
}

/** CSS flex anonymous items: adjacent text is one item; formatting-only whitespace is not an item. */
internal fun htmlFlexItems(children: List<HtmlNode>, whiteSpace: String?): List<HtmlNode> {
    val items = mutableListOf<HtmlNode>()
    val text = StringBuilder()
    fun flushText() {
        val normalized = normalizeHtmlText(text.toString(), whiteSpace)
        if (normalized.any { !it.isWhitespace() || it == '\u00a0' }) items += HtmlNode.Text(normalized)
        text.setLength(0)
    }
    children.forEach { child ->
        when (child) {
            is HtmlNode.Text -> text.append(child.text)
            is HtmlNode.Element -> {
                if (!child.isHiddenHtmlNode()) {
                    flushText()
                    items += child
                }
            }
        }
    }
    flushText()
    return items
}
private val NON_CONTENT_TAGS = setOf("head", "meta", "title", "script", "style", "link", "template", "base")

internal fun HtmlNode.Element.isHiddenHtmlNode(): Boolean = tag in NON_CONTENT_TAGS ||
    tag in setOf("source", "track", "map", "area", "datalist", "param") ||
    (tag == "input" && attrs["type"].equals("hidden", true)) ||
    (tag == "dialog" && "open" !in attrs) || attrs.containsKey("hidden") || style.display?.trim()?.equals("none", ignoreCase = true) == true

private fun HtmlNode.Element.isCheckbox(): Boolean = tag == "input" && attrs["type"].equals("checkbox", true)

@Composable
private fun HtmlMarqueeNode(node: HtmlNode.Element, inheritedText: CssStyle) {
    val merged = htmlPresentationStyle(node).mergeText(inheritedText)
    val content = buildInlineAnnotated(node.children, merged, null, null)
    val searchBinding = rememberRenderedTextSearchBinding()
    val searchText = highlightRenderedText(content.annotated, LocalRenderedTextSearch.current?.query.orEmpty(), MaterialTheme.colorScheme.tertiaryContainer)
    val width = node.style.width ?: node.attrs["width"]?.let(::parseHtmlSizeAttr)
    val amount = node.attrs["scrollamount"]?.toIntOrNull()?.coerceIn(0, 50) ?: 6
    val delay = node.attrs["scrolldelay"]?.toIntOrNull()?.coerceIn(60, 60_000) ?: 85
    val iterations = node.attrs["loop"]?.toIntOrNull()?.takeIf { it > 0 }?.coerceAtMost(1_000)
        ?: if (node.attrs["behavior"].equals("slide", true)) 1 else Int.MAX_VALUE
    val horizontal = node.attrs["direction"]?.lowercase() !in setOf("up", "down")
    val velocity = (amount * 1_000f / delay).dp
    val marquee = if (amount > 0 && horizontal) {
        Modifier.basicMarquee(iterations = iterations, velocity = if (node.attrs["direction"].equals("right", true)) -velocity else velocity)
    } else Modifier
    if (amount > 0 && horizontal && node.attrs["behavior"].equals("alternate", true)) {
        BoxWithConstraints(Modifier.htmlBoxModel(node.style.copy(width = width), node.cssDeclarations).fillMaxWidth().clipToBounds()) {
            val measurer = rememberTextMeasurer()
            val measured = remember(content.annotated, content.style, measurer) {
                measurer.measure(content.annotated, style = content.style, softWrap = false, maxLines = 1).size.width
            }
            val density = LocalDensity.current
            val space = if (maxWidth < Dp.Infinity) with(density) { maxWidth.roundToPx() } - measured else 0
            if (space > 0) {
                val progress = remember { Animatable(0f) }
                val duration = with(density) { (space / velocity.toPx() * 1000f).toInt().coerceIn(32, 60_000) }
                LaunchedEffect(duration, iterations) {
                    progress.snapTo(0f)
                    progress.animateTo(1f, repeatable(iterations, tween(duration, easing = LinearEasing), RepeatMode.Reverse))
                }
                val fromRight = !node.attrs["direction"].equals("right", true)
                BasicText(searchText, modifier = Modifier.offset {
                    val fraction = if (fromRight) 1f - progress.value else progress.value
                    IntOffset((space * fraction).toInt(), 0)
                }.then(searchBinding.modifier), style = content.style, maxLines = 1, onTextLayout = searchBinding.onTextLayout)
            } else BasicText(searchText, marquee.then(searchBinding.modifier), style = content.style, onTextLayout = searchBinding.onTextLayout)
        }
        return
    }
    BasicText(
        text = searchText,
        modifier = Modifier.htmlBoxModel(node.style.copy(width = width)).then(marquee).then(searchBinding.modifier),
        style = content.style,
        onTextLayout = searchBinding.onTextLayout
    )
}

@Composable
private fun HtmlCheckbox(node: HtmlNode.Element) {
    var checked by remember(node) { mutableStateOf("checked" in node.attrs) }
    Checkbox(checked = checked, onCheckedChange = { checked = it }, enabled = "disabled" !in node.attrs)
}

@Composable
private fun RenderHtmlNode(
    node: HtmlNode,
    inheritedText: CssStyle,
    onImageClick: ((String) -> Unit)?,
    onLinkClick: ((String) -> Unit)?,
    avoidFillMaxWidth: Boolean = false
) {
    if (node is HtmlNode.Element && node.isHiddenHtmlNode()) return
    if (node is HtmlNode.Element) {
        val eventHref = node.attrs["data-native-event-href"]?.takeIf { it.startsWith("native-html-js:") }
        if (eventHref != null) {
            Box(Modifier.clickable(enabled = "disabled" !in node.attrs) { onLinkClick?.invoke(eventHref) }) {
                RenderHtmlNode(
                    node.copy(attrs = node.attrs - "data-native-event-href" - "href"),
                    inheritedText, onImageClick = { onLinkClick?.invoke(eventHref) },
                    onLinkClick = onLinkClick, avoidFillMaxWidth = avoidFillMaxWidth
                )
            }
            return
        }
    }
    when (node) {
        is HtmlNode.Text -> {
            val renderedText = normalizeHtmlText(node.text, inheritedText.whiteSpace)
            val searchBinding = rememberRenderedTextSearchBinding()
            val searchableText = highlightRenderedText(
                androidx.compose.ui.text.AnnotatedString(renderedText),
                LocalRenderedTextSearch.current?.query.orEmpty(),
                MaterialTheme.colorScheme.tertiaryContainer
            )
            Text(
                text = searchableText,
                style = inheritedText.toComposeTextStyle(),
                modifier = searchBinding.modifier,
                onTextLayout = searchBinding.onTextLayout
            )
        }
        is HtmlNode.Element -> {
            // 主题色只提供根节点的默认值，不能分别改写 CSS 指定的前景和背景。
            when (node.tag) {
                "marquee" -> HtmlMarqueeNode(node, inheritedText)
                "math" -> HtmlMathNode(node, inheritedText)
                "input" -> if (node.isCheckbox()) HtmlCheckbox(node) else Unit
                "hr" -> {
                    val rule = CssStyle(marginTop = 8.dp, marginBottom = 8.dp).mergeWith(node.style)
                    val modifier = Modifier.htmlBoxModel(rule, node.cssDeclarations, nativeHtmlNodeModifier(node)).fillMaxWidth()
                    if (rule.border != null || rule.borderTop != null || rule.borderBottom != null || rule.height != null) {
                        Box(modifier)
                    } else androidx.compose.material3.HorizontalDivider(modifier)
                }
                "picture", "object", "embed", "canvas", "video", "audio", "iframe" -> HtmlMediaCompatNode(node, inheritedText, onImageClick, onLinkClick)
                "img" -> HtmlImageNode(node, onImageClick)
                "svg" -> HtmlSvgNode(node, inheritedText)
                "details" -> HtmlDetailsNode(node, inheritedText, onImageClick, onLinkClick)
                "blockquote" -> HtmlBlockquoteNode(node, inheritedText, onImageClick, onLinkClick)
                // `ul { display:flex }` 这类导航胶囊要按 flex/grid 排版，不能当普通竖排列表。
                "ul", "ol" -> if (node.style.display?.trim()?.lowercase() in setOf("flex", "grid", "inline-grid")) {
                    HtmlGenericNode(node, inheritedText, onImageClick, onLinkClick, avoidFillMaxWidth)
                } else {
                    HtmlListNode(node, inheritedText, onImageClick, onLinkClick)
                }
                "table" -> HtmlTableNode(node, inheritedText, onImageClick, onLinkClick)
                else -> HtmlGenericNode(node, inheritedText, onImageClick, onLinkClick, avoidFillMaxWidth)
            }
        }
    }
}

@Composable
private fun HtmlGenericNode(
    node: HtmlNode.Element,
    inheritedText: CssStyle,
    onImageClick: ((String) -> Unit)?,
    onLinkClick: ((String) -> Unit)?,
    avoidFillMaxWidth: Boolean = false
) {
    val headingStyle = when (node.tag) {
        "h1" -> CssStyle(fontSize = 28.sp, fontWeight = FontWeight.Bold, lineHeightMultiplier = 1.35f, marginTop = 8.dp, marginBottom = 12.dp)
        "h2" -> CssStyle(fontSize = 22.sp, fontWeight = FontWeight.Bold, lineHeightMultiplier = 1.3f, marginTop = 6.dp, marginBottom = 10.dp)
        "h3" -> CssStyle(fontSize = 19.sp, fontWeight = FontWeight.Bold, lineHeightMultiplier = 1.25f, marginTop = 4.dp, marginBottom = 8.dp)
        "h4" -> CssStyle(fontSize = 16.sp, fontWeight = FontWeight.Bold, lineHeightMultiplier = 1.2f, marginBottom = 6.dp)
        "h5" -> CssStyle(fontSize = 14.sp, fontWeight = FontWeight.Bold, marginBottom = 2.dp)
        "h6" -> CssStyle(fontSize = 12.sp, fontWeight = FontWeight.Bold, marginBottom = 2.dp)
        "p" -> CssStyle(marginBottom = 8.dp)
        "pre" -> CssStyle(fontFamily = "monospace", whiteSpace = "pre", padding = 12.dp, marginBottom = 8.dp)
        else -> CssStyle()
    }
    val effectiveStyle = headingStyle.mergeWith(htmlPresentationStyle(node))
    val merged = effectiveStyle.mergeText(inheritedText)
    val css = node.cssDeclarations
    if (hasHtmlTypographyVertical(css) && !shouldRenderAsBlockNode(node)) {
        val content = buildInlineAnnotated(node.children, merged, null, null)
        val text = content.annotated
        if (text.length in 1..768 && content.svgAssets.isEmpty() &&
            text.getStringAnnotations("URL", 0, text.length).isEmpty()) {
            val verticalStyle = effectiveStyle.copy(
                width = effectiveStyle.width.takeUnless { "inline-size" in css },
                height = effectiveStyle.height.takeUnless { "block-size" in css }
                    ?: css["inline-size"]?.let { parseCssLengthMath(it, CssLengthContext())?.takeIf { size -> size in 1f..4096f }?.dp }
            )
            HtmlTypographyVertical(css, Modifier.htmlBoxModel(verticalStyle, css), text, content.style)
            return
        }
    }
    val fillWidth = htmlFillWidth()
    if (hasHtmlTypographyColumns(css)) {
        HtmlTypographyColumns(css, fillWidth.htmlBoxModel(effectiveStyle, css, nativeHtmlNodeModifier(node)),
            merged.color ?: MaterialTheme.colorScheme.onSurface, htmlFlexItems(node.children, merged.whiteSpace)) { child ->
            RenderHtmlNode(child, merged, onImageClick, onLinkClick)
        }
        return
    }
    if (node.tag == "label" && node.children.any { it is HtmlNode.Element && it.isCheckbox() && !it.isHiddenHtmlNode() }) {
        Row(Modifier.htmlBoxModel(effectiveStyle, node.cssDeclarations, nativeHtmlNodeModifier(node)), verticalAlignment = Alignment.CenterVertically) {
            RenderInlineFlow(node.children, merged, onImageClick, onLinkClick)
        }
        return
    }
    if (node.tag == "pre") {
        val preserveLineWidth = merged.whiteSpace?.lowercase() in setOf("pre", "nowrap")
        Column(fillWidth
            .then(if (preserveLineWidth) Modifier.horizontalScroll(rememberScrollState()) else Modifier)
            .htmlBoxModel(effectiveStyle, node.cssDeclarations, nativeHtmlNodeModifier(node))) {
            RenderInlineFlow(node.children, merged, onImageClick, onLinkClick)
        }
        return
    }
    val forceBlockLayout = shouldRenderAsBlockNode(node)
    
    // 妫€鏌ユ槸鍚︽槸閾炬帴鏍囩锛堢敤浜庡鐞嗗潡绾ч摼鎺ョ殑鍙偣鍑绘€э級
    val isLink = node.tag == "a"
    val href = node.attrs["href"]

    val displayMode = node.style.display?.trim()?.lowercase()

    if (displayMode == "grid" || displayMode == "inline-grid") {
        HtmlGridNode(node.copy(style = effectiveStyle)) { child ->
            // 网格单元格宽度由轨道决定，里面重新按块级规则撑满单元格。
            HtmlShrinkToFit(false) {
                RenderHtmlNode(child, merged, onImageClick, onLinkClick, avoidFillMaxWidth = node.style.justifyItems in setOf("center", "end", "right"))
            }
        }
        return
    }
    if (displayMode == "flex") {
        HtmlFlexNode(node, merged, onImageClick, onLinkClick)
        return
    }

    if (displayMode == "inline-block" || (isInlineTag(node.tag) && hasBoxStyle(effectiveStyle) && !forceBlockLayout)) {
        Box(
            modifier = Modifier.htmlBoxModel(effectiveStyle, node.cssDeclarations, nativeHtmlNodeModifier(node))
                .then(if (isLink && !href.isNullOrBlank()) Modifier.clickable { onLinkClick?.invoke(href) } else Modifier)
        ) {
            HtmlShrinkToFit(true) {
                RenderInlineFlow(node.children, merged, onImageClick, onLinkClick)
            }
        }
        return
    }

    if (forceBlockLayout || (isBlockTag(node.tag) && !isInlineTag(node.tag)) || isLink) {
        // 链接只要带 href 就整块可点。
        //
        // 之前这里多加了 `&& hasBoxStyle(node.style)` 的限制，导致
        // `<a style="display:block;text-decoration:none">` 这类**没有 padding/背景/border**
        // 的块级链接完全没有点击区域 —— 里面写了 cursor:pointer 也没用，
        // 因为 cursor 对 Compose 没有意义。块级链接在聊天卡片里非常常见
        // （整张卡片就是链接），必须默认可点。
        val clickableModifier = if (isLink && !href.isNullOrBlank()) {
            Modifier.clickable { onLinkClick?.invoke(href) }
        } else {
            Modifier
        }

        Column(
            modifier = Modifier
                .then(clickableModifier)
                .htmlBoxModel(effectiveStyle, node.cssDeclarations, nativeHtmlNodeModifier(node))
                .then(if (avoidFillMaxWidth || effectiveStyle.width != null || effectiveStyle.widthPercent != null) Modifier else fillWidth)
        ) {
            RenderInlineFlow(node.children, merged, onImageClick, onLinkClick, node.firstLetterDeclarations)
        }
    } else {
        if (hasHtmlVisualEffects(node)) {
            Box(Modifier.htmlBoxModel(effectiveStyle, css, nativeHtmlNodeModifier(node))) {
                RenderInlineFlow(node.children, merged, onImageClick, onLinkClick, node.firstLetterDeclarations)
            }
            return
        }
        // 瀵逛簬琛屽唴閾炬帴锛岄渶瑕佹纭鐞?<a> 鏍囩鐨?href
        HtmlInlineText(
            nodes = node.children.ifEmpty { mutableListOf(HtmlNode.Text("")) },
            inheritedText = merged,
            onLinkClick = onLinkClick,
            href = href?.takeIf { isLink && it.isNotBlank() }
        )
    }
}

private fun hasBoxStyle(style: CssStyle): Boolean {
    return style.backgroundImage != null || style.backgroundGradient != null || style.borderRadiusIsCircle ||
        style.padding != null || style.paddingTop != null || style.paddingRight != null || style.paddingBottom != null || style.paddingLeft != null ||
        style.margin != null || style.marginTop != null || style.marginRight != null || style.marginBottom != null || style.marginLeft != null ||
        style.borderRadius != null || style.border != null || style.borderTop != null || style.borderRight != null || style.borderBottom != null || style.borderLeft != null
}

@Composable
private fun RenderInlineFlow(
    children: List<HtmlNode>,
    inheritedText: CssStyle,
    onImageClick: ((String) -> Unit)?,
    onLinkClick: ((String) -> Unit)?,
    firstLetter: Map<String, String> = emptyMap()
) {
    val inlineBuffer = mutableListOf<HtmlNode>()
    var pendingFirstLetter = firstLetter

    @Composable
    fun flushInline() {
        if (inlineBuffer.isEmpty()) return
        val nodes = inlineBuffer.toList()
        inlineBuffer.clear()
        HtmlInlineText(nodes, inheritedText, onLinkClick, firstLetter = pendingFirstLetter)
        pendingFirstLetter = emptyMap()
    }

    children.forEach { child ->
        when (child) {
            is HtmlNode.Text -> inlineBuffer += child
            is HtmlNode.Element -> {
                if (child.isHiddenHtmlNode()) return@forEach
                if (shouldRenderInline(child)) {
                    inlineBuffer += child
                } else {
                    flushInline()
                    RenderHtmlNode(child, inheritedText, onImageClick, onLinkClick)
                }
            }
        }
    }
    flushInline()
}

private fun hasHtmlVisualEffects(node: HtmlNode.Element): Boolean =
    listOf("transform", "filter", "clip-path").any { node.cssDeclarations[it]?.let { value -> value != "none" } == true }

private fun shouldRenderInline(node: HtmlNode.Element): Boolean {
    if (hasHtmlVisualEffects(node) || hasHtmlTypographyVertical(node.cssDeclarations) ||
        hasHtmlTypographyColumns(node.cssDeclarations) || node.firstLetterDeclarations.isNotEmpty()) return false
    if (node.isCheckbox() || node.tag in setOf("details", "math", "marquee", "img", "picture", "object", "embed", "canvas", "video", "audio", "iframe")) return false
    if (node.style.display != null) {
        when (node.style.display.lowercase()) {
            "block", "flex", "grid", "inline-grid", "table", "table-row", "table-cell", "list-item" -> return false
        }
    }
    if (node.tag == "svg") return true
    if (isBlockTag(node.tag) && !isInlineTag(node.tag) && node.style.display != "inline-block") return false
    if (node.children.any { child ->
            when (child) {
                is HtmlNode.Text -> false
                is HtmlNode.Element -> !shouldRenderInline(child)
            }
        }
    ) return false
    return true
}

private fun shouldRenderAsBlockNode(node: HtmlNode.Element): Boolean {
    if (node.style.display != null) {
        when (node.style.display.lowercase()) {
            "block", "flex", "grid", "inline-grid", "table", "table-row", "table-cell", "list-item" -> return true
            "inline-block" -> return false
        }
    }
    return node.children.any { child ->
        child is HtmlNode.Element && !shouldRenderInline(child)
    }
}

private data class InlineHtmlContent(
    val annotated: AnnotatedString,
    val style: TextStyle,
    val svgAssets: Map<String, HtmlSvgAsset>,
    val boxes: Map<String, InlineTextContent>
)

// SpanStyle 只能给字形铺底色。带圆角、边框和内边距的短标签需要在原行内预留完整盒子。
private fun measureInlineBox(
    node: HtmlNode.Element, text: String, textStyle: TextStyle, measurer: TextMeasurer,
    density: Density, available: Dp
): InlineTextContent? = with(density) {
    val css = node.style
    val border = css.border
    fun edge(margin: Dp?, padding: Dp?, side: String?): Int =
        (margin ?: css.margin ?: 0.dp).coerceAtLeast(0.dp).roundToPx() +
            ((padding ?: css.padding ?: 0.dp).coerceAtLeast(0.dp) +
                parseHtmlBorder(side ?: border, Color.Black).width).roundToPx()
    val horizontal = edge(css.marginLeft, css.paddingLeft, css.borderLeft) +
        edge(css.marginRight, css.paddingRight, css.borderRight)
    val vertical = edge(css.marginTop, css.paddingTop, css.borderTop) +
        edge(css.marginBottom, css.paddingBottom, css.borderBottom)
    val max = available.roundToPx() - horizontal
    if (max <= 0 || vertical !in 0..8192 || horizontal !in 0..8192) return null
    val measured = measurer.measure(text, style = textStyle, constraints = Constraints(maxWidth = max))
    val width = measured.size.width + horizontal
    val height = measured.size.height + vertical
    if (width <= 0 || height !in 1..16384) return null
    InlineTextContent(Placeholder(width.toSp(), height.toSp(), PlaceholderVerticalAlign.Center)) { label ->
        BasicText(label, style = textStyle, modifier = Modifier.fillMaxSize()
            .htmlBoxModel(css, node.cssDeclarations, nativeHtmlNodeModifier(node)))
    }
}

@Composable
private fun HtmlInlineText(
    nodes: List<HtmlNode>,
    inheritedText: CssStyle,
    onLinkClick: ((String) -> Unit)?,
    href: String? = null,
    firstLetter: Map<String, String> = emptyMap()
) {
    BoxWithConstraints {
        val inlineNodes = if (href == null) nodes else listOf(
            HtmlNode.Element("a", attrs = mapOf("href" to href), children = nodes.toMutableList())
        )
        val content = buildInlineAnnotated(
            inlineNodes, inheritedText,
            maxWidth.takeIf { it > 0.dp && it < Dp.Infinity },
            maxHeight.takeIf { it > 0.dp && it < Dp.Infinity }
        )
        if (content.annotated.text.hasRenderableHtmlText()) {
            HtmlTypographyFirstLetter(content.annotated, firstLetter, content.style) {
                HtmlClickableText(content.copy(annotated = it), onLinkClick)
            }
        }
    }
}

@Composable
private fun buildInlineAnnotated(
    nodes: List<HtmlNode>,
    inheritedText: CssStyle,
    containerWidth: Dp?,
    containerHeight: Dp?
): InlineHtmlContent {
    val svgAssets = linkedMapOf<String, HtmlSvgAsset>()
    val boxes = linkedMapOf<String, InlineTextContent>()
    val density = LocalDensity.current
    val measurer = if (containerWidth != null) rememberTextMeasurer() else null
    val annotated = buildHtmlInlineText(
        nodes, inheritedText, MaterialTheme.colorScheme.primary,
        svgAssets, { with(density) { it.toDp() } }, containerWidth, containerHeight
    ) { node, text, textStyle ->
        if (measurer == null || containerWidth == null || boxes.size >= 128) return@buildHtmlInlineText null
        val box = measureInlineBox(node, text, textStyle, measurer, density, containerWidth)
            ?: return@buildHtmlInlineText null
        "html-box-${boxes.size}".also { boxes[it] = box }
    }
    return InlineHtmlContent(annotated, inheritedText.toComposeTextStyle(), svgAssets, boxes)
}

@Composable
private fun HtmlClickableText(content: InlineHtmlContent, onLinkClick: ((String) -> Unit)?) {
    val density = LocalDensity.current
    val inlineContent = remember(content.svgAssets, density) {
        content.svgAssets.mapValues { (_, asset) ->
            InlineTextContent(
                Placeholder(
                    width = with(density) { asset.width.toSp() },
                    height = with(density) { asset.height.toSp() },
                    placeholderVerticalAlign = PlaceholderVerticalAlign.Center
                )
            ) {
                HtmlSvgImage(asset, Modifier.fillMaxSize())
            }
        }
    }
    val annotated = remember(content.annotated, onLinkClick) {
        if (onLinkClick == null) content.annotated else AnnotatedString.Builder(content.annotated).apply {
            content.annotated.getStringAnnotations("URL", 0, content.annotated.length).forEach { link ->
                if (link.start < link.end) {
                    addLink(LinkAnnotation.Clickable(link.item, linkInteractionListener = { onLinkClick(link.item) }), link.start, link.end)
                }
            }
        }.toAnnotatedString()
    }
    val searchBinding = rememberRenderedTextSearchBinding()
    val nativeLayout = LocalNativeHtmlLayout.current
    val layoutOwner = remember { Any() }
    val layoutModifier = if (nativeLayout == null) Modifier else nativeHtmlLayoutModifier(nativeLayout, layoutOwner)
    BasicText(
        text = highlightRenderedText(annotated, LocalRenderedTextSearch.current?.query.orEmpty(), MaterialTheme.colorScheme.tertiaryContainer),
        style = content.style,
        inlineContent = if (content.boxes.isEmpty()) inlineContent else inlineContent + content.boxes,
        modifier = searchBinding.modifier.then(layoutModifier),
        onTextLayout = {
            searchBinding.onTextLayout(it)
            nativeLayout?.text(layoutOwner, it)
        }
    )
}

internal fun buildHtmlInlineText(
    nodes: List<HtmlNode>, inheritedText: CssStyle, linkColor: Color,
    inlineSvgAssets: MutableMap<String, HtmlSvgAsset> = linkedMapOf(),
    fontSizeToDp: (TextUnit) -> Dp = { it.value.dp },
    containerWidth: Dp? = null,
    containerHeight: Dp? = null,
    inlineBox: ((HtmlNode.Element, String, TextStyle) -> String?)? = null
): AnnotatedString = buildAnnotatedString {
    fun appendNode(node: HtmlNode, parent: CssStyle) {
        when (node) {
            is HtmlNode.Text -> append(normalizeHtmlText(node.text, parent.whiteSpace))
            is HtmlNode.Element -> {
                if (node.isHiddenHtmlNode()) return
                if (node.tag == "br") { append("\n"); return }
                if (node.tag == "wbr") { append('\u200b'); return }
                val defaults = when (node.tag) {
                    "strong", "b" -> CssStyle(fontWeight = FontWeight.Bold)
                    "em", "i" -> CssStyle(fontStyle = FontStyle.Italic)
                    "s", "del", "strike" -> CssStyle(textDecoration = TextDecoration.LineThrough)
                    "u", "ins" -> CssStyle(textDecoration = TextDecoration.Underline)
                    "code", "kbd", "samp" -> CssStyle(fontFamily = "monospace")
                    "small" -> CssStyle(fontSize = (parent.fontSize ?: 14.sp) * 0.8f)
                    "big" -> CssStyle(fontSize = (parent.fontSize ?: 14.sp) * 1.2f)
                    "sub", "sup", "rt" -> CssStyle(fontSize = (parent.fontSize ?: 14.sp) * 0.75f)
                    else -> CssStyle()
                }
                var resolved = defaults.mergeWith(htmlPresentationStyle(node)).mergeText(parent)
                val eventHref = node.attrs["data-native-event-href"]?.takeIf { it.startsWith("native-html-js:") }
                val href = eventHref ?: node.attrs["href"]?.takeIf { it.isNotBlank() && node.tag == "a" }
                if (href != null && node.tag == "a") {
                    // Check authored values before inheritance; otherwise every link appears to
                    // have an explicit color and loses the default link color.
                    val link = buildLinkSpanStyle(node.style, parent, linkColor)
                    resolved = resolved.copy(color = link.color, textDecoration = link.textDecoration)
                }
                if (node.tag == "svg") {
                    val asset = buildHtmlSvgAsset(
                        node, resolved.color, fontSizeToDp(resolved.fontSize ?: 14.sp),
                        containerWidth, containerHeight
                    ) ?: return
                    val id = "html-svg-${inlineSvgAssets.size}"
                    inlineSvgAssets[id] = asset
                    val token = node.attrs[NATIVE_LAYOUT_ATTRIBUTE]
                    if (token != null) pushStringAnnotation(NATIVE_LAYOUT_ANNOTATION, token)
                    appendInlineContent(id)
                    if (token != null) pop()
                    return
                }
                val span = resolved.toComposeTextStyle().toSpanStyle().copy(
                    background = htmlPresentationStyle(node).backgroundColor ?: Color.Unspecified,
                    baselineShift = when (node.tag) {
                        "sup" -> androidx.compose.ui.text.style.BaselineShift.Superscript
                        "sub" -> androidx.compose.ui.text.style.BaselineShift.Subscript
                        else -> null
                    }
                )
                if (href != null) pushStringAnnotation("URL", href)
                val token = node.attrs[NATIVE_LAYOUT_ATTRIBUTE]
                if (token != null) pushStringAnnotation(NATIVE_LAYOUT_ANNOTATION, token)
                val label = (node.children.singleOrNull() as? HtmlNode.Text)?.text
                    ?.takeIf { it.length in 1..512 && hasBoxStyle(node.style) && node.tag in setOf("span", "a", "strong", "b", "mark", "code") }
                    ?.let { normalizeHtmlText(it, resolved.whiteSpace) }
                    ?.takeIf { it.isNotBlank() && '\n' !in it }
                val box = label?.let { inlineBox?.invoke(node, it, resolved.toComposeTextStyle()) }
                if (box != null && label != null) {
                    appendInlineContent(box, label)
                } else withStyle(span) {
                    if (node.tag == "q") append('「')
                    if (node.tag == "bdi") append('\u2068')
                    if (node.tag == "bdo") append(if (node.attrs["dir"].equals("rtl", true)) '\u202e' else '\u202d')
                    node.children.forEach { appendNode(it, resolved) }
                    if (node.tag == "bdi") append('\u2069')
                    if (node.tag == "bdo") append('\u202c')
                    if (node.tag == "q") append('」')
                }
                if (token != null) pop()
                if (href != null) pop()
            }
        }
    }
    nodes.forEach { appendNode(it, inheritedText) }
}
/**
 * 构造链接的 SpanStyle，尊重作者的显式样式意图。
 *
 * 默认行为是"染成主题色 + 加下划线"，但真实 HTML 里经常写：
 * ```html
 * <a href="..." style="display:block;text-decoration:none;color:inherit">
 * ```
 * 这种写法是在说「这是一个整块的点击区域，但**看起来要像普通文字**」——
 * 常见于把整张卡片做成链接的机器人消息。如果我们仍然强行染色加下划线，
 * 卡片标题就会变成蓝色的带下划线文本，跟设计稿完全对不上。
 *
 * 判定规则：
 *   - `color:inherit` → 用父级颜色，不染链接色
 *   - `text-decoration:none` → 不加下划线
 *   - 显式给了 color → 用作者给的颜色
 */
private fun buildLinkSpanStyle(
    merged: CssStyle,
    inheritedText: CssStyle,
    linkColor: Color
): SpanStyle {
    val resolvedColor = when {
        // 作者明确写了 color:inherit → 跟随父级
        merged.colorInherit -> inheritedText.color ?: Color.Unspecified
        // 作者给了具体颜色
        merged.color != null -> merged.color
        // 都没写 → 才用链接色
        else -> linkColor
    }
    // textDecoration 为 null 表示没写；写了 none 时 parseTextDecoration 会返回 TextDecoration.None，
    // 这里据此判断是否要补默认下划线
    val resolvedDecoration = merged.textDecoration ?: TextDecoration.Underline

    return SpanStyle(
        color = resolvedColor,
        textDecoration = resolvedDecoration
    )
}

@Composable
internal fun HtmlImageNode(
    node: HtmlNode.Element,
    onImageClick: ((String) -> Unit)?
) {
    val rawSrc = node.attrs["src"].orEmpty()
    val src = resolveHtmlMediaUrl(rawSrc, LocalHtmlMediaBaseUrl.current) ?: return
    val context = LocalContext.current
    val data = remember(src) { htmlImageData(src) }
    if (data == null) {
        Text(node.attrs["alt"].orEmpty().ifBlank { "图片格式无效或过大" })
        return
    }
    val factory = context.applicationContext as? HtmlImageRequestFactory
    val baseRequest = factory?.createHtmlImageRequest(context, src)
        ?: coil.request.ImageRequest.Builder(context).data(src).build()
    val model = baseRequest.newBuilder(context)
        .apply {
            // ImageUtils replaces data when data saver is active. Only decode a
            // data URI when the original request still allows this source.
            if (src.startsWith("data:", ignoreCase = true) && baseRequest.data == src) data(data)
        }
        .decoderFactory(SvgDecoder.Factory())
        .build()

    val imageScale = when (node.style.objectFit?.lowercase()) {
        "cover" -> ContentScale.Crop
        "contain" -> ContentScale.Fit
        "fill" -> ContentScale.FillBounds
        "none" -> ContentScale.None
        "scale-down" -> ContentScale.Inside
        else -> ContentScale.Fit
    }

    // 老式 HTML 里图片尺寸常写成属性（width="36" height="36"）而不是 style，
    // 只读 style 会让这类图片丢掉尺寸、被拉伸成整行宽 —— 这是最常见的头像变形原因。
    // 优先级：style > 属性（和浏览器一致，style 覆盖 attributes）。
    val attrWidth = node.attrs["width"]?.let { parseHtmlSizeAttr(it) }
    val attrHeight = node.attrs["height"]?.let { parseHtmlSizeAttr(it) }

    val attrWidthPercent = node.attrs["width"]?.trim()?.takeIf { it.endsWith('%') }
        ?.dropLast(1)?.toFloatOrNull()?.takeIf { it.isFinite() && it >= 0f }?.div(100f)
    val attrHeightPercent = node.attrs["height"]?.trim()?.takeIf { it.endsWith('%') }
        ?.dropLast(1)?.toFloatOrNull()?.takeIf { it.isFinite() && it >= 0f }?.div(100f)
    val effectiveStyle = node.style.copy(
        width = node.style.width ?: attrWidth.takeIf { node.style.widthPercent == null },
        height = node.style.height ?: attrHeight.takeIf { node.style.heightPercent == null },
        widthPercent = node.style.widthPercent ?: attrWidthPercent.takeIf { node.style.width == null },
        heightPercent = node.style.heightPercent ?: attrHeightPercent.takeIf { node.style.height == null }
    )
    val hasExplicitSize = effectiveStyle.width != null || effectiveStyle.height != null ||
        effectiveStyle.widthPercent != null || effectiveStyle.heightPercent != null

    // Keep the hit target on the measured CSS box, outside Coil's painter sizing.
    // A width:100%;height:auto image changes height when its drawable arrives.
    var intrinsicRatio by remember(src) { mutableStateOf<Float?>(null) }
    val autoHeight = effectiveStyle.height == null && effectiveStyle.heightPercent == null
    val sizedWidth = effectiveStyle.width != null || effectiveStyle.widthPercent != null
    val ratio = intrinsicRatio?.takeIf { autoHeight && sizedWidth }
    DisableSelection {
        BoxWithConstraints {
            val imageBox = Modifier
                .htmlMediaBoxModel(
                    effectiveStyle,
                    maxWidth.takeIf { it > 0.dp && it < Dp.Infinity },
                    maxHeight.takeIf { it > 0.dp && it < Dp.Infinity },
                    measuredBorder = nativeHtmlNodeModifier(node).then(
                        if (onImageClick != null) Modifier.clickable { onImageClick(src) } else Modifier
                    )
                )
                .then(if (ratio != null) Modifier.aspectRatio(ratio) else Modifier)
                .then(if (hasExplicitSize) Modifier else Modifier.defaultMinSize(minWidth = 120.dp, minHeight = 80.dp))
            Box(modifier = imageBox, propagateMinConstraints = true) {
                AsyncImage(
                    model = model,
                    contentDescription = node.attrs["alt"] ?: "图片",
                    contentScale = imageScale,
                    onSuccess = { state ->
                        val drawable = state.result.drawable
                        if (drawable.intrinsicWidth > 0 && drawable.intrinsicHeight > 0) {
                            intrinsicRatio = (drawable.intrinsicWidth.toFloat() / drawable.intrinsicHeight)
                                .takeIf { it.isFinite() && it > 0f }
                        }
                    }
                )
            }
        }
    }
}

/**
 * 解析图片的 width/height 属性。
 *
 * HTML 属性可以是纯数字（`width="36"`，单位 px），也可能带单位或百分号。
 * 解析不出来就返回 null，交给后续兜底。
 */
private fun parseHtmlSizeAttr(raw: String): Dp? {
    val value = raw.trim()
    if (value.isEmpty()) return null
    // 百分比（width="100%"）交给 style 的百分比通道，这里不处理
    if (value.endsWith("%")) return null
    val numeric = value.removeSuffix("px").removeSuffix("PX").trim()
    return numeric.toFloatOrNull()?.takeIf { it.isFinite() && it >= 0f }?.dp
}

@Composable
private fun HtmlDetailsNode(
    node: HtmlNode.Element,
    inheritedText: CssStyle,
    onImageClick: ((String) -> Unit)?,
    onLinkClick: ((String) -> Unit)?
) {
    var expanded by remember(node) { mutableStateOf(node.attrs.containsKey("open")) }
    val summary = node.children.firstOrNull { it is HtmlNode.Element && it.tag == "summary" }
    val content = node.children.filterNot { it == summary }
    val openStateStyle = remember(node.attrs[DETAILS_OPEN_STYLE_ATTR]) {
        node.attrs[DETAILS_OPEN_STYLE_ATTR]
            ?.takeIf { it.isNotBlank() }
            ?.let(CssParser::parseStyle)
    }
    val detailsStyle = if (expanded && openStateStyle != null) {
        node.style.mergeWith(openStateStyle)
    } else {
        node.style
    }

    // 三角箭头跟随 summary 自身的 CSS color。
    // 以前写死 MaterialTheme.colorScheme.primary，于是
    // `<summary style="color:#2563eb">` 的蓝色文字旁边配了个紫色箭头，很突兀。
    val detailsText = detailsStyle.mergeText(inheritedText)
    val summaryColor = (summary as? HtmlNode.Element)?.style?.color
        ?: detailsStyle.color ?: MaterialTheme.colorScheme.primary

    val fillWidth = htmlFillWidth()
    Column(modifier = fillWidth.htmlBoxModel(detailsStyle, node.cssDeclarations, nativeHtmlNodeModifier(node))) {
        Row(
            modifier = fillWidth
                .clickable { expanded = !expanded },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (expanded) Icons.Filled.ExpandMore else Icons.Filled.ChevronRight,
                contentDescription = if (expanded) "收起" else "展开",
                tint = summaryColor,
                modifier = Modifier.padding(end = 4.dp).size(18.dp)
            )
            Box(modifier = Modifier.weight(1f)) {
                DisableSelection {
                    if (summary != null) {
                        RenderHtmlNode(summary, detailsText, onImageClick, onLinkClick)
                    } else {
                        Text("详情", style = detailsText.toComposeTextStyle())
                    }
                }
            }
        }
        if (expanded) {
            Column(
                modifier = fillWidth
                    // 缩进跟箭头宽度对齐，看起来才是「展开的内容」而不是并列
                    .padding(start = 22.dp, top = 2.dp)
            ) {
                RenderInlineFlow(content, detailsText, onImageClick, onLinkClick)
            }
        }
    }
}

@Composable
private fun HtmlBlockquoteNode(
    node: HtmlNode.Element,
    inheritedText: CssStyle,
    onImageClick: ((String) -> Unit)?,
    onLinkClick: ((String) -> Unit)?
) {
    Column(
        modifier = htmlFillWidth()
            .htmlBoxModel(node.style.copy(borderLeft = node.style.borderLeft ?: "3px solid #e0e0e0"))
            .padding(start = 12.dp)
    ) {
        RenderInlineFlow(node.children, inheritedText, onImageClick, onLinkClick)
    }
}

@Composable
private fun HtmlListNode(
    node: HtmlNode.Element,
    inheritedText: CssStyle,
    onImageClick: ((String) -> Unit)?,
    onLinkClick: ((String) -> Unit)?
) {
    val items = node.children.filterIsInstance<HtmlNode.Element>().filter { it.tag == "li" }
    val ordered = node.tag == "ol"
    val start = positiveInt(node.attrs["start"], 1)
    val hideMarker = node.style.listStyleType?.equals("none", ignoreCase = true) == true

    val fillWidth = htmlFillWidth()
    Column(modifier = fillWidth.htmlBoxModel(node.style, node.cssDeclarations, nativeHtmlNodeModifier(node))) {
        if (items.isNotEmpty()) {
            items.forEachIndexed { index, item ->
                val marker = if (ordered) "${start + index}." else "•"
                Row(
                    modifier = fillWidth.htmlBoxModel(item.style, item.cssDeclarations, nativeHtmlNodeModifier(item)),
                    verticalAlignment = Alignment.Top
                ) {
                    if (!hideMarker) {
                        Text(
                            text = "$marker ",
                            style = inheritedText.toComposeTextStyle(),
                            modifier = Modifier.padding(end = 4.dp)
                        )
                    }
                    Column(modifier = fillWidth) {
                        RenderInlineFlow(item.children, item.style.mergeText(inheritedText), onImageClick, onLinkClick)
                    }
                }
            }
        } else {
            node.children.forEach { RenderHtmlNode(it, inheritedText, onImageClick, onLinkClick) }
        }
    }
}

private data class HtmlTableCell(
    val node: HtmlNode.Element,
    val isHeader: Boolean,
    val colSpan: Int
)

private data class HtmlTableRow(
    val style: CssStyle,
    val textStyle: CssStyle,
    val cells: List<HtmlTableCell>
)

private data class HtmlTableData(
    val style: CssStyle,
    val rows: List<HtmlTableRow>,
    val cellPadding: Int,
    val borderSpacing: Int
)

private fun extractTable(table: HtmlNode.Element, inheritedText: CssStyle): HtmlTableData {
    val rows = mutableListOf<HtmlTableRow>()

    fun walk(node: HtmlNode, parentText: CssStyle) {
        if (node is HtmlNode.Element && !node.isHiddenHtmlNode()) {
            val textStyle = node.style.mergeText(parentText)
            if (node.tag == "tr") {
                val cells = node.children
                    .filterIsInstance<HtmlNode.Element>()
                    .filter { (it.tag == "td" || it.tag == "th") && !it.isHiddenHtmlNode() }
                    .map {
                        HtmlTableCell(
                            node = it,
                            isHeader = it.tag == "th",
                            colSpan = positiveInt(it.attrs["colspan"], 1).coerceAtMost(100)
                        )
                    }
                rows += HtmlTableRow(node.style, textStyle, cells)
            } else if (node === table || node.tag in setOf("thead", "tbody", "tfoot")) {
                // A caption or nested table must never contribute rows to this table.
                node.children.forEach { walk(it, textStyle) }
            }
        }
    }

    walk(table, inheritedText)
    return HtmlTableData(
        style = table.style,
        rows = rows,
        cellPadding = positiveInt(table.attrs["cellpadding"], 1),
        borderSpacing = positiveInt(table.attrs["cellspacing"], table.style.borderSpacing?.value?.toInt() ?: 0)
    )
}

@Composable
private fun HtmlTableNode(
    node: HtmlNode.Element,
    inheritedText: CssStyle,
    onImageClick: ((String) -> Unit)?,
    onLinkClick: ((String) -> Unit)?
) {
    val table = remember(node, inheritedText) { extractTable(node, inheritedText) }
    val captions = node.children.filterIsInstance<HtmlNode.Element>()
        .filter { it.tag == "caption" && !it.isHiddenHtmlNode() }
    if (table.rows.isEmpty() && captions.isEmpty()) return
    val hState = rememberScrollState()
    val screenWidth = LocalConfiguration.current.screenWidthDp.dp

    Column(modifier = Modifier.htmlBoxModel(table.style, node.cssDeclarations, nativeHtmlNodeModifier(node)).fillMaxWidth()) {
        captions.forEach { caption ->
            RenderHtmlNode(caption, node.style.mergeText(inheritedText), onImageClick, onLinkClick)
        }
        if (table.rows.isEmpty()) return@Column
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val viewportWidth = if (maxWidth < Dp.Infinity && maxWidth > 0.dp) {
                maxWidth
            } else {
                screenWidth
            }
            val columnCount = table.rows.maxOf { row -> row.cells.sumOf { it.colSpan } }.coerceAtLeast(1)
            val columnWidth = (viewportWidth / columnCount).coerceIn(120.dp, 280.dp)
            Box(
                modifier = Modifier
                    .width(viewportWidth)
                    .horizontalScroll(hState)
            ) {
                Column {
                    table.rows.forEach { row ->
                        Row(
                            modifier = Modifier
                                .then(if (row.style.backgroundColor != null) Modifier.background(row.style.backgroundColor) else Modifier)
                                .padding(bottom = table.borderSpacing.dp),
                            horizontalArrangement = Arrangement.Start
                        ) {
                            row.cells.forEach { cell ->
                                val baseText = if (cell.isHeader) row.textStyle.copy(fontWeight = FontWeight.Bold) else row.textStyle
                                Box(
                                    modifier = Modifier
                                        .width(columnWidth * cell.colSpan)
                                        .then(
                                            if (cell.node.style.backgroundColor != null) Modifier.background(cell.node.style.backgroundColor)
                                            else Modifier
                                        )
                                        .padding(
                                            top = (cell.node.style.paddingTop ?: cell.node.style.padding ?: table.cellPadding.dp).coerceAtLeast(0.dp),
                                            bottom = (cell.node.style.paddingBottom ?: cell.node.style.padding ?: table.cellPadding.dp).coerceAtLeast(0.dp),
                                            start = (cell.node.style.paddingLeft ?: cell.node.style.padding ?: 12.dp).coerceAtLeast(0.dp),
                                            end = (cell.node.style.paddingRight ?: cell.node.style.padding ?: 12.dp).coerceAtLeast(0.dp)
                                        )
                                ) {
                                    Column {
                                        RenderInlineFlow(
                                            children = cell.node.children,
                                            inheritedText = cell.node.style.mergeText(baseText),
                                            onImageClick = onImageClick,
                                            onLinkClick = onLinkClick
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
