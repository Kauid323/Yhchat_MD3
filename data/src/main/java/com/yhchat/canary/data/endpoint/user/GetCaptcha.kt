package com.yhchat.canary.data.endpoint.user

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.model.CaptchaData
import com.yhchat.canary.data.model.CaptchaResponse
import retrofit2.Response
import retrofit2.http.POST
import javax.inject.Inject

class GetCaptcha @Inject constructor(private val client: YhClient) {
    internal interface Api {
        @POST("v1/user/captcha")
        suspend fun call(): Response<CaptchaResponse>
    }

    private val api = client.loginEndpoint(Api::class.java)

    suspend operator fun invoke(): Result<CaptchaData> = client.beforeLogin({ api.call() }) {
        requireSuccess(it.code, it.message, "获取验证码失败")
        requireNotNull(it.data) { "验证码为空" }
    }
}
