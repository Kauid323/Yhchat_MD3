package com.yhchat.canary.data.endpoint.user

import com.yhchat.canary.data.core.network.PendingLogin
import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.model.LoginRequest
import com.yhchat.canary.data.model.LoginResponse
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import javax.inject.Inject

class VerificationLogin @Inject constructor(private val client: YhClient) {
    internal interface Api {
        @POST("v1/user/verification-login")
        suspend fun call(@Body request: LoginRequest): Response<LoginResponse>
    }

    private val api = client.loginEndpoint(Api::class.java)

    internal suspend operator fun invoke(mobile: String, captcha: String, deviceId: String): Result<PendingLogin> =
        client.signIn {
            api.call(LoginRequest(mobile = mobile, captcha = captcha, deviceId = deviceId, platform = "yhchat canary 21.7 dev"))
        }
}
