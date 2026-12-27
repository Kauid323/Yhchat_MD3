package com.yhchat.canary.ui.components

import android.os.Build
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import com.yhchat.canary.ui.components.htmltext.HtmlTextMessage
import androidx.compose.animation.CapturedAnimatedVisibility
import androidx.compose.runtime.computedStateOf
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.TextLayoutResult
import com.mikepenz.markdown.compose.extendedspans.ExtendedSpanPainter
import com.mikepenz.markdown.compose.extendedspans.ExtendedSpans
import com.mikepenz.markdown.compose.extendedspans.RoundedCornerSpanPainter
import com.mikepenz.markdown.model.markdownExtendedSpans
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.hrm.latex.renderer.Latex
import com.hrm.latex.renderer.LatexAutoWrap
import com.hrm.latex.renderer.measure.rememberLatexMeasurer
import com.hrm.latex.renderer.model.LatexConfig
import com.mikepenz.markdown.m3.Markdown as MikepenzMarkdown
import com.mikepenz.markdown.model.MarkdownState
import com.mikepenz.markdown.model.ReferenceLinkHandler
import com.mikepenz.markdown.model.rememberMarkdownState
import com.mikepenz.markdown.compose.LocalMarkdownColors
import com.mikepenz.markdown.compose.LocalMarkdownDimens
import com.mikepenz.markdown.compose.LocalMarkdownComponents
import com.mikepenz.markdown.compose.components.MarkdownComponentModel
import com.mikepenz.markdown.compose.components.markdownComponents
import com.mikepenz.markdown.compose.elements.MarkdownDivider
import com.mikepenz.markdown.compose.elements.VerticalMarkdownDivider
import com.mikepenz.markdown.compose.MarkdownElement
import com.mikepenz.markdown.annotator.annotatorSettings
import com.mikepenz.markdown.annotator.buildMarkdownAnnotatedString
import com.mikepenz.markdown.utils.getUnescapedTextInNode
import org.intellij.markdown.MarkdownElementTypes
import org.intellij.markdown.ast.findChildOfType
import org.intellij.markdown.ast.ASTNode
import org.intellij.markdown.flavours.gfm.GFMElementTypes
import org.intellij.markdown.flavours.gfm.GFMTokenTypes
import org.intellij.markdown.flavours.gfm.GFMFlavourDescriptor
import org.intellij.markdown.parser.CancellationToken
import org.intellij.markdown.parser.MarkdownParser
import java.util.Collections
import kotlinx.coroutines.delay


val LocalMarkdownLinkColor = androidx.compose.runtime.compositionLocalOf { Color.Unspecified }
private val LocalMarkdownBodyColor = androidx.compose.runtime.compositionLocalOf { Color.Unspecified }
private val LocalMarkdownSearchQuery = androidx.compose.runtime.compositionLocalOf { "" }
private val LocalMarkdownDetailsDepth = androidx.compose.runtime.compositionLocalOf { 0 }

private const val MARKDOWN_SEGMENT_BATCH_SIZE = 6

private data class MarkdownPreparationKey(
    val source: String,
    val enableMdx: Boolean,
    val enableVuePress: Boolean,
    val enableEmojiShortcodes: Boolean,
    val normalizeFootnotes: Boolean
)

// Only pure data is shared: anchor targets/requesters belong to a composition instance.
private data class PreparedMarkdown(
    val key: MarkdownPreparationKey,
    val normalizedMarkdown: String,
    val segments: List<MarkdownSegment>
)

private object MarkdownPreparationCache {
    private const val MAX_ENTRIES = 64
    private const val MAX_CHARACTERS = 1_000_000
    private val entries = LinkedHashMap<MarkdownPreparationKey, PreparedMarkdown>(MAX_ENTRIES, 0.75f, true)
    private var characters = 0

    @Synchronized
    fun get(key: MarkdownPreparationKey): PreparedMarkdown? = entries[key]

    @Synchronized
    fun put(prepared: PreparedMarkdown) {
        val weight = prepared.key.source.length.toLong() + prepared.normalizedMarkdown.length
        if (weight > MAX_CHARACTERS) return
        entries.remove(prepared.key)?.let { characters -= it.key.source.length + it.normalizedMarkdown.length }
        entries[prepared.key] = prepared
        characters += weight.toInt()
        val iterator = entries.entries.iterator()
        while (entries.size > MAX_ENTRIES || characters > MAX_CHARACTERS) {
            val entry = iterator.next().value
            characters -= entry.key.source.length + entry.normalizedMarkdown.length
            iterator.remove()
        }
    }
}

private class MarkdownWarmupBudget {
    var remainingBodies = 24
    var remainingCharacters = 200_000
    var remainingCodeCharacters = 64_000
}

private fun prepareMarkdown(
    context: Context,
    key: MarkdownPreparationKey,
    budget: MarkdownWarmupBudget = MarkdownWarmupBudget(),
    depth: Int = 0
): PreparedMarkdown {
    MarkdownPreparationCache.get(key)?.let { return it }
    val emojiMap = if (key.enableEmojiShortcodes) loadEmojiShortcodes(context) else emptyMap()
    val emojiMarkdown = if (emojiMap.isEmpty()) key.source else replaceEmojiShortcodes(key.source, emojiMap)
    val footnoteMarkdown = if (key.normalizeFootnotes) normalizeMarkdownFootnotes(emojiMarkdown) else emojiMarkdown
    val vuePressMarkdown = if (key.enableVuePress) normalizeVuePressMarkdown(footnoteMarkdown) else footnoteMarkdown
    val compatibleMarkdown = if (key.enableMdx) {
        MarkdownRendererCache.getMdxMarkdown(vuePressMarkdown)
    } else {
        vuePressMarkdown
    }
    val normalizedMarkdown = MarkdownRendererCache.getNormalizedMarkdown(compatibleMarkdown)
    val segments = MarkdownRendererCache.getSegments(normalizedMarkdown).ifEmpty {
        if (key.source.isBlank()) emptyList() else listOf(MarkdownSegment.PlainText(key.source))
    }

    // Warm all pure per-run parsers before those runs are composed on the UI thread.
    segments.filterIsInstance<MarkdownSegment.Text>().forEach { segment ->
        MarkdownRendererCache.getTaskRuns(segment.content).forEach { run ->
            when (run) {
                is TaskRun.Markdown -> MarkdownRendererCache.getMarkdownRenderBlocks(run.content)
                    .forEach { block -> MarkdownRendererCache.warmMarkdownRenderCaches(block) }
                is TaskRun.Task -> MarkdownRendererCache.warmMarkdownRenderCaches(run.content)
            }
        }
    }

    // Use the already-normalized tab bodies and the exact flags used by recursive MarkdownText.
    // Finish this bounded warmup before publishing the parent, including its initially hidden tabs.
    for (segment in segments) {
        when (segment) {
            is MarkdownSegment.Tabs -> if (depth < 3) {
                for (tab in segment.group.tabs) {
                    val childKey = MarkdownPreparationKey(tab.content, false, false, false, false)
                    if (MarkdownPreparationCache.get(childKey) != null) continue
                    if (budget.remainingBodies <= 0 || tab.content.length > budget.remainingCharacters) continue
                    budget.remainingBodies--
                    budget.remainingCharacters -= tab.content.length
                    try {
                        prepareMarkdown(context, childKey, budget, depth + 1)
                    } catch (cancelled: kotlinx.coroutines.CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        // A failed speculative child must not replace the parent with a fallback.
                    }
                }
            }
            is MarkdownSegment.CodeBlock -> if (segment.code.length <= budget.remainingCodeCharacters) {
                budget.remainingCodeCharacters -= segment.code.length
                val language = parseMarkdownCodeOptions(segment.language).language
                val code = markdownCodeLines(segment.code).joinToString("\n") { it.text }
                warmMarkdownCodeHighlight(code, language)
            }
            else -> Unit
        }
    }

    return PreparedMarkdown(key, normalizedMarkdown, segments).also(MarkdownPreparationCache::put)
}

/**
 * Markdown文本渲染组件
 *
 * Markdown 图片单独提取出来，用 Compose 自己渲染
 * 这样可以精确控制图片宽度、请求头和点击预览行为
 */
@Composable
fun MarkdownContent(
    markdown: String,
    modifier: Modifier = Modifier,
    textColor: Color = MaterialTheme.colorScheme.onSurface,
    backgroundColor: Color = Color.Transparent,
    onImageClick: ((String) -> Unit)? = null,
    imageReferer: String? = "https://myapp.jwznb.com",
    enableHtmlRendering: Boolean = true,
    highlightKeyword: String = "",
    enableTextSelection: Boolean = true,
    persistRenderState: Boolean = true,
    enableMdx: Boolean = true,
    enableVuePress: Boolean = true,
    enableEmojiShortcodes: Boolean = true
) {
    val context = LocalContext.current
    val host = LocalMarkdownHost.current
    var previewImageUrl by remember { mutableStateOf<String?>(null) }
    var footnotePopup by remember { mutableStateOf<Pair<String, String>?>(null) }
    val latexEnabled = remember { Build.VERSION.SDK_INT >= Build.VERSION_CODES.M }
    val applicationContext = context.applicationContext
    val displayMarkdown = if (persistRenderState) {
        markdown
    } else {
        rememberStreamingMarkdown(markdown)
    }
    val inheritedAnchors = LocalMarkdownAnchors.current
    val normalizeFootnotes = inheritedAnchors == null
    val preparationKey = remember(displayMarkdown, enableMdx, enableVuePress, enableEmojiShortcodes, normalizeFootnotes) {
        MarkdownPreparationKey(
            source = displayMarkdown,
            enableMdx = enableMdx,
            enableVuePress = enableVuePress,
            enableEmojiShortcodes = enableEmojiShortcodes,
            normalizeFootnotes = normalizeFootnotes
        )
    }
    val cachedPrepared = remember(preparationKey) { MarkdownPreparationCache.get(preparationKey) }
    var preparedMarkdown by remember(preparationKey) { mutableStateOf(cachedPrepared) }
    var visibleSegmentCount by remember(preparationKey) {
        mutableStateOf(cachedPrepared?.segments?.size ?: 0)
    }
    var instanceAnchors by remember(preparationKey) { mutableStateOf<MarkdownAnchorRegistry?>(null) }

    LaunchedEffect(preparationKey, applicationContext) {
        // A tab/cache hit is already visible in this composition, without a loading state reset.
        val cached = preparedMarkdown ?: MarkdownPreparationCache.get(preparationKey)
        val prepared = cached ?: withContext(Dispatchers.Default) {
            try {
                prepareMarkdown(applicationContext, preparationKey)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                PreparedMarkdown(
                    key = preparationKey,
                    normalizedMarkdown = preparationKey.source,
                    segments = listOf(MarkdownSegment.PlainText(preparationKey.source))
                )
            }
        }
        preparedMarkdown = prepared
        visibleSegmentCount = if (cached != null) prepared.segments.size
            else minOf(MARKDOWN_SEGMENT_BATCH_SIZE, prepared.segments.size)
        // Publish the first batch immediately; only subsequent cold batches wait for a frame.
        while (visibleSegmentCount < prepared.segments.size) {
            withFrameNanos { }
            visibleSegmentCount = (visibleSegmentCount + MARKDOWN_SEGMENT_BATCH_SIZE)
                .coerceAtMost(prepared.segments.size)
        }
    }

    val activePrepared = preparedMarkdown?.takeIf { it.key == preparationKey }
    val normalizedMarkdown = activePrepared?.normalizedMarkdown.orEmpty()
    LaunchedEffect(activePrepared, inheritedAnchors) {
        if (inheritedAnchors == null && activePrepared != null && instanceAnchors == null) {
            // Never cache live anchor targets, or parse a cached long document on the UI thread.
            instanceAnchors = withContext(Dispatchers.Default) {
                MarkdownAnchorRegistry(activePrepared.normalizedMarkdown)
            }
        }
    }
    val anchors = inheritedAnchors ?: instanceAnchors ?: remember { MarkdownAnchorRegistry("") }
    val anchorScope = rememberCoroutineScope()
    val openLink: (String) -> Unit = { url ->
        val footnote = markdownFootnotePopup(url)
        if (footnote != null) {
            footnotePopup = footnote
        } else if (url.startsWith('#')) anchorScope.launch {
            if (!anchors.scrollTo(url)) Toast.makeText(context, "未找到标题，或目标位于尚未展开的内容中", Toast.LENGTH_SHORT).show()
        }
        else host.openLink(context, url)
    }
    val inheritedTabSelections = LocalMarkdownTabSelections.current
    val tabSelections = inheritedTabSelections ?: remember { androidx.compose.runtime.mutableStateMapOf<String, String>() }
    val segments = activePrepared?.segments?.let { all ->
        all.subList(0, visibleSegmentCount.coerceAtMost(all.size))
    }.orEmpty()
    val latexConfig = remember(textColor, context, anchors) {
        LatexConfig(
            fontSize = 16.sp,
            theme = com.hrm.latex.renderer.model.LatexTheme.auto(
                light = com.hrm.latex.renderer.model.LatexThemeColors(color = textColor),
                dark = com.hrm.latex.renderer.model.LatexThemeColors(color = textColor)
            ),
            accessibilityEnabled = true,
            onHyperlinkClick = { url ->
                try {
                    openLink(url)
                } catch (_: Exception) {
                }
            }
        )
    }

    CompositionLocalProvider(
        LocalMarkdownCellContent provides { cell ->
            MarkdownContent(
                markdown = cell, modifier = Modifier.fillMaxWidth(), textColor = textColor,
                imageReferer = imageReferer, onImageClick = onImageClick,
                enableHtmlRendering = enableHtmlRendering, highlightKeyword = highlightKeyword,
                enableTextSelection = false, persistRenderState = persistRenderState,
                enableMdx = false, enableVuePress = false, enableEmojiShortcodes = false
            )
        },
        LocalMarkdownTabSelections provides tabSelections,
        LocalMarkdownAnchors provides anchors,
        LocalMarkdownBodyColor provides textColor,
        LocalMarkdownSearchQuery provides highlightKeyword.trim()
    ) {
    Column(
        modifier = modifier
            .wrapContentWidth()
            .background(backgroundColor),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if ((activePrepared == null || visibleSegmentCount == 0) && displayMarkdown.isNotBlank()) {
            Text(
                text = "…",
                color = textColor.copy(alpha = 0.45f),
                style = MaterialTheme.typography.bodyMedium
            )
        }
        segments.forEach { segment ->
            when (segment) {
                is MarkdownSegment.PlainText -> Text(segment.content, color = textColor)
                is MarkdownSegment.Text -> {
                    if (segment.content.isNotBlank()) {
                        val taskRuns = MarkdownRendererCache.getTaskRuns(segment.content)
                        val textContent: @Composable () -> Unit = {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                taskRuns.forEach { run ->
                                    when (run) {
                                        is TaskRun.Markdown -> {
                                            if (run.content.isBlank()) return@forEach
                                            MarkdownRendererCache.getMarkdownRenderBlocks(run.content).forEach { block ->
                                                if (block.isNotBlank()) {
                                                    MarkdownTextRun(
                                                        content = block,
                                                        latexConfig = latexConfig,
                                                        latexEnabled = latexEnabled,
                                                        highlightKeyword = highlightKeyword,
                                                        persistRenderState = persistRenderState,
                                                        enableTextSelection = enableTextSelection,
                                                        onLinkClicked = { url ->
                                                            try {
                                                                openLink(url)
                                                            } catch (_: Exception) {
                                                            }
                                                        }
                                                    )
                                                }
                                            }
                                        }
                                        is TaskRun.Task -> {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(vertical = 2.dp),
                                                verticalAlignment = Alignment.Top
                                            ) {
                                                MarkdownTaskIcon(run.checked)
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Box(modifier = Modifier.fillMaxWidth()) {
                                                    MarkdownTextRun(
                                                        content = run.content,
                                                        latexConfig = latexConfig,
                                                        latexEnabled = latexEnabled,
                                                        highlightKeyword = highlightKeyword,
                                                        persistRenderState = persistRenderState,
                                                        enableTextSelection = enableTextSelection,
                                                        onLinkClicked = { url ->
                                                            try {
                                                                openLink(url)
                                                            } catch (_: Exception) {
                                                            }
                                                        }
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        textContent()
                    }
                }

                is MarkdownSegment.Quote -> {
                    val quoteColor = MaterialTheme.colorScheme.onSurfaceVariant
                    MarkdownContent(
                        markdown = segment.body,
                        modifier = Modifier.fillMaxWidth().drawBehind {
                            val x = 4.dp.toPx()
                            drawLine(quoteColor, Offset(x, 0f), Offset(x, size.height), 2.dp.toPx())
                        }.padding(horizontal = 16.dp, vertical = 4.dp),
                        textColor = textColor, onImageClick = onImageClick, imageReferer = imageReferer,
                        enableHtmlRendering = enableHtmlRendering, highlightKeyword = highlightKeyword,
                        enableTextSelection = enableTextSelection, persistRenderState = persistRenderState,
                        enableMdx = false, enableVuePress = false, enableEmojiShortcodes = false
                    )
                }

                is MarkdownSegment.Image -> {
                    MarkdownInlineImage(
                        url = segment.url,
                        alt = segment.alt,
                        imageReferer = imageReferer,
                        onClick = { url ->
                            if (segment.link != null) {
                                runCatching { openLink(segment.link) }
                                    .onFailure { Toast.makeText(context, "无法打开图片链接", Toast.LENGTH_SHORT).show() }
                            } else {
                                onImageClick?.invoke(url) ?: run { previewImageUrl = url }
                            }
                        }
                    )
                }

                is MarkdownSegment.Html -> {
                    if (enableHtmlRendering) {
                        HtmlTextMessage(
                            html = segment.content,
                            modifier = Modifier.fillMaxWidth(),
                            color = textColor,
                            style = MaterialTheme.typography.bodyMedium,
                            onImageClick = { url ->
                                onImageClick?.invoke(url) ?: run {
                                    previewImageUrl = url
                                }
                            },
                            onUriClick = { url ->
                                try {
                                    openLink(url)
                                } catch (_: Exception) {
                                }
                            },
                            useAdvancedRenderer = true
                        )
                    } else {
                        Text(
                            text = segment.content,
                            style = MaterialTheme.typography.bodyMedium,
                            color = textColor,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
                
                is MarkdownSegment.Hint -> MarkdownHintContent(segment.hint) { body ->
                    MarkdownContent(
                        markdown = body, textColor = textColor, onImageClick = onImageClick,
                        imageReferer = imageReferer, enableHtmlRendering = enableHtmlRendering,
                        highlightKeyword = highlightKeyword, enableTextSelection = enableTextSelection,
                        persistRenderState = persistRenderState,
                        enableMdx = false, enableVuePress = false, enableEmojiShortcodes = false
                    )
                }
                is MarkdownSegment.Tabs -> MarkdownTabsContent(segment.group) { body ->
                    MarkdownContent(
                        markdown = body, textColor = textColor, backgroundColor = backgroundColor,
                        onImageClick = onImageClick, imageReferer = imageReferer,
                        enableHtmlRendering = enableHtmlRendering, highlightKeyword = highlightKeyword,
                        enableTextSelection = enableTextSelection, persistRenderState = persistRenderState,
                        enableMdx = false, enableVuePress = false, enableEmojiShortcodes = false
                    )
                }
                is MarkdownSegment.CodeBlock -> {
                    val chartLanguage = parseMarkdownCodeOptions(segment.language).language.orEmpty()
                    if (chartLanguage == "component") {
                        MarkdownComponentFence(segment.language.orEmpty(), segment.code)
                    } else if (isMarkdownChartLanguage(chartLanguage)) {
                        MarkdownChart(chartLanguage, segment.code)
                    } else CodeBlockComponent(
                        code = segment.code,
                        language = segment.language,
                        enableTextSelection = enableTextSelection
                    )
                }

                is MarkdownSegment.Details -> {
                    MarkdownDetailsBlock(
                        summary = segment.summary,
                        contentMarkdown = segment.content,
                        initiallyExpanded = segment.initiallyExpanded,
                        textColor = textColor,
                        enableHtmlRendering = enableHtmlRendering,
                        imageReferer = imageReferer,
                        onImageClick = onImageClick,
                        highlightKeyword = highlightKeyword,
                        persistRenderState = persistRenderState,
                        onSummaryLinkClicked = { url ->
                            try {
                                openLink(url)
                            } catch (_: Exception) {
                            }
                        }
                    )
                }
            }
        }
    }
    }

    previewImageUrl?.let { imageUrl ->
        LocalMarkdownHost.current.ImagePreview(
            imageUrl = imageUrl,
            onDismiss = { previewImageUrl = null }
        )
    }
    footnotePopup?.let { (number, content) ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { footnotePopup = null },
            title = { Text("脚注 $number") },
            text = {
                SelectionContainer {
                    Text(content, color = textColor, style = MaterialTheme.typography.bodyMedium)
                }
            },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = { footnotePopup = null }) {
                    Text("关闭")
                }
            }
        )
    }
}

@Composable
private fun MarkdownTextRun(
    content: String,
    latexConfig: LatexConfig,
    latexEnabled: Boolean,
    highlightKeyword: String,
    persistRenderState: Boolean,
    enableTextSelection: Boolean,
    onLinkClicked: (String) -> Unit
) {
    val allowSelectionForThisRun =
        enableTextSelection && !MarkdownRendererCache.shouldDisableSelectionForPerformance(content)
    val maybeSelection: @Composable (@Composable () -> Unit) -> Unit = { body ->
        if (allowSelectionForThisRun) {
            SelectionContainer { body() }
        } else {
            body()
        }
    }

    // Tables have already been isolated as complete blocks. Splitting an inline formula by
    // line here would send the header and each row to different Markdown parsers.
    if (!latexEnabled || content.startsWith('|') && content.lineSequence().drop(1).firstOrNull()?.let(::isPipeTableSeparator) == true) {
        val highlightedMarkdown = content
        maybeSelection {
            Box(modifier = Modifier.fillMaxWidth()) {
                MikepenzMarkdownText(
                    markdown = highlightedMarkdown,
                    baseColor = LocalMarkdownBodyColor.current,
                    onLinkClicked = onLinkClicked,
                    persistRenderState = persistRenderState,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
        return
    }

    val latexSegments = MarkdownRendererCache.getLatexSegments(content)
    if (latexSegments.size == 1 && latexSegments.first() is MarkdownInlineSegment.Markdown) {
        val highlightedMarkdown = content
        maybeSelection {
            Box(modifier = Modifier.fillMaxWidth()) {
                MikepenzMarkdownText(
                    markdown = highlightedMarkdown,
                    baseColor = LocalMarkdownBodyColor.current,
                    onLinkClicked = onLinkClicked,
                    persistRenderState = persistRenderState,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
        return
    }

    val onlyInlineLatex = latexSegments.none { it is MarkdownInlineSegment.LatexBlock }
    if (onlyInlineLatex) {
        InlineMarkdownWithLatex(
            segments = latexSegments,
            latexConfig = latexConfig,
            highlightKeyword = highlightKeyword,
            enableTextSelection = enableTextSelection,
            onLinkClicked = onLinkClicked
        )
        return
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        latexSegments.forEach { segment ->
            when (segment) {
                is MarkdownInlineSegment.Markdown -> {
                    if (segment.content.isNotBlank()) {
                        val highlightedMarkdown = segment.content
                        maybeSelection {
                            MikepenzMarkdownText(
                                markdown = highlightedMarkdown,
                                baseColor = LocalMarkdownBodyColor.current,
                                onLinkClicked = onLinkClicked,
                                persistRenderState = persistRenderState,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }

                is MarkdownInlineSegment.LatexInline -> {
                    LatexInlineText(
                        latex = segment.content,
                        latexConfig = latexConfig
                    )
                }

                is MarkdownInlineSegment.LatexBlock -> {
                    LatexAutoWrap(
                        latex = segment.content,
                        modifier = Modifier.fillMaxWidth(),
                        config = latexConfig
                    )
                }
            }
        }
    }
}

// The library's rounded painter normally replaces every span background, including
// search results and spoilers. Only the inline code style uses a monospace background.
private class InlineCodePainter : ExtendedSpanPainter() {
    private val rounded = RoundedCornerSpanPainter(
        cornerRadius = 6.sp,
        padding = RoundedCornerSpanPainter.TextPaddingValues(horizontal = 0.sp, vertical = 0.sp),
        topMargin = 1.sp,
        bottomMargin = 1.sp
    )

    override fun decorate(
        span: SpanStyle, start: Int, end: Int, text: AnnotatedString, builder: AnnotatedString.Builder
    ): SpanStyle = if (span.fontFamily == FontFamily.Monospace && span.background != Color.Unspecified) {
        rounded.decorate(span, start, end, text, builder)
    } else span

    override fun decorate(
        linkAnnotation: LinkAnnotation, start: Int, end: Int, text: AnnotatedString, builder: AnnotatedString.Builder
    ): LinkAnnotation = linkAnnotation

    override fun drawInstructionsFor(layoutResult: TextLayoutResult, color: Color?) =
        rounded.drawInstructionsFor(layoutResult, color)
}

@Composable
private fun MikepenzMarkdownText(
    markdown: String,
    baseColor: Color,
    onLinkClicked: (String) -> Unit,
    persistRenderState: Boolean,
    modifier: Modifier = Modifier
) {
    val uriHandler = remember(onLinkClicked) {
        object : UriHandler {
            override fun openUri(uri: String) {
                onLinkClicked(uri)
            }
        }
    }
    val bodyStyle = MaterialTheme.typography.bodyMedium.copy(
        fontFamily = FontFamily.SansSerif,
        fontSynthesis = androidx.compose.ui.text.font.FontSynthesis.All,
        color = baseColor,
        lineHeight = markdownBodyLineHeight,
        lineHeightStyle = LineHeightStyle(
            alignment = LineHeightStyle.Alignment.Proportional,
            trim = LineHeightStyle.Trim.None,
            mode = LineHeightStyle.Mode.PerLine
        )
    )
    val colors = com.mikepenz.markdown.m3.markdownColor(
        text = baseColor,
        inlineCodeBackground = baseColor.copy(alpha = 0.11f)
    )
    val extendedSpans = if ('`' in markdown) {
        markdownExtendedSpans { remember { ExtendedSpans(InlineCodePainter()) } }
    } else {
        markdownExtendedSpans()
    }
    val linkStyles = TextLinkStyles(
        style = SpanStyle(
            color = LocalMarkdownLinkColor.current.takeUnless { it == Color.Unspecified } ?: MaterialTheme.colorScheme.primary,
            textDecoration = TextDecoration.Underline
        )
    )
    val typography = com.mikepenz.markdown.m3.markdownTypography(
        h1 = MaterialTheme.typography.headlineMedium.copy(
            color = baseColor,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.SansSerif,
            fontSynthesis = androidx.compose.ui.text.font.FontSynthesis.All,
            lineHeight = 34.sp
        ),
        h2 = MaterialTheme.typography.headlineSmall.copy(
            color = baseColor,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.SansSerif,
            fontSynthesis = androidx.compose.ui.text.font.FontSynthesis.All,
            lineHeight = 30.sp
        ),
        h3 = MaterialTheme.typography.titleLarge.copy(
            color = baseColor,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.SansSerif,
            fontSynthesis = androidx.compose.ui.text.font.FontSynthesis.All,
            lineHeight = 28.sp
        ),
        h4 = MaterialTheme.typography.titleMedium.copy(
            color = baseColor,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.SansSerif,
            fontSynthesis = androidx.compose.ui.text.font.FontSynthesis.All,
            lineHeight = 22.sp
        ),
        h5 = MaterialTheme.typography.titleSmall.copy(
            color = baseColor,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.SansSerif,
            fontSynthesis = androidx.compose.ui.text.font.FontSynthesis.All,
            lineHeight = 22.sp
        ),
        h6 = MaterialTheme.typography.labelLarge.copy(
            color = baseColor,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.SansSerif,
            fontSynthesis = androidx.compose.ui.text.font.FontSynthesis.All,
            lineHeight = 20.sp
        ),
        text = bodyStyle,
        paragraph = bodyStyle,
        ordered = bodyStyle,
        bullet = bodyStyle,
        list = bodyStyle,
        quote = bodyStyle.copy(color = MaterialTheme.colorScheme.onSurfaceVariant),
        code = MaterialTheme.typography.bodySmall.copy(
            color = baseColor,
            fontFamily = FontFamily.Monospace,
            lineHeight = 20.sp
        ),
        inlineCode = bodyStyle.copy(fontFamily = FontFamily.Monospace),
        textLink = linkStyles,
        table = bodyStyle
    )
    val referenceLinkHandler = remember { PersistentReferenceLinkHandler() }
    val defaultAnnotator = com.mikepenz.markdown.model.markdownAnnotator(
        config = com.mikepenz.markdown.model.markdownAnnotatorConfig(eolAsNewLine = true)
    )
    val defaultAnnotationSettings = annotatorSettings(
        annotator = defaultAnnotator,
        linkTextSpanStyle = typography.textLink,
        codeSpanStyle = typography.inlineCode.toSpanStyle().copy(background = colors.inlineCodeBackground),
        referenceLinkHandler = referenceLinkHandler,
        uriHandler = uriHandler,
        highlightSpanStyle = SpanStyle(background = MaterialTheme.colorScheme.tertiaryContainer)
    )
    var revealSpoilers by remember(markdown) { mutableStateOf(false) }
    val headingAttributes = remember(markdown) { markdownHeadingAttributeRanges(markdown) }
    val styleRanges = remember(markdown) { markdownStyleRanges(markdown) }
    val searchQuery = LocalMarkdownSearchQuery.current
    val highlightColor = MaterialTheme.colorScheme.tertiaryContainer
    val annotator = com.mikepenz.markdown.model.markdownAnnotator(
        config = com.mikepenz.markdown.model.markdownAnnotatorConfig(eolAsNewLine = true),
        annotate = { source, child ->
            val strong = child.type == MarkdownElementTypes.STRONG
            val prose = child.type == org.intellij.markdown.MarkdownTokenTypes.TEXT ||
                child.type == org.intellij.markdown.MarkdownTokenTypes.WHITE_SPACE
            val hiddenHeadingAttribute = headingAttributes.any { child.startOffset >= it.first && child.endOffset <= it.last + 1 }
            val footnote = markdownFootnoteNumber(source, child)
            if (hiddenHeadingAttribute) true else if (footnote != null) {
                val start = length
                val target = "#fn-$footnote"
                append("[$footnote]")
                addLink(LinkAnnotation.Clickable(target, styles = linkStyles,
                    linkInteractionListener = { uriHandler.openUri(target) }), start, length)
                addStyle(SpanStyle(baselineShift = BaselineShift.Superscript, fontSize = 0.75.em), start, length)
                true
            } else if (strong || prose) {
                val start = length
                if (strong) {
                    val rendered = buildAnnotatedString {
                        buildMarkdownAnnotatedString(source, child, defaultAnnotationSettings)
                    }
                    val containsInnerStyle = styleRanges.any { it.start >= child.startOffset && it.end <= child.endOffset }
                    val rawStrong = source.substring(child.startOffset, child.endOffset)
                    append(if (containsInnerStyle && '`' !in rawStrong) {
                        stylizeMarkdownText(rendered, highlightColor, revealSpoilers)
                    } else rendered)
                    addStyle(SpanStyle(
                        fontWeight = FontWeight.Black,
                        fontSize = 1.06.em,
                        fontSynthesis = androidx.compose.ui.text.font.FontSynthesis.All
                    ), start, length)
                } else if (headingAttributes.any { it.first < child.endOffset && it.last >= child.startOffset }) {
                    val visibleEnd = headingAttributes.filter { it.first < child.endOffset && it.last >= child.startOffset }.minOf { it.first }
                    append(source.substring(child.startOffset, maxOf(child.startOffset, visibleEnd)))
                } else if (styleRanges.any { it.start < child.endOffset && it.end > child.startOffset }) {
                    append(markdownStyledSlice(source, child.startOffset, child.endOffset, styleRanges, highlightColor, revealSpoilers))
                } else append(child.getUnescapedTextInNode(source))
                styleRanges.filter { it.innerStart <= child.startOffset && it.innerEnd >= child.endOffset }.forEach {
                    if (length > start) addStyle(markdownRangeStyle(it, highlightColor, revealSpoilers), start, length)
                }
                // Search rendered text, never link destinations or Markdown delimiters.
                if (searchQuery.isNotBlank()) {
                    val visible = toAnnotatedString().text
                    var from = (start - searchQuery.length + 1).coerceAtLeast(0)
                    while (from < visible.length) {
                        val found = visible.indexOf(searchQuery, from, ignoreCase = true)
                        if (found < 0) break
                        addStyle(SpanStyle(background = highlightColor), found, found + searchQuery.length)
                        from = found + searchQuery.length
                    }
                }
                true
            } else false
        }
    )
    val defaults = com.mikepenz.markdown.compose.components.CurrentComponentsBridge
    val components = markdownComponents(
        text = { MarkdownSearchComponent(it, defaults.text, it.typography.text) },
        paragraph = { MarkdownSearchComponent(it, defaults.paragraph, it.typography.paragraph) },
        heading1 = { model -> MarkdownAnchorHeading(model) { MarkdownSearchComponent(it, defaults.heading1, it.typography.h1, true, org.intellij.markdown.MarkdownTokenTypes.ATX_CONTENT) } },
        heading2 = { MarkdownSectionHeading(it, defaults.heading2, it.typography.h2) },
        heading3 = { MarkdownSectionHeading(it, defaults.heading3, it.typography.h3) },
        heading4 = { model -> MarkdownAnchorHeading(model) { MarkdownSearchComponent(it, defaults.heading4, it.typography.h4, true, org.intellij.markdown.MarkdownTokenTypes.ATX_CONTENT) } },
        heading5 = { model -> MarkdownAnchorHeading(model) { MarkdownSearchComponent(it, defaults.heading5, it.typography.h5, true, org.intellij.markdown.MarkdownTokenTypes.ATX_CONTENT) } },
        heading6 = { model -> MarkdownAnchorHeading(model) { MarkdownSearchComponent(it, defaults.heading6, it.typography.h6, true, org.intellij.markdown.MarkdownTokenTypes.ATX_CONTENT) } },
        setextHeading1 = { model -> MarkdownAnchorHeading(model) { MarkdownSearchComponent(it, defaults.setextHeading1, it.typography.h1, true, org.intellij.markdown.MarkdownTokenTypes.SETEXT_CONTENT) } },
        setextHeading2 = { MarkdownSectionHeading(it, defaults.setextHeading2, it.typography.h2) },
        table = { model ->
            com.mikepenz.markdown.compose.elements.MarkdownTable(
                content = model.content,
                node = model.node,
                style = model.typography.table,
                headerBlock = { content, header, width, style ->
                    if (LocalRenderedTextSearch.current != null || hasRichTableCell(header)) MarkdownSearchTableRow(content, header, width, style, true)
                    else com.mikepenz.markdown.compose.elements.MarkdownTableHeader(
                        content = content, header = header, tableWidth = width, style = style,
                        maxLines = Int.MAX_VALUE,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Clip
                    )
                },
                rowBlock = { content, row, width, style ->
                    if (LocalRenderedTextSearch.current != null || hasRichTableCell(row)) MarkdownSearchTableRow(content, row, width, style, false)
                    else com.mikepenz.markdown.compose.elements.MarkdownTableRow(
                        content = content, header = row, tableWidth = width, style = style,
                        maxLines = Int.MAX_VALUE,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Clip
                    )
                }
            )
        }
    )
    val flavour = remember { GFMFlavourDescriptor() }
    if (markdown.contains("!!")) {
        androidx.compose.material3.TextButton(onClick = { revealSpoilers = !revealSpoilers }) {
            Text(if (revealSpoilers) "隐藏剧透" else "显示剧透")
        }
    }
    val parser = remember(flavour) {
        MarkdownParser(flavour, cancellationToken = CancellationToken.NonCancellable)
    }
    CompositionLocalProvider(
        LocalUriHandler provides uriHandler
    ) {
        if (persistRenderState) {
            val markdownState = rememberPersistentMarkdownState(
                content = markdown,
                flavour = flavour,
                parser = parser,
                referenceLinkHandler = referenceLinkHandler
            )
            MikepenzMarkdown(
                markdownState = markdownState,
                modifier = modifier,
                colors = colors,
                typography = typography,
                components = components,
                extendedSpans = extendedSpans,
                annotator = annotator
            )
        } else {
            val markdownState = rememberMarkdownState(
                content = markdown,
                lookupLinks = true,
                retainState = false,
                flavour = flavour,
                parser = parser,
                referenceLinkHandler = referenceLinkHandler,
                immediate = true
            )
            MikepenzMarkdown(
                markdownState = markdownState,
                modifier = modifier,
                colors = colors,
                typography = typography,
                components = components,
                extendedSpans = extendedSpans,
                annotator = annotator
            )
        }
    }
}

@Composable
private fun rememberStreamingMarkdown(markdown: String): String {
    var lastNonBlankMarkdown by remember { mutableStateOf(markdown.takeIf { it.isNotBlank() }.orEmpty()) }
    var renderedMarkdown by remember { mutableStateOf(lastNonBlankMarkdown) }
    var lastRenderTimeMillis by remember { mutableStateOf(0L) }

    LaunchedEffect(markdown) {
        if (markdown.isNotBlank()) {
            lastNonBlankMarkdown = markdown
            val now = System.currentTimeMillis()
            val elapsed = now - lastRenderTimeMillis
            if (renderedMarkdown.isBlank() || elapsed >= STREAMING_MARKDOWN_FRAME_MS) {
                renderedMarkdown = markdown
                lastRenderTimeMillis = now
            } else {
                delay(STREAMING_MARKDOWN_FRAME_MS - elapsed)
                renderedMarkdown = lastNonBlankMarkdown
                lastRenderTimeMillis = System.currentTimeMillis()
            }
        } else if (lastNonBlankMarkdown.isNotBlank()) {
            renderedMarkdown = lastNonBlankMarkdown
        }
    }

    return renderedMarkdown.ifBlank { markdown }
}

private const val STREAMING_MARKDOWN_FRAME_MS = 32L

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InlineMarkdownWithLatex(
    segments: List<MarkdownInlineSegment>,
    latexConfig: LatexConfig,
    highlightKeyword: String,
    enableTextSelection: Boolean,
    onLinkClicked: (String) -> Unit
) {
    val lines = remember(segments) { splitInlineSegmentsByLine(segments) }
    val maybeSelection: @Composable (@Composable () -> Unit) -> Unit = { body ->
        if (enableTextSelection) {
            SelectionContainer { body() }
        } else {
            body()
        }
    }
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        lines.forEach { line ->
            if (line.isEmpty()) {
                Spacer(modifier = Modifier.height(20.dp))
            } else {
                FlowRow(
                    modifier = Modifier.fillMaxWidth()
                ) {
                    line.forEach { segment ->
                        when (segment) {
                            is MarkdownInlineSegment.Markdown -> {
                                if (segment.content.isNotEmpty()) {
                                    val highlighted = segment.content
                                    maybeSelection {
                                        MikepenzMarkdownText(
                                            markdown = highlighted,
                                            baseColor = LocalMarkdownBodyColor.current,
                                            onLinkClicked = onLinkClicked,
                                            persistRenderState = true,
                                            modifier = Modifier.wrapContentWidth()
                                        )
                                    }
                                }
                            }

                            is MarkdownInlineSegment.LatexInline -> {
                                LatexInlineText(
                                    latex = segment.content,
                                    latexConfig = latexConfig
                                )
                            }

                            is MarkdownInlineSegment.LatexBlock -> Unit
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun rememberPersistentMarkdownState(
    content: String,
    flavour: GFMFlavourDescriptor,
    parser: MarkdownParser,
    referenceLinkHandler: ReferenceLinkHandler
): MarkdownState {
    val cachedState = remember(content) {
        MarkdownRendererCache.getMarkdownState(
            content = content,
            flavour = flavour,
            parser = parser,
            referenceLinkHandler = referenceLinkHandler
        )
    }
    if (cachedState != null) {
        return cachedState
    }

    val state = rememberMarkdownState(
        content = content,
        lookupLinks = true,
        retainState = true,
        flavour = flavour,
        parser = parser,
        referenceLinkHandler = referenceLinkHandler,
        immediate = true
    )
    MarkdownRendererCache.putMarkdownState(content, state)
    return state
}

@Composable
private fun LatexInlineText(
    latex: String,
    latexConfig: LatexConfig
) {
    val density = LocalDensity.current
    val measurer = rememberLatexMeasurer(latexConfig)
    val dimensions = remember(latex, latexConfig) {
        runCatching { measurer.measure(latex, latexConfig) }.getOrNull()
    }

    if (dimensions == null) {
        Latex(
            latex = latex,
            config = latexConfig
        )
        return
    }

    val inlineContentId = remember(latex) { "latex_inline_$latex" }
    val annotated = remember(inlineContentId) {
        buildAnnotatedString {
            appendInlineContent(inlineContentId, "[latex]")
        }
    }
    val inlineContent = remember(inlineContentId, dimensions, latex, latexConfig, density) {
        mapOf(
            inlineContentId to InlineTextContent(
                Placeholder(
                    width = with(density) { dimensions.widthPx.toDp().toSp() },
                    height = with(density) { dimensions.heightPx.toDp().toSp() },
                    placeholderVerticalAlign = PlaceholderVerticalAlign.TextCenter
                )
            ) {
                Latex(
                    latex = latex,
                    config = latexConfig
                )
            }
        )
    }

    BasicText(
        text = annotated,
        inlineContent = inlineContent
    )
}

private val markdownBodyLineHeight = 24.sp

@Composable
private fun MarkdownTaskIcon(checked: Boolean) {
    val fontSize = MaterialTheme.typography.bodyMedium.fontSize
    val density = LocalDensity.current
    // Material checkbox glyphs occupy 18 of the 24 viewport units.
    val iconSize = with(density) { fontSize.toDp() * (24f / 18f) }
    val lineHeight = with(density) { markdownBodyLineHeight.toDp() }
    Box(Modifier.height(lineHeight.coerceAtLeast(iconSize)), contentAlignment = Alignment.Center) {
        Icon(
            imageVector = if (checked) Icons.Filled.CheckBox else Icons.Filled.CheckBoxOutlineBlank,
            contentDescription = if (checked) "已完成" else "未完成",
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(iconSize)
        )
    }
}

@Composable
private fun MarkdownInlineImage(
    url: String,
    alt: String?,
    imageReferer: String?,
    onClick: (String) -> Unit
) {
    val context = LocalContext.current
    val maxImageHeight = (LocalConfiguration.current.screenHeightDp.dp * 0.72f).coerceAtLeast(320.dp)
    val cleanUrl = remember(url) {
        url.trim().removeSurrounding("<", ">").trim()
    }

    AsyncImage(
        model = ImageRequest.Builder(context)
            .data(cleanUrl)
            .apply {
                // 筛选图片链接：只有当URL属于云湖相关域名（jwznb.com）时才添加云湖的 Referer 头，
                // 避免对第三方图床/外部CDN乱加 Referer 导致403防盗链错误
                val isYunhuImage = cleanUrl.contains("jwznb.com", ignoreCase = true) ||
                                   cleanUrl.contains("chat-img.jwznb.com", ignoreCase = true) ||
                                   cleanUrl.contains("myapp.jwznb.com", ignoreCase = true)
                if (isYunhuImage) {
                    val referer = imageReferer?.takeIf { it.isNotBlank() } ?: "https://myapp.jwznb.com"
                    setHeader("Referer", referer)
                }
                setHeader("User-Agent", "Mozilla/5.0 (Linux; Android 10; Mobile) AppleWebKit/537.36")
                crossfade(true)
            }
            .build(),
        contentDescription = alt ?: "Markdown图片",
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = maxImageHeight)
            .clip(RoundedCornerShape(12.dp))
            .clickable { onClick(cleanUrl) },
        contentScale = ContentScale.Fit
    )
}

/**
 * 代码块组件，带复制按钮
 */
@Composable
private fun CodeBlockComponent(
    code: String,
    language: String?,
    enableTextSelection: Boolean
) {
    val context = LocalContext.current
    val scrollState = rememberScrollState()
    var copied by remember(code) { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) { delay(1800); copied = false }
    }
    val codeOptions = remember(language) { parseMarkdownCodeOptions(language) }
    val codeLines = remember(code) { markdownCodeLines(code) }
    val darkCodeTheme = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val syntaxCode = remember(codeLines, codeOptions.language, darkCodeTheme) {
        highlightMarkdownCode(codeLines.joinToString("\n") { it.text }, codeOptions.language, darkCodeTheme)
    }
    val hasHorizontalOverflow by remember(scrollState) { computedStateOf { scrollState.maxValue > 0 } }
    var expanded by remember(code, language) { mutableStateOf(false) }
    val visibleLines = if (!expanded && codeOptions.collapsedLines != null) codeLines.take(codeOptions.collapsedLines) else codeLines
    val languageLabel = codeOptions.title ?: codeOptions.language ?: "代码"
    val lineCount = remember(code) { if (code.isEmpty()) 0 else code.count { it == '\n' } + 1 }
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f), shape)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .padding(start = 16.dp, end = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = languageLabel,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.labelMedium,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
            )
            Text(
                text = "${lineCount} 行",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
            )
            androidx.compose.material3.TextButton(
                onClick = {
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clipboard.setPrimaryClip(ClipData.newPlainText("code", code))
                    copied = true
                }
            ) {
                Icon(
                    imageVector = if (copied) Icons.Default.Check else Icons.Default.ContentCopy,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(if (copied) "已复制" else "复制", style = MaterialTheme.typography.labelMedium)
            }
        }
        androidx.compose.material3.HorizontalDivider(
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
        )
        val lineHighlightColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f)
        val errorColor = MaterialTheme.colorScheme.errorContainer
        val textColor = MaterialTheme.colorScheme.onSurface
        val annotatedCode = remember(visibleLines, codeLines, syntaxCode, codeOptions, lineHighlightColor, errorColor, textColor) {
            androidx.compose.ui.text.buildAnnotatedString {
                val focus = codeLines.any { "focus" in it.notation }
                var sourceOffset = 0
                visibleLines.forEachIndexed { index, line ->
                    if (index > 0) append('\n')
                    val start = length
                    if (codeOptions.lineNumbers) append("${index + codeOptions.lineStart}  ")
                    append(syntaxCode.subSequence(sourceOffset, sourceOffset + line.text.length))
                    sourceOffset += line.text.length + 1
                    val background = when {
                        "error" in line.notation || "--" in line.notation -> errorColor
                        "warning" in line.notation -> Color(0xFFFFE0A0)
                        "++" in line.notation -> Color(0xFFB9E8C4)
                        "highlight" in line.notation || codeOptions.highlights(index + 1) -> lineHighlightColor
                        else -> Color.Unspecified
                    }
                    if (length > start) addStyle(SpanStyle(
                        background = background,
                        color = if (focus && "focus" !in line.notation) textColor.copy(alpha = 0.4f) else Color.Unspecified
                    ), start, length)
                }
            }
        }
        val codeText: @Composable () -> Unit = {
            val searchBinding = rememberRenderedTextSearchBinding()
            Text(
                text = highlightRenderedText(
                    annotatedCode,
                    LocalMarkdownSearchQuery.current,
                    MaterialTheme.colorScheme.tertiaryContainer
                ),
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.sp,
                    lineHeight = 21.sp,
                    letterSpacing = 0.sp
                ),
                color = MaterialTheme.colorScheme.onSurface,
                softWrap = false,
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(scrollState)
                    .padding(16.dp)
                    .then(searchBinding.modifier),
                onTextLayout = searchBinding.onTextLayout
            )
        }
        if (enableTextSelection) SelectionContainer { codeText() } else codeText()
        if (codeOptions.collapsedLines != null && codeLines.size > codeOptions.collapsedLines) {
            androidx.compose.material3.TextButton(onClick = { expanded = !expanded }) {
                Text(if (expanded) "收起代码" else "展开全部 ${codeLines.size} 行")
            }
        }
        if (hasHorizontalOverflow) {
            // Position indicator remains outside the selectable code and never enters copied text.
            androidx.compose.foundation.Canvas(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(3.dp)
            ) {
                val viewport = size.width
                val scrollRange = scrollState.maxValue
                if (viewport <= 0f || scrollRange <= 0) return@Canvas
                val total = viewport + scrollRange
                val thumbWidth = (viewport * viewport / total).coerceIn(12.dp.toPx().coerceAtMost(viewport), viewport)
                val left = (viewport - thumbWidth) * scrollState.value.coerceIn(0, scrollRange) / scrollRange
                drawRoundRect(
                    color = Color.Gray.copy(alpha = 0.35f),
                    topLeft = androidx.compose.ui.geometry.Offset(left, 0f),
                    size = androidx.compose.ui.geometry.Size(thumbWidth, size.height),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2)
                )
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

private sealed interface MarkdownSegment {
    data class Hint(val hint: MarkdownHint) : MarkdownSegment
    data class Tabs(val group: MarkdownTabs) : MarkdownSegment
    data class Quote(val body: String) : MarkdownSegment
    data class PlainText(val content: String) : MarkdownSegment
    data class Text(val content: String) : MarkdownSegment
    data class Image(val url: String, val alt: String?, val link: String? = null) : MarkdownSegment
    data class Html(val content: String) : MarkdownSegment
    data class CodeBlock(val code: String, val language: String?) : MarkdownSegment
    data class Details(
        val summary: String,
        val content: String,
        val initiallyExpanded: Boolean = false
    ) : MarkdownSegment
}

private sealed interface MarkdownInlineSegment {
    data class Markdown(val content: String) : MarkdownInlineSegment
    data class LatexInline(val content: String) : MarkdownInlineSegment
    data class LatexBlock(val content: String) : MarkdownInlineSegment
}

private object MarkdownRendererCache {
    private const val SEGMENT_CACHE_SIZE = 256
    private const val NORMALIZED_MARKDOWN_CACHE_SIZE = 256
    private const val TASK_RUN_CACHE_SIZE = 512
    private const val DETAILS_STATE_CACHE_SIZE = 256
    private const val LATEX_SEGMENT_CACHE_SIZE = 1024
    private const val MARKDOWN_STATE_CACHE_SIZE = 128
    private const val MARKDOWN_RENDER_BLOCK_CACHE_SIZE = 256

    private val mdxMarkdownCache = createLruCache<String, String>(64)
    private val normalizedMarkdownCache = createLruCache<String, String>(NORMALIZED_MARKDOWN_CACHE_SIZE)
    private val segmentCache = createLruCache<String, List<MarkdownSegment>>(SEGMENT_CACHE_SIZE)
    private val taskRunsCache = createLruCache<String, List<TaskRun>>(TASK_RUN_CACHE_SIZE)
    private val detailsExpandedCache = createLruCache<String, Boolean>(DETAILS_STATE_CACHE_SIZE)
    private val latexSegmentsCache = createLruCache<String, List<MarkdownInlineSegment>>(LATEX_SEGMENT_CACHE_SIZE)
    private val markdownStateCache = createLruCache<String, MarkdownState>(MARKDOWN_STATE_CACHE_SIZE)
    private val markdownRenderBlockCache = createLruCache<String, List<String>>(MARKDOWN_RENDER_BLOCK_CACHE_SIZE)

    fun getMdxMarkdown(markdown: String): String = mdxMarkdownCache.cached(markdown) {
        normalizeMdx(markdown)
    }

    fun getNormalizedMarkdown(markdown: String): String = normalizedMarkdownCache.cached(markdown) {
        normalizeOutsideCodeFences(markdown) { text ->
            processTaskLists(normalizeLoosePipeTables(normalizeHeadingSpacing(text)))
        }
    }

    fun getSegments(markdown: String): List<MarkdownSegment> = segmentCache.cached(markdown) {
        parseMarkdownSegments(markdown)
    }

    fun getTaskRuns(content: String): List<TaskRun> = taskRunsCache.cached(content) {
        splitTaskRuns(content)
    }

    fun getMarkdownRenderBlocks(content: String): List<String> = markdownRenderBlockCache.cached(content) {
        splitLinkHeavyMarkdownBlocks(content)
    }

    fun warmMarkdownRenderCaches(content: String) {
        getLatexSegments(content)
    }

    fun shouldDisableSelectionForPerformance(content: String): Boolean {
        return isLinkHeavyMarkdown(content)
    }


    fun getLatexSegments(content: String): List<MarkdownInlineSegment> = latexSegmentsCache.cached(content) {
        splitLatexSegments(content)
    }

    fun getMarkdownState(
        content: String,
        flavour: GFMFlavourDescriptor,
        parser: MarkdownParser,
        referenceLinkHandler: ReferenceLinkHandler
    ): MarkdownState? = synchronized(markdownStateCache) {
        markdownStateCache[content]
    }

    fun putMarkdownState(content: String, state: MarkdownState) {
        synchronized(markdownStateCache) {
            markdownStateCache[content] = state
        }
    }

    fun getDetailsExpanded(key: String, default: Boolean = false): Boolean = synchronized(detailsExpandedCache) {
        detailsExpandedCache[key] ?: default
    }

    fun setDetailsExpanded(key: String, expanded: Boolean) {
        synchronized(detailsExpandedCache) {
            detailsExpandedCache[key] = expanded
        }
    }

}

private class PersistentReferenceLinkHandler : ReferenceLinkHandler {
    private val links = Collections.synchronizedMap(mutableMapOf<String, String>())

    override fun store(label: String, destination: String?) {
        if (destination == null) {
            links.remove(label)
        } else {
            links[label] = destination
        }
    }

    override fun find(label: String): String {
        return links[label].orEmpty()
    }
}

private fun <K, V> createLruCache(maxSize: Int): MutableMap<K, V> =
    Collections.synchronizedMap(
        object : LinkedHashMap<K, V>(maxSize, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, V>?): Boolean {
                return size > maxSize
            }
        }
    )

private inline fun <K, V> MutableMap<K, V>.cached(key: K, valueProvider: () -> V): V {
    synchronized(this) {
        if (containsKey(key)) {
            @Suppress("UNCHECKED_CAST")
            return this[key] as V
        }
    }
    val computed = valueProvider()
    synchronized(this) {
        if (containsKey(key)) {
            @Suppress("UNCHECKED_CAST")
            return this[key] as V
        }
        this[key] = computed
    }
    return computed
}

private data class MarkdownFence(val marker: Char, val length: Int, val info: String) {
    fun closes(line: String): Boolean {
        val trimmed = line.trimStart(' ')
        if (line.length - trimmed.length > 3) return false
        val count = trimmed.takeWhile { it == marker }.length
        return count >= length && trimmed.substring(count).isBlank()
    }
}

private fun markdownFence(line: String): MarkdownFence? {
    val trimmed = line.trimStart(' ')
    if (line.length - trimmed.length > 3) return null
    val marker = trimmed.firstOrNull()?.takeIf { it == '`' || it == '~' } ?: return null
    val length = trimmed.takeWhile { it == marker }.length
    if (length < 3) return null
    val info = trimmed.substring(length).trim()
    if (marker == '`' && '`' in info) return null
    return MarkdownFence(marker, length, info)
}

private fun normalizeOutsideCodeFences(markdown: String, transform: (String) -> String): String {
    val output = mutableListOf<String>()
    val prose = mutableListOf<String>()
    var fence: MarkdownFence? = null
    fun flush() {
        if (prose.isNotEmpty()) {
            output += transform(prose.joinToString("\n"))
            prose.clear()
        }
    }
    markdown.split('\n').forEach { line ->
        val active = fence
        if (active != null) {
            output += line
            if (active.closes(line)) fence = null
        } else {
            val opening = markdownFence(line)
            if (opening == null) prose += line else {
                flush()
                output += line
                fence = opening
            }
        }
    }
    flush()
    return output.joinToString("\n")
}

private fun parseMarkdownSegments(markdown: String): List<MarkdownSegment> {
    val segments = mutableListOf<MarkdownSegment>()
    val lines = markdown.lines()
    val lineStarts = IntArray(lines.size)
    var sourceOffset = 0
    lines.forEachIndexed { index, line ->
        lineStarts[index] = sourceOffset
        sourceOffset += line.length
        if (sourceOffset < markdown.length) {
            sourceOffset += if (markdown.startsWith("\r\n", sourceOffset)) 2 else 1
        }
    }
    var i = 0
    
    while (i < lines.size) {
        val hint = parseMarkdownHint(lines, i)
        if (hint != null) {
            segments += if (hint.kind == "details") {
                MarkdownSegment.Details(hint.title, hint.content)
            } else MarkdownSegment.Hint(hint)
            i = hint.nextLine
            continue
        }
        val details = if (isMarkdownDetailsOpeningLine(lines[i])) {
            parseMarkdownDetailsBlockAt(markdown, lineStarts[i], lineStarts[i] + lines[i].length)
        } else null
        if (details != null) {
            segments += MarkdownSegment.Details(
                summary = details.summaryMarkdown,
                content = details.contentMarkdown,
                initiallyExpanded = details.initiallyExpanded
            )
            var afterBlockLine = i
            while (afterBlockLine < lines.size && lineStarts[afterBlockLine] < details.endExclusive) {
                afterBlockLine++
            }
            val closingLineIndex = (afterBlockLine - 1).coerceAtLeast(i)
            val closingLineStart = lineStarts[closingLineIndex]
            val closingLineEnd = markdown.indexOf('\n', closingLineStart).let { if (it < 0) markdown.length else it }
            val suffixStart = details.endExclusive.coerceAtLeast(closingLineStart)
            if (suffixStart < closingLineEnd) {
                val suffix = markdown.substring(suffixStart, closingLineEnd)
                if (suffix.isNotBlank()) extractMarkdownEmbeds(suffix, segments)
            }
            i = afterBlockLine
            continue
        }
        val tabs = parseMarkdownTabs(lines, i)
        if (tabs != null) {
            segments += MarkdownSegment.Tabs(tabs)
            i = tabs.nextLine
            continue
        }
        val fence = markdownFence(lines[i])
        if (fence != null) {
            val language = fence.info.ifBlank { null }
            i++ // 跳过开始标记
            
            // 找到代码块的结束
            val codeLines = mutableListOf<String>()
            while (i < lines.size && !fence.closes(lines[i])) {
                codeLines.add(lines[i])
                i++
            }
            
            if (i < lines.size) {
                i++ // 跳过结束标记
            }
            
            val code = codeLines.joinToString("\n")
            segments += MarkdownSegment.CodeBlock(code, language)
        } else {
            val contentStart = i++
            while (i < lines.size &&
                   parseMarkdownHint(lines, i) == null &&
                   parseMarkdownTabs(lines, i) == null &&
                   !isMarkdownDetailsOpeningLine(lines[i]) &&
                   markdownFence(lines[i]) == null) {
                i++
            }
            
            val content = lines.subList(contentStart, i).joinToString("\n")
            if (content.isNotBlank()) {
                var cursor = 0
                for (range in embeddedHtmlRanges(content)) {
                    if (cursor < range.first) extractMarkdownEmbeds(content.substring(cursor, range.first), segments)
                    segments += MarkdownSegment.Html(content.substring(range))
                    cursor = range.last + 1
                }
                if (cursor < content.length) extractMarkdownEmbeds(content.substring(cursor), segments)
            }
        }
    }
    
    if (segments.isEmpty()) {
        segments += MarkdownSegment.Text(normalizeMarkdownSoftLineBreaks(markdown))
    }
    
    return segments
}

@Composable
private fun MarkdownDetailsBlock(
    summary: String,
    contentMarkdown: String,
    initiallyExpanded: Boolean,
    textColor: Color,
    enableHtmlRendering: Boolean,
    imageReferer: String?,
    onImageClick: ((String) -> Unit)?,
    highlightKeyword: String,
    persistRenderState: Boolean,
    onSummaryLinkClicked: (String) -> Unit
) {
    val detailsCacheKey = remember(summary, contentMarkdown, initiallyExpanded) {
        summary + "\u0000" + contentMarkdown + "\u0000" + initiallyExpanded
    }
    var expanded by remember(detailsCacheKey) {
        mutableStateOf(MarkdownRendererCache.getDetailsExpanded(detailsCacheKey, initiallyExpanded))
    }
    val depth = LocalMarkdownDetailsDepth.current
    val colors = MaterialTheme.colorScheme
    val cardShape = RoundedCornerShape((16 - depth * 2).coerceAtLeast(10).dp)
    val summaryMarkdown = remember(summary) { normalizeMarkdownDetailsSummary(summary) }

    val arrowRotation by animateFloatAsState(
        targetValue = if (expanded) 0f else -90f,
        animationSpec = tween(220), label = "detailsArrow"
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(if (depth % 2 == 0) colors.surfaceContainerLow else colors.surfaceContainer)
            .border(1.dp, colors.outlineVariant.copy(alpha = 0.62f), cardShape)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth()
                .heightIn(min = 56.dp)
                .semantics { stateDescription = if (expanded) "已展开" else "已收起" }
                .clickable(role = Role.Button) {
                    expanded = !expanded
                    MarkdownRendererCache.setDetailsExpanded(detailsCacheKey, expanded)
                }
                .background(colors.primary.copy(alpha = if (expanded) 0.075f else 0.035f))
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier.size(32.dp).clip(CircleShape)
                    .background(colors.primary.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.KeyboardArrowDown,
                    contentDescription = null,
                    tint = colors.primary,
                    modifier = Modifier.size(21.dp).rotate(arrowRotation)
                )
            }
            Box(
                modifier = Modifier.weight(1f).heightIn(min = 24.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                if (summaryMarkdown.isBlank()) {
                    Text(
                        text = "详情",
                        color = textColor,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                } else {
                    MikepenzMarkdownText(
                        markdown = summaryMarkdown,
                        baseColor = textColor,
                        onLinkClicked = onSummaryLinkClicked,
                        persistRenderState = persistRenderState,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        CapturedAnimatedVisibility(
            visible = expanded && contentMarkdown.isNotBlank(),
            enter = expandVertically(animationSpec = tween(220), expandFrom = Alignment.Top) + fadeIn(tween(160)),
            exit = shrinkVertically(animationSpec = tween(200), shrinkTowards = Alignment.Top) + fadeOut(tween(120))
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier.fillMaxWidth().height(1.dp)
                        .background(colors.outlineVariant.copy(alpha = 0.48f))
                )
                Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp)) {
                    CompositionLocalProvider(LocalMarkdownDetailsDepth provides depth + 1) {
                        MarkdownContent(
                            markdown = contentMarkdown,
                            enableHtmlRendering = enableHtmlRendering,
                            // The outer document has already applied (or disabled) MDX conversion.
                            enableMdx = false,
                            enableVuePress = false,
                            enableEmojiShortcodes = false,
                            modifier = Modifier.fillMaxWidth(),
                            textColor = textColor,
                            backgroundColor = Color.Transparent,
                            imageReferer = imageReferer,
                            onImageClick = onImageClick,
                            highlightKeyword = highlightKeyword,
                            persistRenderState = persistRenderState
                        )
                    }
                }
            }
        }
    }
}



/**
 * 先提取完整的富内容引用，引用内部再单独处理图片和待办。
 */
private fun extractMarkdownEmbeds(content: String, segments: MutableList<MarkdownSegment>) {
    var lastIndex = 0
    for (embed in markdownEmbeds(content)) {
        if (embed.start < lastIndex) continue
        val before = content.substring(lastIndex, embed.start)
        if (before.isNotBlank()) segments += MarkdownSegment.Text(normalizeMarkdownSoftLineBreaks(before))
        segments += when (embed) {
            is MarkdownEmbed.Image -> MarkdownSegment.Image(embed.url, embed.alt, embed.link)
            is MarkdownEmbed.Quote -> MarkdownSegment.Quote(embed.body)
        }
        lastIndex = embed.end
    }
    val tail = content.substring(lastIndex)
    if (tail.isNotBlank()) segments += MarkdownSegment.Text(normalizeMarkdownSoftLineBreaks(tail))
}

private val latexBlockRegex = Regex("(?s)(^|\\n)\\$\\$(.+?)\\$\\$(?=\\n|$)")
private val latexInlineRegex = Regex("(?<!\\\\)\\$(.+?)(?<!\\\\)\\$")

/**
 * 处理文本换行，支持宽容换行
 * 将单个换行符转换为 Markdown 硬换行（行尾加两个空格）
 * 这样即使不按照严格的 Markdown 格式（双换行或行尾两空格），也能正确显示换行
 */
internal fun normalizeMarkdownSoftLineBreaks(text: String): String {
    val lines = text.lines()
    if (lines.size < 2) return text
    val result = ArrayList<String>(lines.size)
    var fenceChar: Char? = null
    var fenceLength = 0
    val heading = Regex("^ {0,3}#{1,6}(?:[ \\t]+|$).*")
    val listItem = Regex("^ {0,3}(?:[-+*][ \\t]+|[0-9]{1,9}[.)][ \\t]+).*")
    val quote = Regex("^ {0,3}>.*")
    val setextOrRule = Regex("^ {0,3}(?:=+|-{3,})[ \t]*$")
    val fenceOpening = Regex("^ {0,3}(`{3,}|~{3,}).*")
    val fenceClosing = Regex("^ {0,3}(`{3,}|~{3,})[ \\t]*$")

    fun isBlockLine(line: String): Boolean =
        heading.matches(line) || listItem.matches(line) || quote.matches(line) ||
            setextOrRule.matches(line) || line.trimStart().startsWith("|")

    for (index in lines.indices) {
        val line = lines[index]
        val opening = fenceOpening.matchEntire(line)?.groupValues?.get(1)
        if (fenceChar != null) {
            result += line
            val closing = fenceClosing.matchEntire(line)?.groupValues?.get(1)
            if (closing != null && closing.first() == fenceChar && closing.length >= fenceLength) {
                fenceChar = null
                fenceLength = 0
            }
            continue
        }
        if (opening != null) {
            result += line
            fenceChar = opening.first()
            fenceLength = opening.length
            continue
        }

        val next = lines.getOrNull(index + 1)
        val alreadyHardBreak = line.trimEnd().endsWith("  ") || line.trimEnd().endsWith('\\')
        val appendHardBreak = line.isNotBlank() && next?.isNotBlank() == true &&
            !isBlockLine(line) && !isBlockLine(next) && !alreadyHardBreak
        result += if (appendHardBreak) "$line  " else line
    }
    return result.joinToString("\n")
}
private fun splitInlineSegmentsByLine(
    segments: List<MarkdownInlineSegment>
): List<List<MarkdownInlineSegment>> {
    if (segments.isEmpty()) return emptyList()

    val lines = mutableListOf<MutableList<MarkdownInlineSegment>>()
    var currentLine = mutableListOf<MarkdownInlineSegment>()

    fun flushLine() {
        lines += currentLine
        currentLine = mutableListOf()
    }

    segments.forEach { segment ->
        when (segment) {
            is MarkdownInlineSegment.Markdown -> {
                val parts = segment.content.split('\n')
                parts.forEachIndexed { index, part ->
                    val normalizedPart = part.removeSuffix("  ")
                    if (normalizedPart.isNotEmpty()) {
                        currentLine += MarkdownInlineSegment.Markdown(normalizedPart)
                    }
                    if (index != parts.lastIndex) {
                        flushLine()
                    }
                }
            }

            is MarkdownInlineSegment.LatexInline -> {
                currentLine += segment
            }

            is MarkdownInlineSegment.LatexBlock -> {
                currentLine += segment
            }
        }
    }

    lines += currentLine
    return lines
}

private fun splitLatexSegments(content: String): List<MarkdownInlineSegment> {
    if (!content.contains('$')) {
        return listOf(MarkdownInlineSegment.Markdown(content))
    }

    val segments = mutableListOf<MarkdownInlineSegment>()
    var currentIndex = 0

    latexBlockRegex.findAll(content).forEach { match ->
        val fullRange = match.range
        val blockPrefixLength = match.groups[1]?.value?.length ?: 0
        val contentStart = fullRange.first + blockPrefixLength

        if (contentStart > currentIndex) {
            val before = content.substring(currentIndex, contentStart)
            appendInlineLatexSegments(before, segments)
        }

        val latex = match.groups[2]?.value?.trim().orEmpty()
        if (latex.isNotBlank()) {
            segments += MarkdownInlineSegment.LatexBlock(latex)
        }

        currentIndex = fullRange.last + 1
    }

    if (currentIndex < content.length) {
        appendInlineLatexSegments(content.substring(currentIndex), segments)
    }

    if (segments.isEmpty()) {
        return listOf(MarkdownInlineSegment.Markdown(content))
    }

    return segments
}

private fun appendInlineLatexSegments(
    content: String,
    segments: MutableList<MarkdownInlineSegment>
) {
    if (content.isEmpty()) return
    if (!content.contains('$')) {
        segments += MarkdownInlineSegment.Markdown(content)
        return
    }

    var currentIndex = 0
    latexInlineRegex.findAll(content).forEach { match ->
        val range = match.range
        if (range.first > currentIndex) {
            val before = content.substring(currentIndex, range.first)
            if (before.isNotEmpty()) {
                segments += MarkdownInlineSegment.Markdown(before)
            }
        }

        val latex = match.groups[1]?.value?.trim().orEmpty()
        if (latex.isNotBlank()) {
            segments += MarkdownInlineSegment.LatexInline(latex)
        } else {
            segments += MarkdownInlineSegment.Markdown(match.value)
        }

        currentIndex = range.last + 1
    }

    if (currentIndex < content.length) {
        val trailing = content.substring(currentIndex)
        if (trailing.isNotEmpty()) {
            segments += MarkdownInlineSegment.Markdown(trailing)
        }
    }

    if (segments.isEmpty()) {
        segments += MarkdownInlineSegment.Markdown(content)
    }
}

/**
 * 处理任务列表语法
 * 将 - [x] 转换为 ☑ (已完成)
 * 将 - [ ] 转换为 ☐ (未完成)
 */
private fun processTaskLists(markdown: String): String {
    return markdown.lines().joinToString("\n") { line ->
        val trimmed = line.trimStart()
        when {
            // 已完成的任务 - [x] 或 - [X]
            trimmed.startsWith("- [x]") || trimmed.startsWith("- [X]") -> {
                val indent = line.takeWhile { it.isWhitespace() }
                val content = trimmed.substring(5).trim()
                "$indent☑ $content"
            }
            // 未完成的任务 - [ ]
            trimmed.startsWith("- [ ]") -> {
                val indent = line.takeWhile { it.isWhitespace() }
                val content = trimmed.substring(5).trim()
                "$indent☐ $content"
            }
            else -> line
        }
    }
}

private fun normalizeHeadingSpacing(markdown: String): String {
    val lines = markdown.lines()
    if (lines.isEmpty()) return markdown
    val output = mutableListOf<String>()
    var inFence = false
    val headingRegex = Regex("^\\s{0,3}#{1,6}[ \\t]+.+$")

    for (index in lines.indices) {
        val line = lines[index]
        val trimmed = line.trimStart()

        if (trimmed.startsWith("```")) {
            inFence = !inFence
            output += line
            continue
        }

        if (!inFence && headingRegex.matches(line)) {
            if (output.isNotEmpty() && output.last().isNotBlank()) {
                output += ""
            }
            output += line
            val next = lines.getOrNull(index + 1).orEmpty()
            if (next.isNotBlank()) {
                output += ""
            }
        } else {
            output += line
        }
    }

    return output.joinToString("\n")
}

private fun normalizeSingleTildeStrikethrough(markdown: String): String {
    if (!markdown.contains('~')) return markdown

    val output = StringBuilder(markdown.length)
    var inFence = false

    markdown.lineSequence().forEachIndexed { index, line ->
        if (index > 0) output.append('\n')

        val trimmed = line.trimStart()
        if (trimmed.startsWith("```") || trimmed.startsWith("~~~")) {
            output.append(line)
            inFence = !inFence
            return@forEachIndexed
        }

        output.append(
            if (inFence) {
                line
            } else {
                normalizeSingleTildeInLine(line)
            }
        )
    }

    return output.toString()
}

private fun normalizeSingleTildeInLine(line: String): String {
    if (!line.contains('~')) return line

    val output = StringBuilder(line.length)
    var index = 0
    var inInlineCode = false

    while (index < line.length) {
        val current = line[index]
        if (current == '`') {
            output.append(current)
            inInlineCode = !inInlineCode
            index++
            continue
        }

        if (!inInlineCode && current == '~' && isSingleTildeDelimiter(line, index)) {
            val closeIndex = findSingleTildeClose(line, index + 1)
            if (closeIndex != -1) {
                output.append("~~")
                output.append(line.substring(index + 1, closeIndex))
                output.append("~~")
                index = closeIndex + 1
                continue
            }
        }

        output.append(current)
        index++
    }

    return output.toString()
}

private fun findSingleTildeClose(line: String, startIndex: Int): Int {
    var index = startIndex
    var inInlineCode = false

    while (index < line.length) {
        val current = line[index]
        if (current == '`') {
            inInlineCode = !inInlineCode
            index++
            continue
        }

        if (!inInlineCode && current == '~' && isSingleTildeDelimiter(line, index)) {
            val inner = line.substring(startIndex, index)
            if (inner.isNotBlank()) {
                return index
            }
        }

        index++
    }

    return -1
}

private fun isSingleTildeDelimiter(line: String, index: Int): Boolean {
    if (line.getOrNull(index - 1) == '~' || line.getOrNull(index + 1) == '~') return false
    if (index > 0 && line[index - 1] == '\\') return false
    return true
}

internal fun normalizeLoosePipeTables(markdown: String): String {
    val lines = markdown.lines()
    if (lines.isEmpty()) return markdown

    val output = mutableListOf<String>()
    var i = 0
    var inFence = false

    while (i < lines.size) {
        val line = lines[i]
        val trimmed = line.trim()

        if (trimmed.startsWith("```")) {
            inFence = !inFence
            output += line
            i++
            continue
        }

        if (!inFence && isLoosePipeTableStart(lines, i)) {
            // Consume both mandatory rows even for `--- | ---` without an outer pipe.
            // The body predicate can reject the header; the cursor must always advance.
            val block = mutableListOf(lines[i], lines[i + 1])
            i += 2
            while (i < lines.size && isLoosePipeTableLine(lines[i])) {
                block += lines[i]
                i++
            }
            output += normalizePipeTableBlock(block)
            continue
        }

        output += line
        i++
    }

    return output.joinToString("\n")
}

private fun isLoosePipeTableStart(lines: List<String>, index: Int): Boolean {
    val header = lines.getOrNull(index) ?: return false
    val separator = lines.getOrNull(index + 1) ?: return false
    return '|' in header && '|' in separator && isPipeTableSeparator(separator)
}

private fun isLoosePipeTableLine(line: String): Boolean {
    val trimmed = line.trim()
    if (trimmed.isEmpty()) return false
    if (trimmed.startsWith("***") || trimmed.startsWith("---")) return false
    return trimmed.contains('|') || isPipeTableSeparator(trimmed)
}

private fun isPipeTableSeparator(line: String): Boolean {
    val trimmed = line.trim().trim('|').trim()
    if (trimmed.isEmpty() || !trimmed.contains('-')) return false
    return trimmed.split('|').all { cell ->
        val value = cell.trim()
        value.length >= 3 && value.all { it == '-' || it == ':' }
    }
}

/** Split only unescaped cell boundaries, preserving escaped pipes in image alt text and URLs. */
private fun pipeTableCells(line: String): List<String> {
    val value = line.trim()
    var start = if (value.startsWith('|')) 1 else 0
    var escaped = false
    val cells = mutableListOf<String>()
    for (index in start until value.length) {
        if (!escaped && value[index] == '|') {
            cells += value.substring(start, index).trim()
            start = index + 1
        }
        escaped = !escaped && value[index] == '\\'
    }
    if (start < value.length || cells.isEmpty()) cells += value.substring(start).trim()
    return cells
}

private fun normalizePipeTableBlock(block: List<String>): List<String> {
    if (block.size < 2) return block

    val parsedRows = block.map(::pipeTableCells)
    val columnCount = parsedRows.maxOfOrNull { it.size }?.coerceAtLeast(1) ?: 1

    return parsedRows.mapIndexed { index, cells ->
        val normalizedCells = cells.toMutableList()
        while (normalizedCells.size < columnCount) {
            normalizedCells += ""
        }

        if (index == 1 && isPipeTableSeparator(block[index])) {
            val separatorCells = normalizedCells.map { cell ->
                val trimmed = cell.trim()
                when {
                    trimmed.startsWith(":") && trimmed.endsWith(":") -> ":---:"
                    trimmed.endsWith(":") -> "---:"
                    trimmed.startsWith(":") -> ":---"
                    else -> "---"
                }
            }
            separatorCells.joinToString(prefix = "|", postfix = "|", separator = "|")
        } else {
            normalizedCells.joinToString(prefix = "|", postfix = "|", separator = "|")
        }
    }
}

private val InlineMarkdownLinkRegex = Regex("""\[[^\]]+]\([^)]+\)""")

internal fun splitLinkHeavyMarkdownBlocks(content: String): List<String> {
    val splitLinks = isLinkHeavyMarkdown(content)
    val isolateTables = '$' in content && '|' in content
    if (!splitLinks && !isolateTables) return listOf(content)

    val blocks = mutableListOf<String>()
    val current = mutableListOf<String>()
    var inFence = false

    fun flush() {
        if (current.isNotEmpty()) {
            blocks += current.joinToString("\n").trim('\n')
            current.clear()
        }
    }

    val lines = content.lines()
    var index = 0
    while (index < lines.size) {
        if (!inFence && isolateTables && isLoosePipeTableStart(lines, index)) {
            flush()
            val start = index
            index += 2
            while (index < lines.size && lines[index].startsWith('|')) index++
            blocks += lines.subList(start, index).joinToString("\n")
            continue
        }
        val line = lines[index++]
        val trimmed = line.trim()
        val startsFence = trimmed.startsWith("```")

        if (splitLinks && !inFence && trimmed.isBlank()) {
            flush()
            continue
        }

        if (splitLinks && !inFence && trimmed.startsWith("#") && current.isNotEmpty()) {
            flush()
        }

        current += line

        if (startsFence) {
            inFence = !inFence
        }

        if (splitLinks && !inFence && trimmed.startsWith("#")) {
            flush()
        }
    }

    flush()
    return blocks.ifEmpty { listOf(content) }
}

private fun isLinkHeavyMarkdown(content: String): Boolean {
    var count = 0
    for (match in InlineMarkdownLinkRegex.findAll(content)) {
        count++
        if (count >= LINK_HEAVY_MARKDOWN_THRESHOLD) return true
    }
    return false
}

private const val LINK_HEAVY_MARKDOWN_THRESHOLD = 32

private sealed interface TaskRun {
    data class Markdown(val content: String) : TaskRun
    data class Task(val checked: Boolean, val content: String) : TaskRun
}

private fun splitTaskRuns(content: String): List<TaskRun> {
    val runs = mutableListOf<TaskRun>()
    val markdownBuffer = mutableListOf<String>()

    fun flushMarkdown() {
        if (markdownBuffer.isNotEmpty()) {
            runs += TaskRun.Markdown(markdownBuffer.joinToString("\n"))
            markdownBuffer.clear()
        }
    }

    content.lines().forEach { line ->
        val trimmedStart = line.trimStart()
        when {
            trimmedStart.startsWith("☑ ") -> {
                flushMarkdown()
                runs += TaskRun.Task(
                    checked = true,
                    content = trimmedStart.removePrefix("☑ ").trim()
                )
            }
            trimmedStart.startsWith("☐ ") -> {
                flushMarkdown()
                runs += TaskRun.Task(
                    checked = false,
                    content = trimmedStart.removePrefix("☐ ").trim()
                )
            }
            else -> markdownBuffer += line
        }
    }
    flushMarkdown()
    return runs
}
