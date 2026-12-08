package com.yhchat.canary.ui.webview

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.yhchat.canary.htmltext.javascript.JavaScriptScrollRequest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import com.yhchat.canary.htmltext.javascript.describeJavaScriptFailure
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.TextButton
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import kotlin.math.abs
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.flow.conflate
import com.yhchat.canary.htmltext.javascript.JavaScriptRenderResult
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.yhchat.canary.htmltext.javascript.NativeJavaScriptSession
import com.yhchat.canary.ui.components.htmltext.AdvancedHtmlRenderer
import com.yhchat.canary.ui.components.htmltext.HtmlParseLimits
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jsoup.Jsoup
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL

private const val MAX_TEST_PAGE_BYTES = 1_048_576
private const val MAX_PAGE_REDIRECTS = 5

/** Dedicated, explicit native-renderer route; regular WebView navigation never enters here. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HtmlRendererTestScreen(
    initialInput: String,
    initialInputIsUrl: Boolean,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val density = LocalDensity.current.density
    val pageScrollState = rememberLazyListState()
    var layoutBounds by remember { mutableStateOf<Map<String, List<Double>>>(emptyMap()) }
    var acceptedRevision by remember { mutableStateOf(-1L) }
    var zoom by rememberSaveable { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }
    // Stays set until the NEXT gesture starts, including the last pointer-up:
    // a pinch ending over a link must not dispatch a click.
    var suppressLinkTap by remember { mutableStateOf(false) }
    fun boundPan(value: Offset, scale: Float = zoom): Offset {
        val maxX = viewportSize.width * (scale - 1f).coerceAtLeast(0f) / 2f
        val maxY = viewportSize.height * (scale - 1f).coerceAtLeast(0f) / 2f
        return Offset(value.x.coerceIn(-maxX, maxX), value.y.coerceIn(-maxY, maxY))
    }
    val transformState = rememberTransformableState { zoomChange, panChange, _ ->
        if (zoomChange.isFinite() && zoomChange > 0f) {
            val nextZoom = (zoom * zoomChange).coerceIn(1f, 5f)
            pan = boundPan(pan * (nextZoom / zoom) + panChange, nextZoom)
            zoom = nextZoom
        }
    }
    var reload by remember { mutableIntStateOf(0) }
    var input by remember(initialInput) { mutableStateOf(initialInput) }
    var inputIsUrl by remember(initialInput, initialInputIsUrl) { mutableStateOf(initialInputIsUrl) }
    var navigationDiagnostics by remember { mutableStateOf<List<String>>(emptyList()) }
    fun navigateTo(address: String) {
        inputIsUrl = true
        input = address
    }
    var renderedHtml by remember { mutableStateOf("") }
    var rawSource by remember { mutableStateOf("") }
    var staticParagraphs by remember { mutableStateOf<List<String>>(emptyList()) }
    var showStaticText by remember { mutableStateOf(false) }
    var baseUrl by remember { mutableStateOf<String?>(null) }
    var pageTitle by remember { mutableStateOf("HTML渲染器测试") }
    var isLoading by remember { mutableStateOf(true) }
    var loadingStage by remember { mutableStateOf("正在读取页面") }
    var error by remember { mutableStateOf<String?>(null) }
    var diagnostics by remember { mutableStateOf<List<String>>(emptyList()) }
    var stylesheetDiagnostics by remember { mutableStateOf<List<String>>(emptyList()) }
    var jsSession by remember { mutableStateOf<NativeJavaScriptSession?>(null) }
    var scrollAction by remember {
        mutableStateOf<Triple<NativeJavaScriptSession, Long, JavaScriptScrollRequest>?>(null)
    }
    fun applyResult(session: NativeJavaScriptSession, result: JavaScriptRenderResult) {
        if (jsSession !== session || result.revision <= acceptedRevision) return
        acceptedRevision = result.revision
        if (result.html.isNotBlank()) renderedHtml = result.html
        diagnostics = result.diagnostics
    }
    LaunchedEffect(jsSession) {
        val session = jsSession ?: return@LaunchedEffect
        var actionSequence = 0L
        session.uiActions.collect { action ->
            if (jsSession !== session) return@collect
            action.scrollRequest?.let { scrollAction = Triple(session, ++actionSequence, it) }
            action.externalOpenUrl?.takeIf(::isNativeTestHttpUrl)?.let { address ->
                try {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(address)))
                } catch (failure: Exception) {
                    diagnostics = diagnostics + "无法打开外部链接：${failure.message}"
                }
            }
        }
    }
    LaunchedEffect(jsSession) {
        val session = jsSession ?: return@LaunchedEffect
        session.updates.collect { result -> result?.let { applyResult(session, it) } }
    }
    LaunchedEffect(jsSession) {
        val session = jsSession ?: return@LaunchedEffect
        session.loadingStage.collect { stage ->
            if (jsSession === session) loadingStage = stage
        }
    }
    LaunchedEffect(jsSession, showStaticText, density) {
        val session = jsSession ?: return@LaunchedEffect
        if (showStaticText) return@LaunchedEffect
        snapshotFlow { Triple(viewportSize, pageScrollState.firstVisibleItemScrollOffset, layoutBounds) }
            .conflate().collect { (size, offset, bounds) ->
                if (size.width <= 0 || size.height <= 0) return@collect
                withFrameNanos { }
                applyResult(session, session.updateViewport(
                    size.width.toDouble() / density, size.height.toDouble() / density,
                    0.0, offset.toDouble() / density, bounds
                ))
            }
    }
    LaunchedEffect(jsSession, showStaticText, density) {
        val session = jsSession ?: return@LaunchedEffect
        if (showStaticText) return@LaunchedEffect
        session.animationFrameRequested.collect { requested ->
            if (requested) {
                while (session.animationFrameRequested.value) {
                    snapshotFlow { viewportSize.width > 0 && viewportSize.height > 0 }.first { it }
                    val frameTime = withFrameNanos { it }
                    // Publish available bounds first; empty/hidden documents still receive frames.
                    applyResult(session, session.updateViewport(
                        viewportSize.width.toDouble() / density,
                        viewportSize.height.toDouble() / density,
                        0.0, pageScrollState.firstVisibleItemScrollOffset.toDouble() / density,
                        layoutBounds
                    ))
                    applyResult(session, session.dispatchAnimationFrame(frameTime))
                }
            }
        }
    }
    LaunchedEffect(scrollAction, jsSession, showStaticText) {
        val (session, _, request) = scrollAction ?: return@LaunchedEffect
        if (jsSession !== session || showStaticText) return@LaunchedEffect
        val currentY = pageScrollState.firstVisibleItemScrollOffset.toDouble() / density
        val height = viewportSize.height.toDouble() / density
        val bounds = request.nodeToken?.let { token ->
            withTimeoutOrNull(2_000) { snapshotFlow { layoutBounds[token] }.first { it != null } }
                ?: run {
                    diagnostics = diagnostics + "滚动目标尚无可用布局，未执行脚本滚动"
                    return@LaunchedEffect
                }
        }
        val target = if (bounds != null) {
            val top = bounds[1]
            val bottom = top + bounds[3]
            when (request.block) {
                "center" -> top - (height - bounds[3]) / 2
                "end" -> bottom - height
                "nearest" -> when {
                    top >= currentY && bottom <= currentY + height -> currentY
                    top < currentY && bottom > currentY + height -> currentY
                    bounds[3] <= height -> if (top < currentY) top else bottom - height
                    else -> if (top < currentY) bottom - height else top
                }
                else -> top
            }
        } else request.y ?: currentY
        if (request.x != null && request.x != 0.0) {
            diagnostics = diagnostics + "当前原生页面仅支持纵向脚本滚动"
        }
        val offset = (target * density).coerceIn(0.0, Int.MAX_VALUE.toDouble()).toInt()
        if (request.behavior == "smooth") pageScrollState.animateScrollToItem(0, offset)
        else pageScrollState.scrollToItem(0, offset)
    }
    var showLogs by remember { mutableStateOf(false) }
    val pageLog = remember(navigationDiagnostics, diagnostics, stylesheetDiagnostics, error, isLoading, loadingStage) {
        (navigationDiagnostics + listOfNotNull(
            loadingStage.takeIf { isLoading }?.let { "当前加载阶段：$it" },
            error?.let { "页面加载失败：$it" }
        ) + stylesheetDiagnostics + diagnostics)
            .distinct().joinToString("\n\n")
    }
    fun copyLogs() {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("页面加载日志", pageLog))
    }

    DisposableEffect(jsSession) {
        val ownedSession = jsSession
        onDispose { ownedSession?.close() }
    }

    LaunchedEffect(rawSource, showStaticText) {
        if (!showStaticText) return@LaunchedEffect
        staticParagraphs = withContext(Dispatchers.Default) {
            if (rawSource.isBlank()) emptyList() else {
                val document = Jsoup.parse(rawSource)
                document.select("script, style, template, head").remove()
                document.body().wholeText().lineSequence().map(String::trim)
                    .filter(String::isNotEmpty).flatMap { it.chunked(4_000).asSequence() }.toList()
            }
        }
    }

    LaunchedEffect(input, inputIsUrl, reload) {
        jsSession?.close()
        jsSession = null
        isLoading = true
        loadingStage = if (inputIsUrl) "正在下载 HTML 页面" else "正在读取 HTML 文本"
        renderedHtml = ""
        layoutBounds = emptyMap()
        acceptedRevision = -1L
        pageScrollState.scrollToItem(0)
        rawSource = ""
        staticParagraphs = emptyList()
        showStaticText = false
        zoom = 1f
        pan = Offset.Zero
        baseUrl = null
        error = null
        diagnostics = emptyList()
        stylesheetDiagnostics = emptyList()
        navigationDiagnostics = listOf(if (inputIsUrl) "请求地址：$input" else "输入类型：HTML 文本")
        pageTitle = "HTML渲染器测试"
        var initializingSession: NativeJavaScriptSession? = null
        var initializationFinished = false
        try {
            val loaded = if (inputIsUrl) {
                fetchNativeTestPage(input) { message ->
                    withContext(Dispatchers.Main) { navigationDiagnostics = navigationDiagnostics + message }
                }
            } else {
                LoadedNativePage(input, null, null)
            }
            // Publish the source before entering Rhino. Initialization failures must
            // not discard a successfully downloaded document or its resource base.
            rawSource = loaded.html
            renderedHtml = loaded.html
            baseUrl = loaded.baseUrl
            pageTitle = loaded.title ?: withContext(Dispatchers.Default) {
                Jsoup.parse(loaded.html).title().takeIf { it.isNotBlank() }
            } ?: "HTML渲染器测试"
            val nextSession = NativeJavaScriptSession(loaded.html, loaded.baseUrl)
            initializingSession = nextSession
            // Subscribe while initialize is suspended on downloads or running scripts, so
            // completed snapshots and stage changes reach the UI before the load event.
            jsSession = nextSession
            val result = withContext(Dispatchers.Default) {
                nextSession.initialize(
                    viewportSize.width.toDouble() / density,
                    viewportSize.height.toDouble() / density
                )
            }
            applyResult(nextSession, result)
            initializationFinished = true
            if (result.html.isBlank()) diagnostics = diagnostics +
                "JavaScript 未生成页面内容，保留原始 HTML；可切换到静态正文"
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: LinkageError) {
            diagnostics = listOf(describeJavaScriptFailure("JavaScript 运行时加载失败，已保留静态 HTML", failure)) + diagnostics
        } catch (failure: Exception) {
            if (rawSource.isNotBlank()) {
                diagnostics = listOf(describeJavaScriptFailure("JavaScript 初始化失败，已保留静态 HTML", failure)) + diagnostics
            } else {
                error = failure.message ?: "页面加载失败"
            }
        } finally {
            // Also close a session published just before cancellation, even if Compose
            // never committed the DisposableEffect that would otherwise own its cleanup.
            if (!initializationFinished) {
                initializingSession?.close()
                if (jsSession === initializingSession) jsSession = null
            }
            if (currentCoroutineContext().isActive) isLoading = false
        }
    }

    if (showLogs) {
        AlertDialog(
            onDismissRequest = { showLogs = false },
            title = { Text("JS / CSS 日志") },
            text = {
                Column {
                    SelectionContainer {
                        Text(
                            pageLog.ifBlank { "暂无日志" },
                            modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp)
                                .verticalScroll(rememberScrollState()),
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                    if (rawSource.isNotBlank()) {
                        TextButton(onClick = { showStaticText = !showStaticText; showLogs = false }) {
                            Text(if (showStaticText) "返回 HTML 页面" else "显示静态正文")
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { copyLogs() }, enabled = pageLog.isNotBlank()) { Text("复制") } },
            dismissButton = { TextButton(onClick = { showLogs = false }) { Text("关闭") } }
        )
    }

    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    title = {
                        Column {
                            Text(pageTitle, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            Text(
                                text = baseUrl ?: "原生 HTML / CSS / JavaScript 预览",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                        }
                    },
                    actions = {
                        TextButton(onClick = { showLogs = true }) { Text("日志") }
                        TextButton(onClick = { copyLogs() }, enabled = pageLog.isNotBlank()) { Text("复制") }
                    }
                )
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("双指缩放 · ${(zoom * 100).toInt()}%", style = MaterialTheme.typography.labelMedium)
                    TextButton(onClick = { zoom = 1f; pan = Offset.Zero }) { Text("重置") }
                    TextButton(onClick = { reload++ }, enabled = !isLoading) { Text("重载") }
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding),
            verticalArrangement = Arrangement.Top
        ) {
            if (isLoading) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                Text(
                    text = loadingStage,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 2
                )
            }
            if (error != null) {
                Text(
                    text = "页面加载失败：$error",
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    color = MaterialTheme.colorScheme.error
                )
            } else if (renderedHtml.isBlank() && isLoading) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else if (renderedHtml.isNotBlank()) {
                Box(
                    Modifier.fillMaxWidth().weight(1f).clipToBounds()
                        .onSizeChanged {
                            viewportSize = it
                            pan = boundPan(pan)
                        }
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                                suppressLinkTap = false
                                do {
                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                    if (event.changes.count { it.pressed || it.previousPressed } > 1) {
                                        suppressLinkTap = true
                                    }
                                } while (event.changes.any { it.pressed })
                            }
                        }
                        .transformable(
                            state = transformState,
                            // Leave vertical one-finger drags to LazyColumn even
                            // while zoomed; horizontal drags pan the enlarged view.
                            canPan = { delta -> zoom > 1f && abs(delta.x) > abs(delta.y) }
                        )
                ) {
                    LazyColumn(
                        state = pageScrollState,
                        modifier = Modifier.fillMaxSize().graphicsLayer {
                            scaleX = zoom
                            scaleY = zoom
                            translationX = pan.x
                            translationY = pan.y
                        }
                    ) {
                        if (showStaticText) {
                            if (staticParagraphs.isEmpty()) {
                                item {
                                    Text("源码中没有可显示的静态正文", Modifier.padding(16.dp))
                                }
                            } else {
                                items(staticParagraphs) { paragraph ->
                                    Text(paragraph, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp))
                                }
                            }
                        } else item(key = "native-html-document:$reload:$input") {
                            AdvancedHtmlRenderer(
                                html = renderedHtml,
                                modifier = Modifier.fillMaxWidth(),
                                baseUrl = baseUrl,
                                parseLimits = HtmlParseLimits.TestPage,
                                onStylesheetDiagnostics = { stylesheetDiagnostics = it },
                                onLayoutBounds = { layoutBounds = it },
                                onLinkClick = linkClick@{ target ->
                                    if (suppressLinkTap || transformState.isTransformInProgress) return@linkClick
                                    if (target.startsWith("native-html-js:")) {
                                        val eventId = target.removePrefix("native-html-js:")
                                        val session = jsSession
                                        if (session != null) scope.launch {
                                            try {
                                                val result = session.dispatch(eventId)
                                                applyResult(session, result)
                                                if (jsSession === session) result.navigationUrl
                                                    ?.takeIf(::isNativeTestHttpUrl)?.let(::navigateTo)
                                            } catch (cancelled: CancellationException) {
                                                throw cancelled
                                            } catch (failure: Exception) {
                                                if (jsSession === session) diagnostics = listOf(
                                                    describeJavaScriptFailure("点击脚本执行失败", failure)
                                                ) + diagnostics
                                            }
                                        }
                                    } else {
                                        val resolved = runCatching {
                                            baseUrl?.let { URI(it).resolve(target).toString() } ?: target
                                        }.getOrNull()
                                        if (resolved != null && isNativeTestHttpUrl(resolved)) navigateTo(resolved)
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

private data class LoadedNativePage(
    val html: String,
    val baseUrl: String?,
    val title: String?
)

internal fun isNativeTestHttpUrl(value: String): Boolean {
    val uri = runCatching { URI(value.trim()) }.getOrNull() ?: return false
    return (uri.scheme.equals("https", true) || uri.scheme.equals("http", true)) &&
        !uri.host.isNullOrBlank() && uri.userInfo == null
}

/** Explicit user-requested fetch with bounded bytes, redirects and wall-clock network timeouts. */
private suspend fun fetchNativeTestPage(
    address: String,
    onNavigation: suspend (String) -> Unit
): LoadedNativePage = withContext(Dispatchers.IO) {
    var current = address.trim()
    var redirects = 0
    val deadline = System.nanoTime() + 30_000_000_000L
    fun remainingTimeout(): Int {
        val remaining = (deadline - System.nanoTime()) / 1_000_000L
        if (remaining <= 0) throw java.net.SocketTimeoutException("页面加载超时")
        return remaining.coerceIn(1L, 12_000L).toInt()
    }
    while (true) {
        currentCoroutineContext().ensureActive()
        remainingTimeout()
        val uri = runCatching { URI(current) }.getOrElse { throw IllegalArgumentException("链接格式不正确") }
        require((uri.scheme.equals("https", true) || uri.scheme.equals("http", true)) &&
            !uri.host.isNullOrBlank() && uri.userInfo == null) { "只支持普通 HTTP/HTTPS 链接" }
        val connection = URL(current).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = remainingTimeout()
            connection.readTimeout = remainingTimeout()
            connection.instanceFollowRedirects = false
            connection.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/130.0 Mobile Safari/537.36")
            connection.setRequestProperty("Accept", "text/html,application/xhtml+xml;q=0.9,*/*;q=0.5")
            val status = connection.responseCode
            onNavigation("HTTP $status：$current")
            when (status) {
                in 200..299 -> {
                    val length = connection.getHeaderField("Content-Length")?.toLongOrNull()
                    require(length == null || length <= MAX_TEST_PAGE_BYTES) { "页面超过 1 MiB 测试上限" }
                    val sink = ByteArrayOutputStream()
                    val buffer = ByteArray(8192)
                    connection.inputStream.use { stream ->
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            connection.readTimeout = remainingTimeout()
                            val read = stream.read(buffer)
                            if (read < 0) break
                            require(sink.size() + read <= MAX_TEST_PAGE_BYTES) { "页面超过 1 MiB 测试上限" }
                            sink.write(buffer, 0, read)
                        }
                    }
                    val charset = connection.contentType
                        ?.substringAfter("charset=", "")
                        ?.substringBefore(';')
                        ?.trim()
                        ?.takeIf { it.isNotEmpty() }
                        ?.let { runCatching { java.nio.charset.Charset.forName(it) }.getOrNull() }
                        ?: Charsets.UTF_8
                    val html = sink.toByteArray().toString(charset)
                    val finalUrl = connection.url.toString()
                    val title = runCatching { Jsoup.parse(html).title().takeIf { it.isNotBlank() } }.getOrNull()
                    onNavigation("最终地址：$finalUrl")
                    return@withContext LoadedNativePage(html, finalUrl, title)
                }
                301, 302, 303, 307, 308 -> {
                    require(redirects++ < MAX_PAGE_REDIRECTS) { "页面重定向次数过多" }
                    val location = connection.getHeaderField("Location") ?: error("页面重定向缺少目标地址")
                    val destination = URI(current).resolve(location).toString()
                    onNavigation("重定向（HTTP $status）：$current → $destination")
                    current = destination
                }
                else -> error("页面请求失败（HTTP ${connection.responseCode}）")
            }
        } finally {
            connection.disconnect()
        }
    }
    @Suppress("UNREACHABLE_CODE")
    LoadedNativePage("", null, null)
}
