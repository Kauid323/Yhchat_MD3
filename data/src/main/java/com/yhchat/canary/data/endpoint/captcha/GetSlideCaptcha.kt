package com.yhchat.canary.data.endpoint.captcha

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.model.SlideCaptchaData
import com.yhchat.canary.data.model.SlideCaptchaResponse
import retrofit2.Response
import retrofit2.http.Headers
import retrofit2.http.POST
import javax.inject.Inject

class GetSlideCaptcha @Inject constructor(private val client: YhClient) {
    internal interface Api {
        // Empty POST, but the server still requires the JSON content type.
        @POST("v1/captcha/get")
        @Headers("Content-Type: application/json")
        suspend fun call(): Response<SlideCaptchaResponse>
    }

    private val api = client.loginEndpoint(Api::class.java)

    suspend operator fun invoke(): Result<SlideCaptchaData> = client.beforeLogin({ api.call() }) {
        requireSuccess(it.code, it.message, "获取滑块验证码失败")
        requireNotNull(it.data) { "滑块验证码为空" }
    }
}
