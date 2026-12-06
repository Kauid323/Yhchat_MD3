package com.yhchat.canary.ui.components.htmltext

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.SocketTimeoutException
import java.nio.charset.Charset

private const val MAX_REDIRECTS = 3
private const val CONNECT_TIMEOUT_MS = 4_000
private const val READ_TIMEOUT_MS = 4_000
private const val MAX_FETCH_DURATION_MS = 12_000L

/**
 * Fetches a small, bounded set of remote stylesheets referenced by HTML.
 *
 * The map key intentionally remains the href as written in the HTML. The
 * parser uses that key while walking the document, so stylesheet order stays
 * the same as the order of the corresponding <link> and <style> elements.
 */
internal suspend fun loadExternalStylesheets(
    html: String,
    baseUrl: String?,
    limits: HtmlParseLimits = HtmlParseLimits.Message
): Map<String, String> =
    withContext(Dispatchers.IO) {
        ensureActiveIo()
        val links = findExternalStylesheetLinks(html, baseUrl, limits)
        if (links.isEmpty()) return@withContext emptyMap()

        coroutineScope {
            val fetched = links.map { link ->
                async {
                    fetchStylesheet(link.resolvedUrl, limits.maxStylesheetBytes)
                        ?.let { fetched -> link.rawHref to fetched }
                }
            }.awaitAll().filterNotNull()

            // Bound aggregate retained CSS as well as each response; preserve source order.
            val retained = LinkedHashMap<String, String>()
            var totalBytes = 0L
            var retainedChars = 0L
            for ((href, stylesheet) in fetched) {
                val nextBytes = totalBytes + stylesheet.byteCount
                if (nextBytes > limits.maxTotalStylesheetBytes) continue
                // URL tokens belong to the stylesheet's final response URL, not the HTML URL.
                val css = rebaseCssUrls(stylesheet.css, stylesheet.finalUrl)
                val nextChars = retainedChars + css.length
                if (nextChars <= limits.maxTotalStylesheetBytes) {
                    retained[href] = css
                    totalBytes = nextBytes
                    retainedChars = nextChars
                }
            }
            retained
        }
    }

private data class StylesheetLink(
    val rawHref: String,
    val resolvedUrl: String
)

private data class FetchedStylesheet(val css: String, val finalUrl: String, val byteCount: Int)

private suspend fun fetchStylesheet(initialUrl: String, maximumBytes: Int): FetchedStylesheet? = withContext(Dispatchers.IO) {
    val startedAt = System.nanoTime()
    var currentUrl = initialUrl
    var redirects = 0
    while (true) {
        ensureActiveIo()
        val connection = runCatching {
            URL(currentUrl).openConnection() as? HttpURLConnection
        }.getOrNull() ?: return@withContext null
        try {
            connection.connectTimeout = remainingTimeout(startedAt, CONNECT_TIMEOUT_MS)
            connection.readTimeout = remainingTimeout(startedAt, READ_TIMEOUT_MS)
            // Follow redirects ourselves to keep the redirect chain bounded and
            // to reject a redirect to a non-http(s) or credential-bearing URL.
            connection.instanceFollowRedirects = false
            connection.requestMethod = "GET"
            connection.setRequestProperty("Accept", "text/css,*/*;q=0.1")
            connection.setRequestProperty("User-Agent", "Yhchat-HTML-Renderer/1.0")
            connection.connect()
            ensureActiveIo()
            connection.readTimeout = remainingTimeout(startedAt, READ_TIMEOUT_MS)

            when (connection.responseCode) {
                in 200..299 -> {
                    val advertisedLength = connection.getHeaderField("Content-Length")?.toLongOrNull()
                    if (advertisedLength != null && advertisedLength > maximumBytes) return@withContext null
                    val bytes = ByteArrayOutputStream()
                    val buffer = ByteArray(8 * 1024)
                    connection.inputStream.use { input ->
                        while (true) {
                            ensureActiveIo()
                            connection.readTimeout = remainingTimeout(startedAt, READ_TIMEOUT_MS)
                            val count = input.read(buffer)
                            if (count < 0) break
                            if (count > maximumBytes - bytes.size()) return@withContext null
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
                    if (redirects++ >= MAX_REDIRECTS) return@withContext null
                    val location = connection.getHeaderField("Location") ?: return@withContext null
                    currentUrl = resolveHttpUrl(location, currentUrl) ?: return@withContext null
                }

                else -> {
                    // Consume no error body: this keeps failure cheap and bounded.
                    return@withContext null
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            ensureActiveIo()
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

/** Extract stylesheet links using the same repaired tree, base and budgets as rendering. */
private fun findExternalStylesheetLinks(
    html: String,
    baseUrl: String?,
    limits: HtmlParseLimits
): List<StylesheetLink> {
    if (html.isBlank() || html.length > limits.maxInputLength || limits.maxStylesheetBytes == 0 ||
        limits.maxTotalStylesheetBytes == 0 || limits.maxStylesheetCount == 0) return emptyList()
    val source = runCatching { parseNativeHtmlDocument(html, limits, baseUrl) }
        .getOrElse { return emptyList() }
    return source.activeElements.asSequence()
        .filter { it.tag().namespace() == org.jsoup.parser.Parser.NamespaceHtml &&
            it.normalName() == "link" && isStylesheetLink(it.htmlAttributes()) }
        .map { it.attr("href") }
        .filter { it.isNotBlank() }
        .mapNotNull { rawHref ->
            resolveHtmlHttpUrl(rawHref, source.baseUrl)?.let { StylesheetLink(rawHref, it) }
        }
        .distinctBy { it.rawHref }
        .take(limits.maxStylesheetCount)
        .toList()
}

private fun resolveHttpUrl(reference: String, base: String?): String? = resolveHtmlHttpUrl(reference, base)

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

private fun decodeCssUrlEscapes(raw: String): String {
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
