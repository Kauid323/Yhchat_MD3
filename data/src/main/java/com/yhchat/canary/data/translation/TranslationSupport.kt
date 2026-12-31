package com.yhchat.canary.data.translation

import com.google.gson.JsonObject
import java.io.IOException
import java.io.InterruptedIOException
import java.net.URI
import java.net.URISyntaxException
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** A bare origin implies v1; explicit prefixes (including unversioned routes) are preserved. */
internal fun translationBase(address: String): HttpUrl {
    val raw = address.trim()
    val authority = try { URI(raw).rawAuthority } catch (_: URISyntaxException) { null }
    val url = raw.toHttpUrlOrNull()
    if (authority.isNullOrEmpty() || '@' in authority || url == null || !url.isHttps ||
        url.username.isNotEmpty() || url.password.isNotEmpty() || url.query != null || url.fragment != null
    ) throw TranslationFailure("请填写有效的 HTTPS 地址，不含用户名、密码、查询参数或片段")

    val path = url.encodedPath.trimEnd('/')
    val route = listOf("/chat/completions", "/responses", "/messages", "/models").firstOrNull { path.endsWith(it) }
    val prefix = if (route == null) path.ifEmpty { "/v1" } else path.removeSuffix(route)
    return url.newBuilder().encodedPath("${prefix.trimEnd('/')}/").build()
}

internal fun JsonObject.string(name: String): String? = get(name)
    ?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }?.asString

internal fun JsonObject.objects(name: String): List<JsonObject> = get(name)
    ?.takeIf { it.isJsonArray }?.asJsonArray?.filter { it.isJsonObject }?.map { it.asJsonObject }.orEmpty()

internal fun JsonObject.textBlocks(type: String): String = objects("content")
    .filter { it.string("type") == type }.mapNotNull { it.string("text") }.joinToString("")

internal fun Exception.safeFailure(): TranslationFailure = when (this) {
    is TranslationFailure -> this
    is InterruptedIOException -> TranslationFailure("供应商请求超时")
    is IOException -> TranslationFailure("无法连接供应商，请检查网络和地址")
    else -> TranslationFailure("供应商响应格式不正确，请检查协议和模型")
}
