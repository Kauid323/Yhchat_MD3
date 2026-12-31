package com.yhchat.canary.data.endpoint.bot

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.BotIdRequest
import com.yhchat.canary.data.model.ResetBotTokenResponse
import javax.inject.Inject
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag

class ResetBotToken @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal interface Api {
        @POST("v1/bot/reset-bot-token")
        suspend fun call(@Tag session: AccountSession, @Body request: BotIdRequest): Response<ResetBotTokenResponse>
    }

    private val api = client.endpoint(Api::class.java)

    internal suspend operator fun invoke(botId: String): Result<String> = client.authenticated(owner, { session ->
        api.call(session, BotIdRequest(botId))
    }) { body ->
        requireSuccess(body.code, body.msg, "重置失败")
        requireNotNull(body.data?.token?.takeIf { it.isNotBlank() }) { "未返回新的机器人凭据" }
    }
}
