package com.yhchat.canary.data.endpoint.bot

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.ApiStatus
import com.yhchat.canary.data.model.BotUsageRemoveFollowerRequest
import javax.inject.Inject
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag

class RemoveBotFollower @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal interface Api {
        @POST("v1/bot/remove-follower")
        suspend fun call(@Tag session: AccountSession, @Body request: BotUsageRemoveFollowerRequest): Response<ApiStatus>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(botId: String, userId: String): Result<Unit> =
        client.command(owner, "移除用户失败") { session ->
            api.call(session, BotUsageRemoveFollowerRequest(botId, userId))
        }
}
