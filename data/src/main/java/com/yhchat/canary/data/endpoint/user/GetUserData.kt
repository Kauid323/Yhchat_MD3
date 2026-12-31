package com.yhchat.canary.data.endpoint.user

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.UserData
import com.yhchat.canary.data.model.UserDataResponse
import javax.inject.Inject
import retrofit2.Response
import retrofit2.http.POST
import retrofit2.http.Tag

class GetUserData @Inject constructor(private val client: YhClient, private val owner: SessionOwner) {
    internal interface Api {
        @POST("v1/user/get-user-data")
        suspend fun call(@Tag session: AccountSession): Response<UserDataResponse>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(): Result<UserData> =
        client.authenticated(owner, api::call) { body ->
            requireSuccess(body.code, body.msg, "获取个人信息失败")
            requireNotNull(body.data?.data) { "响应缺少个人信息" }
        }
}
