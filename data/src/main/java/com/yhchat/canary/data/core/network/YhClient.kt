package com.yhchat.canary.data.core.network

import android.content.Context
import com.google.protobuf.MessageLite
import com.google.protobuf.Parser
import com.yhchat.canary.data.api.ApiClient
import com.yhchat.canary.data.api.QiniuTokenResponse
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.local.SecureTokenStorage
import com.yhchat.canary.data.model.ApiStatus
import com.yhchat.canary.data.model.LoginResponse
import com.yhchat.canary.proto.yh.ThinResponse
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

// A candidate has no account identity. Do not generate a toString() containing its value.
internal class PendingLogin(val value: String) {
    init {
        require(value.isNotBlank() && value.all { it in '!'..'~' }) { "登录凭据无效" }
    }
}

/** Credentials are scoped to one request and never flow into UI or domain models. */
@Singleton
class YhClient @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val storage by lazy { SecureTokenStorage.getInstance(context) }
    private val retrofit by lazy { ApiClient.authenticatedRetrofit { storage.isCurrent(it) } }

    private val authenticatedWeb by lazy { ApiClient.authenticatedWebRetrofit { storage.isCurrent(it) } }

    internal fun <T : Any> authenticatedWebEndpoint(type: Class<T>): T = authenticatedWeb.create(type)

    internal fun currentUserId(): String? = storage.getUserId()

    // Pin long-lived forms to the login that opened them, without retaining its credential.
    internal fun sessionVersion(): Long = storage.version()

    internal fun <T : Any> endpoint(type: Class<T>): T = retrofit.create(type)

    internal fun <T : Any> qiniuEndpoint(type: Class<T>): T = ApiClient.qiniuRetrofit.create(type)

    internal suspend fun <Body : Any, T> qiniu(
        owner: SessionOwner,
        request: suspend () -> Response<Body>,
        decode: (Body) -> T
    ): Result<T> = execute(request, decode) {
        check(owner.currentUserId() != null) { "当前账号已切换，请重新打开页面" }
    }

    internal suspend fun uploadTicket(
        owner: SessionOwner,
        request: suspend (AccountSession) -> Response<QiniuTokenResponse>
    ): Result<String> = authenticated(owner, request) { response ->
        requireSuccess(response.code, response.msg, "获取上传凭证失败")
        requireNotNull(response.data?.token?.takeIf { it.isNotBlank() }) { "上传凭证为空" }
    }

    internal fun <T : Any> loginEndpoint(type: Class<T>): T = ApiClient.loginRetrofit.create(type)

    internal suspend fun <Body : Any, T> beforeLogin(
        request: suspend () -> Response<Body>,
        decode: (Body) -> T
    ): Result<T> = execute(request, decode)

    internal suspend fun signIn(request: suspend () -> Response<LoginResponse>): Result<PendingLogin> =
        beforeLogin(request) { response ->
            requireSuccess(response.code, response.message, "登录凭据获取失败")
            PendingLogin(response.data?.token.orEmpty())
        }

    // Public lookups use chat-web-go, never the account interceptor or a session tag.
    internal fun <T : Any> publicWebEndpoint(type: Class<T>): T = ApiClient.publicWebEndpoint(type)

    internal suspend fun <Body : Any, T> publicWeb(
        request: suspend () -> Response<Body>,
        decode: (Body) -> T
    ): Result<T> = execute(request, decode)

    internal suspend fun command(
        owner: SessionOwner,
        failure: String,
        request: suspend (AccountSession) -> Response<ApiStatus>
    ): Result<Unit> = authenticated(owner, request) { body ->
        requireSuccess(body.code, body.message, failure)
    }

    internal suspend fun command(
        expectedUserId: String?,
        failure: String,
        request: suspend (AccountSession) -> Response<ApiStatus>
    ): Result<Unit> = authenticated(expectedUserId, request) { body ->
        requireSuccess(body.code, body.message, failure)
    }

    // Forms must not follow a re-login, even when the new account has the same user ID.
    internal suspend fun <Body : Any, T> authenticated(
        owner: SessionOwner,
        request: suspend (AccountSession) -> Response<Body>,
        decode: (Body) -> T
    ): Result<T> = authenticated(owner.currentUserId(), { session ->
        check(session.version == owner.version) { "当前账号已切换，请重新打开页面" }
        request(session)
    }, decode)

    internal suspend fun protobufCommand(
        owner: SessionOwner,
        failure: String,
        request: suspend (AccountSession) -> Response<ResponseBody>
    ): Result<Unit> = protobuf(owner, request, ThinResponse.parser()) { response ->
        requireSuccess(response.header.codeValue, response.header.message, failure)
    }

    internal suspend fun <Wire : MessageLite, T> protobuf(
        owner: SessionOwner,
        request: suspend (AccountSession) -> Response<ResponseBody>,
        parser: Parser<Wire>,
        decode: (Wire) -> T
    ): Result<T> = authenticated(owner, request) { body ->
        decode(parser.parseFrom(body.byteStream()))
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
    ): Result<T> {
        val session = try {
            storage.session(expectedUserId)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            return Result.failure(failure)
        }
        return execute({ request(session) }, decode) {
            check(storage.isCurrent(session)) { "当前账号已切换" }
        }
    }

    private suspend fun <Body : Any, T> execute(
        request: suspend () -> Response<Body>,
        decode: (Body) -> T,
        validate: () -> Unit = {}
    ): Result<T> = try {
        withContext(Dispatchers.IO) {
            ensureActive()
            val response = request()
            if (!response.isSuccessful) {
                response.errorBody()?.close()
                error("请求失败: HTTP ${response.code()}")
            }
            val body = requireNotNull(response.body()) { "响应体为空" }
            val result = try {
                ensureActive()
                validate()
                decode(body)
            } finally {
                (body as? java.io.Closeable)?.close()
            }
            ensureActive()
            validate()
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
