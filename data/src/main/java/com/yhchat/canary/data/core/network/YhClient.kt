package com.yhchat.canary.data.core.network

import android.content.Context
import com.yhchat.canary.data.api.ApiService
import com.yhchat.canary.data.local.SecureTokenStorage
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import retrofit2.Response
import javax.inject.Inject

/** Credentials are scoped to one request and never flow into UI or domain models. */
class YhClient @Inject constructor(
    private val api: ApiService,
    @ApplicationContext private val context: Context
) {
    internal suspend fun <Body : Any, T> authenticated(
        expectedUserId: String?,
        request: suspend ApiService.(String) -> Response<Body>,
        decode: (Body) -> T
    ): Result<T> = withContext(Dispatchers.IO) {
        try {
            val storage = SecureTokenStorage.getInstance(context)
            val session = storage.session(expectedUserId)
            val response = api.request(session.token)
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
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            Result.failure(failure)
        }
    }
}
