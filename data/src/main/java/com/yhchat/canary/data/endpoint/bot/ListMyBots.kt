package com.yhchat.canary.data.endpoint.bot

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.CreatedBot
import com.yhchat.canary.data.model.MyBotListResponse
import javax.inject.Inject
import retrofit2.Response
import retrofit2.http.POST
import retrofit2.http.Tag

class ListMyBots @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal interface Api {
        @POST("v1/bot/bot-group-list")
        suspend fun call(@Tag session: AccountSession): Response<MyBotListResponse>
    }

    private val api = client.authenticatedWebEndpoint(Api::class.java)

    // Only the settings flow needs the connection details. Never expose them to contacts.
    suspend operator fun invoke(): Result<List<Summary>> = fetch().map { bots ->
        bots.map { Summary(it.botId, it.nickname, it.avatarUrl) }
    }

    data class Summary(val botId: String, val nickname: String, val avatarUrl: String)

    internal suspend fun fetch(): Result<List<CreatedBot>> = client.authenticated(owner, api::call) { body ->
        requireSuccess(body.code, body.message, "获取机器人列表失败")
        body.data.list.bots.orEmpty()
    }
}
