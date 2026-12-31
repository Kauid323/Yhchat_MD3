package com.yhchat.canary.data.endpoint.bot

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.BaseResponse
import com.yhchat.canary.data.model.BotIdRequest
import javax.inject.Inject
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag

class ResetBotLink @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal interface Api {
        @POST("v1/bot/bot-link-reset")
        suspend fun call(@Tag session: AccountSession, @Body request: BotIdRequest): Response<BaseResponse>
    }

    private val api = client.authenticatedWebEndpoint(Api::class.java)

    suspend operator fun invoke(botId: String): Result<Unit> = client.authenticated(owner, { session ->
        api.call(session, BotIdRequest(botId))
    }) { body ->
        requireSuccess(body.code, body.message, "恢复订阅链接失败")
    }
}
