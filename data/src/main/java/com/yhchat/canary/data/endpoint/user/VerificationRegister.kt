package com.yhchat.canary.data.endpoint.user

import com.yhchat.canary.data.core.network.PendingLogin
import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.model.LoginResponse
import com.yhchat.canary.data.model.RegisterRequest
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import javax.inject.Inject

class VerificationRegister @Inject constructor(private val client: YhClient) {
    internal interface Api {
        @POST("v1/user/verification-register")
        suspend fun call(@Body request: RegisterRequest): Response<LoginResponse>
    }

    private val api = client.loginEndpoint(Api::class.java)

    internal suspend operator fun invoke(
        mobile: String, captcha: String, deviceId: String, nickname: String, inviteCode: String
    ): Result<PendingLogin> = client.signIn {
        api.call(RegisterRequest(mobile, captcha, deviceId, nickname = nickname, inviteCode = inviteCode))
    }
}
