package com.yhchat.canary.data.endpoint.verification

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.model.ApiStatus
import com.yhchat.canary.data.model.SlideSmsCaptchaRequest
import com.yhchat.canary.data.model.SmsCaptchaRequest
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import javax.inject.Inject

class GetVerificationCode @Inject constructor(private val client: YhClient) {
    internal interface Api {
        @POST("v1/verification/get-verification-code")
        suspend fun image(@Body request: SmsCaptchaRequest): Response<ApiStatus>

        @POST("v1/verification/get-verification-code")
        suspend fun slide(@Body request: SlideSmsCaptchaRequest): Response<ApiStatus>
    }

    private val api = client.loginEndpoint(Api::class.java)

    suspend fun image(mobile: String, code: String, id: String): Result<Unit> =
        send { api.image(SmsCaptchaRequest(mobile, code, id)) }

    suspend fun slide(mobile: String, id: String, x: Int): Result<Unit> =
        send { api.slide(SlideSmsCaptchaRequest(mobile, "yhchat canary 21.7 dev", id = id, x = x)) }

    private suspend fun send(request: suspend () -> Response<ApiStatus>) = client.beforeLogin(request) {
        requireSuccess(it.code, it.message, "获取短信验证码失败")
    }
}
