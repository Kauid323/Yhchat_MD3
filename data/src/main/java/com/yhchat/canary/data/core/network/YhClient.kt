package com.yhchat.canary.data.core.network

import android.content.Context
import com.google.protobuf.MessageLite
import com.google.protobuf.Parser
import com.yhchat.canary.data.api.ApiClient
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.local.SecureTokenStorage
import com.yhchat.canary.data.model.ApiStatus
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.ResponseBody
import retrofit2.Response
import javax.inject.Inject
import javax.inject.Singleton

/** Credentials are scoped to one request and never flow into UI or domain models. */
@Singleton
class YhClient @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val storage by lazy { SecureTokenStorage.getInstance(context) }
    private val retrofit by lazy { ApiClient.authenticatedRetrofit { storage.isCurrent(it) } }

    internal fun <T : Any> endpoint(type: Class<T>): T = retrofit.create(type)

    internal suspend fun command(
        expectedUserId: String?,
        failure: String,
        request: suspend (AccountSession) -> Response<ApiStatus>
    ): Result<Unit> = authenticated(expectedUserId, request) { body ->
        requireSuccess(body.code, body.message, failure)
    }

    internal suspend fun <Wire : MessageLite, T> protobuf(
        expectedUserId: String?,
        request: suspend (AccountSession) -> Response<ResponseBody>,
        parser: Parser<Wire>,
        decode: (Wire) -> T
    ): Result<T> = authenticated(expectedUserId, request) { body ->
        decode(parser.parseFrom(body.byteStream()))
    }

    internal suspend fun <Body : Any, T> authenticated(
        expectedUserId: String?,
        request: suspend (AccountSession) -> Response<Body>,
        decode: (Body) -> T
    ): Result<T> = try {
        val session = storage.session(expectedUserId)
        withContext(Dispatchers.IO) {
            ensureActive()
            val response = request(session)
            if (!response.isSuccessful) {
                response.errorBody()?.close()
                error("请求失败: HTTP ${response.code()}")
            }
            val body = requireNotNull(response.body()) { "响应体为空" }
            val result = try {
                ensureActive()
                check(storage.isCurrent(session)) { "当前账号已切换" }
                decode(body)
            } finally {
                (body as? java.io.Closeable)?.close()
            }
            ensureActive()
            check(storage.isCurrent(session)) { "当前账号已切换" }
            Result.success(result)
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        Result.failure(failure)
    }
}

internal fun requireSuccess(code: Int, message: String?, fallback: String) {
    check(code == 1) {
        message?.trim()?.takeUnless { it.isEmpty() || it.equals("success", ignoreCase = true) } ?: fallback
    }
}

internal fun MessageLite.protobufBody(): RequestBody =
    toByteArray().toRequestBody("application/x-protobuf".toMediaType())
