package com.yhchat.canary.htmltext.javascript

import com.google.gson.Gson
import com.google.gson.JsonParser
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.net.URI
import java.util.Locale

/** URL parsing only: this API neither fetches a resource nor grants access to one. */
internal object NativeUrl {
    private val gson = Gson()

    fun command(encoded: String): String = try {
        require(encoded.length <= 1_048_576) { "URL exceeds limit" }
        val args = JsonParser.parseString(encoded).asJsonArray
        val input = args[0].asString.trim { it <= ' ' }.replace("\t", "").replace("\r", "").replace("\n", "")
        val base = (if (args.size() > 1) args[1] else null)
            ?.takeUnless { it.isJsonNull }?.asString?.let { resolve(it, null) }
        var href = resolve(input, base)
        if (args.size() > 2) href = update(href, args[2].asString, args[3].asString)
        gson.toJson(parts(href))
    } catch (_: Exception) {
        "{\"error\":true}"
    }

    private fun resolve(input: String, base: String?): String {
        val scheme = input.substringBefore(':', "").lowercase(Locale.ROOT)
        if (scheme == "http" || scheme == "https") {
            return requireNotNull(input.toHttpUrlOrNull()).toString()
        }
        if (base != null && (base.startsWith("http:", true) || base.startsWith("https:", true))) {
            val reference = URI(encodeIllegal(input))
            if (!reference.isAbsolute) return requireNotNull(base.toHttpUrlOrNull()?.resolve(input)).toString()
        }
        val uri = URI(encodeIllegal(input))
        val resolved = if (uri.isAbsolute) uri else {
            val root = URI(requireNotNull(base) { "A relative URL needs a base" })
            require(root.isAbsolute && !root.isOpaque) { "Invalid base" }
            // URI.resolve("?q") drops the last path segment; browser URL resolution retains it.
            when {
                input.isEmpty() -> URI(root.toASCIIString().substringBefore('#'))
                input.startsWith('?') -> URI(root.toASCIIString().substringBefore('#').substringBefore('?') + encodeIllegal(input))
                else -> root.resolve(uri)
            }
        }.normalize()
        require(resolved.isAbsolute) { "Invalid URL" }
        val text = resolved.toASCIIString()
        return resolved.scheme.lowercase(Locale.ROOT) + text.substring(text.indexOf(':'))
    }

    private fun encodeIllegal(text: String): String = buildString {
        for (ch in text) {
            if (ch <= ' ' || ch in "\"<>`{}|\\^") {
                for (byte in ch.toString().toByteArray(Charsets.UTF_8)) {
                    append('%').append("%02X".format(byte.toInt() and 255))
                }
            } else append(ch)
        }
    }

    private fun parts(href: String): Map<String, String> {
        val http = href.toHttpUrlOrNull()
        if (http != null) {
            val hostname = if (':' in http.host) "[${http.host}]" else http.host
            val port = if (http.port == HttpUrl.defaultPort(http.scheme)) "" else http.port.toString()
            val host = hostname + if (port.isEmpty()) "" else ":$port"
            return linkedMapOf("href" to href, "protocol" to "${http.scheme}:",
                "username" to http.encodedUsername, "password" to http.encodedPassword,
                "host" to host, "hostname" to hostname, "port" to port,
                "pathname" to http.encodedPath,
                "search" to (http.encodedQuery?.takeIf { it.isNotEmpty() }?.let { "?$it" } ?: ""),
                "hash" to (http.encodedFragment?.takeIf { it.isNotEmpty() }?.let { "#$it" } ?: ""),
                "origin" to "${http.scheme}://$host")
        }
        val uri = URI(href)
        val noFragment = href.substringBefore('#')
        val path = if (uri.isOpaque) uri.rawSchemeSpecificPart.substringBefore('?') else uri.rawPath.orEmpty()
        val query = noFragment.substringAfter('?', "")
        return linkedMapOf("href" to href, "protocol" to "${uri.scheme}:",
            "username" to uri.rawUserInfo.orEmpty().substringBefore(':'),
            "password" to uri.rawUserInfo.orEmpty().substringAfter(':', ""),
            "host" to (uri.rawAuthority?.substringAfterLast('@') ?: ""),
            "hostname" to uri.host.orEmpty(), "port" to (uri.port.takeIf { it >= 0 }?.toString() ?: ""),
            "pathname" to path, "search" to if (query.isEmpty()) "" else "?$query",
            "hash" to (uri.rawFragment?.takeIf { it.isNotEmpty() }?.let { "#$it" } ?: ""),
            "origin" to "null")
    }

    private fun update(href: String, field: String, value: String): String {
        if (field == "href") return resolve(value, null)
        if (field == "search" || field == "hash") {
            val marker = if (field == "search") '?' else '#'
            val content = encodeIllegal(value.removePrefix(marker.toString()))
            val suffix = if (value.isEmpty()) "" else marker + if (field == "search") content.replace("#", "%23") else content
            return if (field == "hash") href.substringBefore('#') + suffix
            else href.substringBefore('#').substringBefore('?') + suffix +
                (if ('#' in href) "#${href.substringAfter('#')}" else "")
        }
        val http = href.toHttpUrlOrNull()
        if (http != null) {
            val builder = http.newBuilder()
            when (field) {
                "protocol" -> builder.scheme(value.removeSuffix(":"))
                "username" -> builder.encodedUsername(value)
                "password" -> builder.encodedPassword(value)
                "hostname" -> builder.host(value)
                "host" -> {
                    val authority = requireNotNull("${http.scheme}://$value/".toHttpUrlOrNull())
                    builder.host(authority.host).port(authority.port)
                }
                "port" -> builder.port(if (value.isEmpty()) HttpUrl.defaultPort(http.scheme) else value.toInt())
                "pathname" -> builder.encodedPath(if (value.startsWith('/')) value else "/$value")
                else -> error("Invalid URL attribute")
            }
            return builder.build().toString()
        }
        val uri = URI(href)
        return when {
            field == "protocol" -> {
                val scheme = value.removeSuffix(":")
                require(scheme.matches(Regex("[A-Za-z][A-Za-z0-9+.-]*")))
                require(scheme.lowercase(Locale.ROOT) !in setOf("http", "https", "ftp", "ws", "wss", "file"))
                scheme.lowercase(Locale.ROOT) + href.substring(href.indexOf(':'))
            }
            field == "pathname" && !uri.isOpaque -> {
                val prefix = uri.scheme + ":" + (uri.rawAuthority?.let { "//$it" } ?: "")
                prefix + encodeIllegal(if (uri.rawAuthority != null && !value.startsWith('/')) "/$value" else value) +
                    (if ('?' in href.substringBefore('#')) "?${uri.rawQuery.orEmpty()}" else "") +
                    (uri.rawFragment?.let { "#$it" } ?: "")
            }
            else -> href
        }
    }
}
