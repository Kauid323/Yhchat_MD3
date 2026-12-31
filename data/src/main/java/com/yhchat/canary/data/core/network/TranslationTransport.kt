package com.yhchat.canary.data.core.network

import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.translation.TranslationFailure
import com.yhchat.canary.data.translation.TranslationProtocol
import com.yhchat.canary.data.translation.TranslationProvider
import com.yhchat.canary.data.translation.translationBase
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.CookieJar
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

/** Scope each provider key to one attempt. Never reuse account interceptors for third-party requests. */
internal fun YhClient.translationEndpoint(
    owner: SessionOwner,
    provider: TranslationProvider,
    key: String
): TranslationTransport = TranslationTransport(owner, provider, key)

// Network interceptors run immediately before writing, even on follow-ups such as 503 Retry-After: 0.
private class SendGuard(private val owner: SessionOwner) {
    private var sent = false
    fun checkOnce() {
        if (sent || owner.currentUserId() == null) throw IOException()
        sent = true
    }
}

internal class TranslationTransport(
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
