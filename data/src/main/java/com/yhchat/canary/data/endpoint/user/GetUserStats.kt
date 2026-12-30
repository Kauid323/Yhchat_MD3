package com.yhchat.canary.data.endpoint.user

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.model.UserStatsData
import com.yhchat.canary.data.model.UserStatsResponse
import javax.inject.Inject
import retrofit2.Response
import retrofit2.http.POST
import retrofit2.http.Tag

class GetUserStats @Inject constructor(private val client: YhClient) {
    internal interface Api {
        @POST("v1/user/invite/invite-progress")
        suspend fun call(@Tag session: AccountSession): Response<UserStatsResponse>
    }

    private val api = client.endpoint(Api::class.java)
    private val version = client.sessionVersion()

    suspend operator fun invoke(): Result<UserStatsData> =
        client.authenticated(null, { session ->
            check(session.version == version) { "当前账号已切换" }
            api.call(session)
        }) { body ->
            requireSuccess(body.code, body.msg, "获取统计数据失败")
            requireNotNull(body.data) { "响应缺少统计数据" }
        }
}
