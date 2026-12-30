package com.yhchat.canary.data.endpoint.user

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.model.ApiStatus
import com.yhchat.canary.data.model.ChangePasswordRequest
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import javax.inject.Inject

class ResetPassword @Inject constructor(private val client: YhClient) {
    internal interface Api {
        @POST("v1/user/forget-password")
        suspend fun call(@Body body: ChangePasswordRequest): Response<ApiStatus>
    }

    private val api = client.loginEndpoint(Api::class.java)

    suspend operator fun invoke(email: String, captcha: String, password: String): Result<Unit> =
        client.beforeLogin({ api.call(ChangePasswordRequest(email, captcha, password)) }) {
            requireSuccess(it.code, it.message, "更改密码失败")
        }
}
