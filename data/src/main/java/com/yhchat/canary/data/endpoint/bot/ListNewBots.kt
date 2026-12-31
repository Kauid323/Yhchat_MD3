package com.yhchat.canary.data.endpoint.bot

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.BotNewItem
import com.yhchat.canary.data.model.BotNewListResponse
import javax.inject.Inject
import retrofit2.Response
import retrofit2.http.POST
import retrofit2.http.Tag

class ListNewBots @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal interface Api {
        @POST("v1/bot/new-list")
        suspend fun call(@Tag session: AccountSession): Response<BotNewListResponse>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(): Result<List<BotNewItem>> =
        client.authenticated(owner, { session ->
            api.call(session)
        }) { response ->
            requireSuccess(response.code, response.msg, "获取商店机器人失败")
            response.data?.bots.orEmpty()
        }
}
