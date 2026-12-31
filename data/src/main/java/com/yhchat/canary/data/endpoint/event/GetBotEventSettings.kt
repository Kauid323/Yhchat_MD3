package com.yhchat.canary.data.endpoint.event

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.BotEventSettings
import com.yhchat.canary.data.model.BotEventSettingsResponse
import com.yhchat.canary.data.model.BotIdRequest
import javax.inject.Inject
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag

class GetBotEventSettings @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal interface Api {
        @POST("v1/event/list")
        suspend fun call(@Tag session: AccountSession, @Body request: BotIdRequest): Response<BotEventSettingsResponse>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(botId: String): Result<BotEventSettings?> = client.authenticated(owner, { session ->
        api.call(session, BotIdRequest(botId))
    }) { body ->
        requireSuccess(body.code, body.msg, "加载订阅设置失败")
        body.data?.list
    }
}
