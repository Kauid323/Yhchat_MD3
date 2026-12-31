package com.yhchat.canary.data.core.network

import android.content.Context
import com.google.protobuf.MessageLite
import com.google.protobuf.Parser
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

/** A storage capability is not a login credential. Only its public prefix goes to the region API. */
internal class UploadTicket(val value: String) {
    val accessKey = value.substringBefore(':', "")

    init {
        require(accessKey.matches(Regex("[A-Za-z0-9_-]{1,128}")) && value.all { it in '!'..'~' }) {
            "上传凭证格式错误"
        }
    }
}

/** Credentials are scoped to one request and never flow into UI or domain models. */
@Singleton
class YhClient @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val storage by lazy { SecureTokenStorage.getInstance(context) }
    private val retrofit by lazy { YhTransport.authenticatedRetrofit { storage.isCurrent(it) } }

    private val authenticatedWeb by lazy { YhTransport.authenticatedWebRetrofit { storage.isCurrent(it) } }

    internal fun <T : Any> authenticatedWebEndpoint(type: Class<T>): T = authenticatedWeb.create(type)

    private val weeklyDraw by lazy { YhTransport.weeklyDrawRetrofit { storage.isCurrent(it) } }

    internal fun <T : Any> weeklyDrawEndpoint(type: Class<T>): T = weeklyDraw.create(type)

    // The activity template may echo the account credential into inline JS and document.cookie.
    // Its native requests are authenticated here, never by the renderer.
    internal suspend fun weeklyDrawText(
        owner: SessionOwner,
        request: suspend (AccountSession) -> Response<ResponseBody>
    ): Result<String> = withSession(owner.currentUserId(), owner.version, request) { session, body ->
        body.string().replace(session.token, "")
    }

    internal fun currentUserId(): String? = storage.getUserId()

    // Pin long-lived forms to the login that opened them, without retaining its credential.
    internal fun sessionVersion(): Long = storage.version()

    // Long-lived services must rebind on each connection, not on singleton construction.
    internal fun activeOwner(userId: String): SessionOwner? {
        if (userId.isBlank()) return null
        val owner = SessionOwner(this)
        return owner.takeIf { sessionFor(it) != null && it.currentUserId() == userId }
    }

    internal fun sessionFor(owner: SessionOwner): AccountSession? {
        val id = owner.currentUserId() ?: return null
        return try {
            storage.session(id).takeIf { it.version == owner.version }
        } catch (_: IllegalStateException) {
            null
        }
    }

    internal fun <T : Any> endpoint(type: Class<T>): T = retrofit.create(type)

    /** Shared routes can return different JSON models depending on the requested projection. */
    internal fun <T : Any> decodeJson(body: ResponseBody, type: Class<T>): T =
        requireNotNull(retrofit.responseBodyConverter<T>(type, emptyArray()).convert(body)) { "响应体为空" }

    internal fun <T : Any> qiniuEndpoint(type: Class<T>): T = YhTransport.qiniuRetrofit.create(type)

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
    ): Result<UploadTicket> = authenticated(owner, request) { response ->
        requireSuccess(response.code, response.msg, "获取上传凭证失败")
        UploadTicket(requireNotNull(response.data?.token?.takeIf { it.isNotBlank() }) { "上传凭证为空" })
    }

    internal fun <T : Any> loginEndpoint(type: Class<T>): T = YhTransport.loginRetrofit.create(type)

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
    internal fun <T : Any> publicWebEndpoint(type: Class<T>): T = YhTransport.publicWebEndpoint(type)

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
    ): Result<T> = withSession(owner.currentUserId(), owner.version, request) { _, body -> decode(body) }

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
        decode(body.readProtobuf(parser))
    }

    internal suspend fun <Wire : MessageLite, T> protobuf(
        expectedUserId: String?,
        request: suspend (AccountSession) -> Response<ResponseBody>,
        parser: Parser<Wire>,
        decode: (Wire) -> T
    ): Result<T> = authenticated(expectedUserId, request) { body ->
        decode(body.readProtobuf(parser))
    }

    internal suspend fun <Body : Any, T> authenticated(
        expectedUserId: String?,
        request: suspend (AccountSession) -> Response<Body>,
        decode: (Body) -> T
    ): Result<T> = withSession(expectedUserId, null, request) { _, body -> decode(body) }

    private suspend fun <Body : Any, T> withSession(
        expectedUserId: String?,
        expectedVersion: Long?,
        request: suspend (AccountSession) -> Response<Body>,
        decode: (AccountSession, Body) -> T
    ): Result<T> {
        val session = try {
            storage.session(expectedUserId).also {
                check(expectedVersion == null || expectedUserId != null && it.version == expectedVersion) {
                    "当前账号已切换，请重新打开页面"
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            return Result.failure(failure)
        }
        return execute({ request(session) }, { decode(session, it) }) {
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
            val body = response.body()
            val result = try {
                ensureActive()
                validate()
                check(response.isSuccessful) { response.httpFailure() }
                decode(requireNotNull(body) { "响应体为空" })
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                throw response.safeFailure(failure)
            } finally {
                response.errorBody()?.close()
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
