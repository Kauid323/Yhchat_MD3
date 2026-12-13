package com.yhchat.canary.ui.components.htmltext

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.SocketTimeoutException
import java.nio.charset.Charset

private const val MAX_REDIRECTS = 5
private const val CONNECT_TIMEOUT_MS = 12_000
private const val READ_TIMEOUT_MS = 12_000
private const val MAX_FETCH_DURATION_MS = 30_000L

/** Convenience entry point for one-shot callers; the renderer retains a page-scoped loader. */
internal suspend fun loadExternalStylesheets(
    html: String,
    baseUrl: String?,
    limits: HtmlParseLimits = HtmlParseLimits.Message
): Map<String, String> = StylesheetLoader(limits).load(stylesheetRequest(html, baseUrl, limits)).sheets

internal data class FetchedStylesheet(val css: String, val finalUrl: String, val byteCount: Int)

internal suspend fun fetchStylesheet(
    initialUrl: String,
    maximumBytes: Int,
    refererUrl: String? = null,
    onFailure: (String) -> Unit = {}
): FetchedStylesheet? = withContext(Dispatchers.IO) {
    val startedAt = System.nanoTime()
    var currentUrl = initialUrl
    var redirects = 0
    while (true) {
        ensureActiveIo()
        val connection = runCatching {
            URL(currentUrl).openConnection() as? HttpURLConnection
        }.getOrNull() ?: run { onFailure("无法创建 HTTP 连接"); return@withContext null }
        try {
            connection.connectTimeout = remainingTimeout(startedAt, CONNECT_TIMEOUT_MS)
            connection.readTimeout = remainingTimeout(startedAt, READ_TIMEOUT_MS)
            // Follow redirects ourselves to keep the redirect chain bounded and
            // to reject a redirect to a non-http(s) or credential-bearing URL.
            connection.instanceFollowRedirects = false
            connection.requestMethod = "GET"
            connection.setRequestProperty("Accept", "text/css,*/*;q=0.1")
            connection.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/130.0 Mobile Safari/537.36")
            refererUrl?.let { safeReferer(it, currentUrl) }?.let {
                connection.setRequestProperty("Referer", it)
            }
            connection.setRequestProperty("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.8")
            connection.connect()
            ensureActiveIo()
            connection.readTimeout = remainingTimeout(startedAt, READ_TIMEOUT_MS)

            when (connection.responseCode) {
                in 200..299 -> {
                    val advertisedLength = connection.getHeaderField("Content-Length")?.toLongOrNull()
                    if (advertisedLength != null && advertisedLength > maximumBytes) {
                        onFailure("样式表超过 ${maximumBytes / 1024} KiB 上限")
                        return@withContext null
                    }
                    val bytes = ByteArrayOutputStream()
                    val buffer = ByteArray(8 * 1024)
                    connection.inputStream.use { input ->
                        while (true) {
                            ensureActiveIo()
                            connection.readTimeout = remainingTimeout(startedAt, READ_TIMEOUT_MS)
                            val count = input.read(buffer)
                            if (count < 0) break
                            if (count > maximumBytes - bytes.size()) {
                                onFailure("样式表超过 ${maximumBytes / 1024} KiB 上限")
                                return@withContext null
                            }
                            bytes.write(buffer, 0, count)
                        }
                    }
                    ensureActiveIo()
                    remainingTimeout(startedAt, READ_TIMEOUT_MS)
                    val body = bytes.toByteArray()
                    return@withContext FetchedStylesheet(
                        decodeStylesheet(body, connection.contentType), currentUrl, body.size
                    )
                }

                301, 302, 303, 307, 308 -> {
                    if (redirects++ >= MAX_REDIRECTS) {
                        onFailure("重定向次数过多"); return@withContext null
                    }
                    val location = connection.getHeaderField("Location")
                    val nextUrl = location?.let { resolveHttpUrl(it, currentUrl) }
                    if (nextUrl == null) {
                        onFailure("重定向地址无效"); return@withContext null
                    }
                    currentUrl = nextUrl
                }

                else -> {
                    onFailure("HTTP ${connection.responseCode}")
                    return@withContext null
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            ensureActiveIo()
            onFailure(if (failure is SocketTimeoutException) "请求超时" else failure.javaClass.simpleName)
            return@withContext null
        } finally {
            connection.disconnect()
        }
    }
    @Suppress("UNREACHABLE_CODE")
    null
}

/** A shared deadline prevents redirects or a slowly trickling response from extending the budget. */
private fun remainingTimeout(startedAt: Long, maximumMillis: Int): Int {
    val elapsedMillis = (System.nanoTime() - startedAt) / 1_000_000L
    val remainingMillis = MAX_FETCH_DURATION_MS - elapsedMillis
    if (remainingMillis <= 0) throw SocketTimeoutException("Stylesheet fetch deadline exceeded")
    return minOf(maximumMillis.toLong(), remainingMillis).toInt().coerceAtLeast(1)
}

/** A cancellation check that does not turn coroutine cancellation into a fetch failure. */
private suspend fun ensureActiveIo() {
    currentCoroutineContext().ensureActive()
}

private fun resolveHttpUrl(reference: String, base: String?): String? = resolveHtmlHttpUrl(reference, base)

private fun safeReferer(pageUrl: String, stylesheetUrl: String): String? = runCatching {
    val page = URL(pageUrl)
    val stylesheet = URL(stylesheetUrl)
    if (page.protocol !in setOf("http", "https") || stylesheet.protocol !in setOf("http", "https") ||
        page.userInfo != null || stylesheet.userInfo != null ||
        (page.protocol == "https" && stylesheet.protocol == "http")) return@runCatching null
    val sameOrigin = page.protocol.equals(stylesheet.protocol, true) &&
        page.host.equals(stylesheet.host, true) && page.port == stylesheet.port
    if (sameOrigin) {
        URL(page.protocol, page.host, page.port, page.file.substringBefore('#')).toExternalForm()
    } else {
        URL(page.protocol, page.host, page.port, "/").toExternalForm()
    }
}.getOrNull()

/** CSS byte decoding: a Unicode BOM wins, followed by HTTP charset / leading @charset. */
private fun decodeStylesheet(bytes: ByteArray, contentType: String?): String {
    fun hasPrefix(vararg prefix: Int): Boolean = bytes.size >= prefix.size &&
        prefix.indices.all { (bytes[it].toInt() and 0xff) == prefix[it] }
    if (hasPrefix(0xef, 0xbb, 0xbf)) return String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
    if (hasPrefix(0xfe, 0xff)) return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
    if (hasPrefix(0xff, 0xfe)) return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
    val httpCharset = contentType?.let {
        Regex("""(?i)(?:^|;)\s*charset\s*=\s*["']?([^\s;"']+)""").find(it)?.groupValues?.get(1)
    }
    val declaredCharset = Regex("""^@charset\s+"([^"]+)";""")
        .find(String(bytes, 0, minOf(bytes.size, 128), Charsets.ISO_8859_1))?.groupValues?.get(1)
    val charset = runCatching { Charset.forName(httpCharset ?: declaredCharset ?: "UTF-8") }
        .getOrDefault(Charsets.UTF_8)
    return bytes.toString(charset)
}

/** Rewrite URL tokens, leaving quoted strings, data URLs and local SVG fragments intact. */
internal fun rebaseCssUrls(stylesheet: String, baseUrl: String?): String {
    if (baseUrl == null) return stylesheet
    val css = stripCssComments(stylesheet)
    val out = StringBuilder(css.length)
    var index = 0
    var quote: Char? = null
    fun identifier(char: Char): Boolean = char.isLetterOrDigit() || char == '_' || char == '-' || char.code >= 0x80
    while (index < css.length) {
        val char = css[index]
        if (char == '\\') {
            out.append(char)
            if (++index < css.length) out.append(css[index++])
            continue
        }
        if (quote != null) {
            out.append(char)
            if (char == quote) quote = null
            index++
            continue
        }
        if (char == '\'' || char == '"') { quote = char; out.append(char); index++; continue }
        if (!css.regionMatches(index, "url", 0, 3, ignoreCase = true) ||
            (index > 0 && identifier(css[index - 1]))) {
            out.append(char); index++; continue
        }
        var opening = index + 3
        // CSS function tokens require '(' immediately after the function name.
        if (css.getOrNull(opening) != '(') { out.append(char); index++; continue }
        var end = opening + 1
        var urlQuote: Char? = null
        while (end < css.length) {
            val c = css[end]
            if (c == '\\') { end += 2; continue }
            if (urlQuote != null) { if (c == urlQuote) urlQuote = null }
            else if (c == '\'' || c == '"') urlQuote = c
            else if (c == ')') break
            end++
        }
        if (end >= css.length) { out.append(css.substring(index)); break }
        val argument = css.substring(opening + 1, end).trim()
        val delimiter = argument.firstOrNull()?.takeIf { it == '\'' || it == '"' }
        val raw = when {
            delimiter != null && argument.length >= 2 && argument.last() == delimiter -> argument.substring(1, argument.lastIndex)
            delimiter == null && argument.none { it.isWhitespace() || it in "()\"'" } -> argument
            else -> null
        }
        val decoded = raw?.let(::decodeCssUrlEscapes)
        val resolved = decoded?.takeUnless { it.startsWith('#') || it.startsWith("data:", true) }
            ?.let { resolveHtmlHttpUrl(it, baseUrl) }
        if (resolved == null) out.append(css, index, end + 1)
        else out.append("url(\"").append(resolved.replace("\"", "%22")).append("\")")
        index = end + 1
    }
    return out.toString()
}

internal fun decodeCssUrlEscapes(raw: String): String {
    val out = StringBuilder(raw.length)
    var index = 0
    while (index < raw.length) {
        val char = raw[index++]
        if (char != '\\' || index >= raw.length) { out.append(char); continue }
        val next = raw[index]
        if (next == '\n' || next == '\r' || next == '\u000C') {
            index++
            if (next == '\r' && raw.getOrNull(index) == '\n') index++
            continue
        }
        val start = index
        while (index < raw.length && index - start < 6 && raw[index].digitToIntOrNull(16) != null) index++
        if (index == start) { out.append(raw[index++]); continue }
        val code = raw.substring(start, index).toInt(16)
        if (index < raw.length && raw[index].isWhitespace()) {
            if (raw[index++] == '\r' && raw.getOrNull(index) == '\n') index++
        }
        out.appendCodePoint(if (code == 0 || code in 0xd800..0xdfff || code > 0x10ffff) 0xfffd else code)
    }
    return out.toString()
}
