package com.yhchat.canary.data.endpoint.user

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.model.ApiStatus
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag
import javax.inject.Inject

class ChangeEmail @Inject constructor(private val client: YhClient) {
    internal interface Api {
        @POST("v1/user/change-email-check")
        suspend fun call(@Tag session: AccountSession, @Body body: Map<String, String>): Response<ApiStatus>
    }

    private val api = client.endpoint(Api::class.java)
    private val ownerVersion = client.sessionVersion()

    suspend operator fun invoke(email: String, captcha: String): Result<Unit> =
        client.command(null, "邮箱修改失败") { session ->
            check(session.version == ownerVersion) { "当前账号已切换，请重新打开页面" }
            api.call(session, mapOf("email" to email, "captcha" to captcha))
        }
}
