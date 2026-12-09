package com.yhchat.canary.ui.webview

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.Authenticator
import okhttp3.Call
import okhttp3.Callback
import okhttp3.CookieJar
import okhttp3.EventListener
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.jsoup.Jsoup
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.SocketTimeoutException
import java.net.URI
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal data class LoadedNativePage(val html: String, val baseUrl: String?, val title: String?)

private data class PageLoadEvent(val text: String, val diagnostic: Boolean = false)
private data class PageResponse(val code: Int, val url: String, val location: String?, val html: String?)
private const val MAX_PAGE_BYTES = 1_048_576

// Separate from the authenticated app client. A suspended UI caller owns each Call,
// including DNS/connect waits: cancellation returns immediately and cancels transport.
private val nativePageClient = OkHttpClient.Builder()
    .cookieJar(CookieJar.NO_COOKIES)
    .authenticator(Authenticator.NONE)
    .proxyAuthenticator(Authenticator.NONE)
    .followRedirects(false)
    .followSslRedirects(false)
    .connectTimeout(12, TimeUnit.SECONDS)
    .readTimeout(12, TimeUnit.SECONDS)
    .callTimeout(30, TimeUnit.SECONDS)
    .build()

internal suspend fun fetchNativeTestPage(
    address: String,
    onNavigation: suspend (String) -> Unit,
    onStage: suspend (String) -> Unit
): LoadedNativePage = coroutineScope {
    val events = Channel<PageLoadEvent>(Channel.UNLIMITED)
    val collector = launch {
        for (event in events) {
            if (event.diagnostic) onNavigation(event.text) else onStage(event.text)
        }
    }
    fun report(text: String, diagnostic: Boolean = false) {
        events.trySend(PageLoadEvent(text, diagnostic))
    }
    val startedAt = System.nanoTime()
    try {
        val downloaded = try {
            // One deadline across redirects AND body reading. The cancellable suspension
            // releases the caller even if platform DNS has not returned on its worker yet.
            withTimeout(30_000) {
                var current = address.trim()
                var redirects = 0
                while (true) {
                    currentCoroutineContext().ensureActive()
                    require(isNativeTestHttpUrl(current)) { "只支持普通 HTTP/HTTPS 链接" }
                    report("正在连接：$current")
                    val response = downloadPageResponse(current, ::report)
                    when (response.code) {
                        in 200..299 -> return@withTimeout response
                        301, 302, 303, 307, 308 -> {
                            require(redirects++ < 5) { "页面重定向次数过多" }
                            val location = response.location?.takeIf { it.isNotBlank() }
                                ?: error("页面重定向缺少目标地址")
                            val destination = URI(response.url).resolve(location).toString()
                            report("重定向（HTTP ${response.code}）：${response.url} → $destination", true)
                            current = destination
                        }
                        else -> error("页面请求失败（HTTP ${response.code}）")
                    }
                }
                @Suppress("UNREACHABLE_CODE")
                error("页面请求未完成")
            }
        } catch (timeout: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            throw SocketTimeoutException("HTML 下载超过 30 秒，请查看日志中的最后连接阶段")
        }
        val html = downloaded.html.orEmpty()
        report("最终地址：${downloaded.url}", true)
        report("HTML 下载完成，耗时 ${(System.nanoTime() - startedAt) / 1_000_000} ms", true)
        report("正在解析页面标题")
        val title = withContext(Dispatchers.Default) {
            Jsoup.parse(html).title().takeIf { it.isNotBlank() }
        }
        LoadedNativePage(html, downloaded.url, title)
    } finally {
        events.close()
        collector.join()
    }
}

private suspend fun downloadPageResponse(
    address: String,
    report: (String, Boolean) -> Unit
): PageResponse = suspendCancellableCoroutine { continuation ->
    fun stage(text: String) {
        if (continuation.isActive) {
            report(text, false)
            report(text, true)
        }
    }
    val listener = object : EventListener() {
        override fun dnsStart(call: Call, domainName: String) { stage("正在解析域名：$domainName") }
        override fun dnsEnd(call: Call, domainName: String, inetAddressList: List<InetAddress>) {
            stage("域名解析完成：$domainName")
        }
        override fun connectStart(call: Call, inetSocketAddress: InetSocketAddress, proxy: Proxy) {
            stage("正在建立网络连接：${call.request().url.host}")
        }
        override fun secureConnectStart(call: Call) { stage("正在建立 HTTPS 安全连接") }
        override fun responseHeadersStart(call: Call) { stage("正在等待服务器响应") }
    }
    val client = nativePageClient.newBuilder().eventListener(listener).build()
    val request = Request.Builder().url(address)
        .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/130.0 Mobile Safari/537.36")
        .header("Accept", "text/html,application/xhtml+xml;q=0.9,*/*;q=0.5")
        .build()
    val call = client.newCall(request)
    continuation.invokeOnCancellation { call.cancel() }
    call.enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) {
            if (continuation.isActive) continuation.resumeWithException(e)
        }
        override fun onResponse(call: Call, response: Response) {
            try {
                val result = response.use {
                    if (!continuation.isActive) return
                    report("HTTP ${response.code}：${response.request.url}", true)
                    var html: String? = null
                    if (response.isSuccessful) {
                        val body = response.body ?: error("页面响应正文为空")
                        val length = body.contentLength()
                        require(length <= MAX_PAGE_BYTES) { "页面超过 1 MiB 测试上限" }
                        stage("正在读取 HTML 正文")
                        val sink = ByteArrayOutputStream()
                        body.byteStream().use { stream ->
                            val buffer = ByteArray(8192)
                            var nextProgress = 64 * 1024
                            while (true) {
                                if (!continuation.isActive) return
                                val count = stream.read(buffer)
                                if (count < 0) break
                                require(sink.size() + count <= MAX_PAGE_BYTES) { "页面超过 1 MiB 测试上限" }
                                sink.write(buffer, 0, count)
                                if (sink.size() >= nextProgress) {
                                    report("正在读取 HTML：${sink.size() / 1024} KiB", false)
                                    nextProgress = sink.size() + 64 * 1024
                                }
                            }
                        }
                        val charset = body.contentType()?.charset(Charsets.UTF_8) ?: Charsets.UTF_8
                        html = sink.toByteArray().toString(charset)
                        report("HTML 正文读取完成：${sink.size()} 字节", true)
                    }
                    PageResponse(response.code, response.request.url.toString(), response.header("Location"), html)
                }
                if (continuation.isActive) continuation.resume(result)
            } catch (failure: Exception) {
                if (continuation.isActive) continuation.resumeWithException(failure)
            }
        }
    })
}
