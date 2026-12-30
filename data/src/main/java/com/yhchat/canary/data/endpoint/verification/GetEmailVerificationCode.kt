package com.yhchat.canary.data.endpoint.verification

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.model.ApiStatus
import com.yhchat.canary.data.model.EmailVerificationRequest
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import javax.inject.Inject

class GetEmailVerificationCode @Inject constructor(private val client: YhClient) {
    internal interface Api {
        @POST("v1/verification/get-email-verification-code")
        suspend fun call(@Body body: EmailVerificationRequest): Response<ApiStatus>
    }

    private val api = client.loginEndpoint(Api::class.java)

    suspend operator fun invoke(email: String, code: String, id: String): Result<Unit> =
        client.beforeLogin({ api.call(EmailVerificationRequest(email, code, id)) }) {
            requireSuccess(it.code, it.message, "获取邮箱验证码失败")
        }
}
