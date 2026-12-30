package com.yhchat.canary.data.endpoint.group

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.model.ApiStatus
import com.yhchat.canary.data.model.RemoveGroupBotRequest
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag
import javax.inject.Inject

/** POST /v1/group/remove-bot */
class RemoveGroupBot @Inject constructor(private val client: YhClient) {
    internal interface Api {
        @POST("v1/group/remove-bot")
        suspend fun call(@Tag session: AccountSession, @Body body: RemoveGroupBotRequest): Response<ApiStatus>
    }

    private val api = client.endpoint(Api::class.java)
    private val version = client.sessionVersion()

    suspend operator fun invoke(botId: String, groupId: String): Result<Unit> =
        client.command(null, "移除机器人失败") { session ->
            check(session.version == version) { "当前账号已切换，请重新打开页面" }
            api.call(session, RemoveGroupBotRequest(groupId, botId))
        }
}
