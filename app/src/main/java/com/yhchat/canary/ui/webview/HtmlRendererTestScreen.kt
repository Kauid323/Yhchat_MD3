package com.yhchat.canary.ui.webview

import androidx.compose.foundation.layout.Row
import androidx.compose.material3.TextButton
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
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
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    var zoomPercent by rememberSaveable { mutableIntStateOf(100) }
    var reload by remember { mutableIntStateOf(0) }
    var input by remember(initialInput) { mutableStateOf(initialInput) }
    var renderedHtml by remember { mutableStateOf("") }
    var baseUrl by remember { mutableStateOf<String?>(null) }
    var pageTitle by remember { mutableStateOf("HTML渲染器测试") }
    var isLoading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var diagnostics by remember { mutableStateOf<List<String>>(emptyList()) }
    var jsSession by remember { mutableStateOf<NativeJavaScriptSession?>(null) }

    DisposableEffect(jsSession) {
        val ownedSession = jsSession
        onDispose { ownedSession?.close() }
    }

    LaunchedEffect(input, reload) {
        jsSession?.close()
        jsSession = null
        isLoading = true
        renderedHtml = ""
        baseUrl = null
        error = null
        diagnostics = emptyList()
        var uncommittedSession: NativeJavaScriptSession? = null
        try {
            val loaded = if (isHttpUrl(input)) {
                fetchNativeTestPage(input)
            } else {
                LoadedNativePage(input, null, null)
            }
            val nextSession = NativeJavaScriptSession(loaded.html, loaded.baseUrl)
            uncommittedSession = nextSession
            val result = withContext(Dispatchers.Default) { nextSession.initialize() }
            jsSession = nextSession
            uncommittedSession = null
            renderedHtml = result.html
            diagnostics = result.diagnostics
            baseUrl = loaded.baseUrl
            pageTitle = withContext(Dispatchers.Default) {
                runCatching { Jsoup.parse(result.html).title().takeIf { it.isNotBlank() } }.getOrNull()
            } ?: loaded.title ?: "HTML渲染器测试"
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            error = failure.message ?: "页面加载失败"
            renderedHtml = ""
        } finally {
            uncommittedSession?.close()
            if (currentCoroutineContext().isActive) isLoading = false
        }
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
                    }
                )
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = { zoomPercent = (zoomPercent - 25).coerceAtLeast(50) }, enabled = zoomPercent > 50) {
                        Text("缩小")
                    }
                    TextButton(onClick = { zoomPercent = 100 }) { Text("${zoomPercent}% · 重置") }
                    TextButton(onClick = { zoomPercent = (zoomPercent + 25).coerceAtMost(200) }, enabled = zoomPercent < 200) {
                        Text("放大")
                    }
                    TextButton(onClick = { reload++ }, enabled = !isLoading) { Text("重载") }
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding),
            verticalArrangement = Arrangement.Top
        ) {
            if (isLoading) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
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
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    if (diagnostics.isNotEmpty()) {
                        item(key = "diagnostics-title") {
                            Text(
                                "脚本提示（部分站点脚本可能不兼容）",
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        items(diagnostics.distinct().take(8), key = { "diagnostic:$it" }) { message ->
                            Text(
                                message.take(240),
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                    item(key = "native-html-document") {
                        val zoom = zoomPercent / 100f
                        CompositionLocalProvider(LocalDensity provides Density(density.density * zoom, density.fontScale)) {
                            AdvancedHtmlRenderer(
                                html = renderedHtml,
                                modifier = Modifier.fillMaxWidth(),
                                baseUrl = baseUrl,
                                parseLimits = HtmlParseLimits.TestPage,
                                pageZoom = zoom,
                                onLinkClick = { target ->
                                    if (target.startsWith("native-html-js:")) {
                                        val eventId = target.removePrefix("native-html-js:")
                                        val session = jsSession
                                        if (session != null) scope.launch {
                                            try {
                                                val result = session.dispatch(eventId)
                                                if (jsSession === session) {
                                                    renderedHtml = result.html
                                                    diagnostics = result.diagnostics
                                                    result.navigationUrl?.takeIf(::isHttpUrl)?.let { input = it }
                                                }
                                            } catch (cancelled: CancellationException) {
                                                throw cancelled
                                            } catch (_: Exception) {
                                                if (jsSession === session) diagnostics = diagnostics + "点击脚本执行失败"
                                            }
                                        }
                                    } else {
                                        val resolved = runCatching {
                                            baseUrl?.let { URI(it).resolve(target).toString() } ?: target
                                        }.getOrNull()
                                        if (resolved != null && isHttpUrl(resolved)) input = resolved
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

private fun isHttpUrl(value: String): Boolean {
    val uri = runCatching { URI(value.trim()) }.getOrNull() ?: return false
    return uri.scheme.equals("https", true) || uri.scheme.equals("http", true)
}

/** Explicit user-requested fetch with bounded bytes, redirects and wall-clock network timeouts. */
private suspend fun fetchNativeTestPage(address: String): LoadedNativePage = withContext(Dispatchers.IO) {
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
            when (connection.responseCode) {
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
                    return@withContext LoadedNativePage(html, finalUrl, title)
                }
                301, 302, 303, 307, 308 -> {
                    require(redirects++ < MAX_PAGE_REDIRECTS) { "页面重定向次数过多" }
                    val location = connection.getHeaderField("Location") ?: error("页面重定向缺少目标地址")
                    current = URI(current).resolve(location).toString()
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
