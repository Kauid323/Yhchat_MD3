package com.yhchat.canary.data.translation

import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.yhchat.canary.data.core.session.SessionOwner
import java.io.IOException
import java.io.InterruptedIOException
import java.net.URI
import java.net.URISyntaxException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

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

// Network interceptors run immediately before writing, even on follow-ups such as 503 Retry-After: 0.
private class SendGuard(private val owner: SessionOwner) {
    private var sent = false
    fun checkOnce() {
        if (sent || owner.currentUserId() == null) throw IOException()
        sent = true
    }
}

internal class TranslationHttp(
    private val owner: SessionOwner,
    private val provider: TranslationProvider,
    private val key: String
) {
    private companion object {
        const val MAX_BYTES = 2L * 1024 * 1024
        val gson = Gson()
        val client = OkHttpClient.Builder()
            .cookieJar(CookieJar.NO_COOKIES)
            .followRedirects(false)
            .followSslRedirects(false)
            .retryOnConnectionFailure(false)
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(35, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .callTimeout(45, TimeUnit.SECONDS)
            .addNetworkInterceptor { chain ->
                val request = chain.request()
                request.tag(SendGuard::class.java)!!.checkOnce()
                chain.proceed(request)
            }
            .build()
    }

    suspend fun request(route: String, payload: Map<String, Any>? = null, afterId: String? = null): JsonObject {
        val url = translationBase(provider.baseUrl).newBuilder().addPathSegments(route).apply {
            if (afterId != null) addQueryParameter("after_id", afterId)
        }.build()
        val request = Request.Builder().url(url).tag(SendGuard::class.java, SendGuard(owner))
            .header("Accept", "application/json")
        if (provider.protocol == TranslationProtocol.ANTHROPIC) {
            request.header("anthropic-version", "2023-06-01")
            if (key.isNotEmpty()) request.header("x-api-key", key)
        } else if (key.isNotEmpty()) {
            request.header("Authorization", "Bearer $key")
        }
        if (payload != null) {
            val body = gson.toJson(payload + ("model" to provider.model))
            request.post(body.toRequestBody("application/json; charset=utf-8".toMediaType()))
        }
        currentCoroutineContext().ensureActive()
        if (owner.currentUserId() == null) throw TranslationFailure("登录状态已变化，请重新打开页面")
        val raw = awaitBody(client.newCall(request.build()))
        if (owner.currentUserId() == null) throw TranslationFailure("登录状态已变化，请重新打开页面")
        val json = JsonParser.parseString(raw).asJsonObject
        if (json["error"]?.isJsonNull == false) throw TranslationFailure("供应商返回错误，请检查设置")
        return json
    }

    // Do not surface accidentally echoed credentials as a model name or as translated text.
    fun checkOutput(value: String) {
        if (key.isNotEmpty() && (value.trim() == key || (key.length >= 8 && key in value))) {
            throw TranslationFailure("供应商返回了敏感信息，已隐藏")
        }
    }

    // Keep cancellation wired through body consumption; bound decompressed bytes even without Content-Length.
    private suspend fun awaitBody(call: Call): String = suspendCancellableCoroutine { continuation ->
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) = continuation.resumeWithException(e)

            override fun onResponse(call: Call, response: Response) {
                val result: Result<String> = try {
                    response.use {
                        if (!it.isSuccessful) throw TranslationFailure("供应商请求失败（HTTP ${it.code}）")
                        val source = it.body.source()
                        if (it.body.contentLength() > MAX_BYTES || source.request(MAX_BYTES + 1)) {
                            throw TranslationFailure("供应商响应过大")
                        }
                        Result.success(source.readUtf8())
                    }
                } catch (failure: Exception) {
                    Result.failure(failure)
                }
                continuation.resumeWith(result)
            }
        })
    }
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
