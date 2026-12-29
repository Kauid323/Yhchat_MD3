package com.yhchat.canary.data.endpoint.user

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.model.UserHomepageInfo
import com.yhchat.canary.data.model.UserHomepageResponse
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Query
import javax.inject.Inject

class GetUserHomepage @Inject constructor(private val client: YhClient) {
    internal interface Api {
        @GET("v1/user/homepage")
        suspend fun call(@Query("userId") userId: String): Response<UserHomepageResponse>
    }

    private val api = client.publicWebEndpoint(Api::class.java)

    suspend operator fun invoke(userId: String): Result<UserHomepageInfo> =
        client.publicWeb({ api.call(userId) }) { reply ->
            requireSuccess(reply.code, reply.msg, "获取用户资料失败")
            requireNotNull(reply.data?.user) { "未返回用户资料" }
        }
}
