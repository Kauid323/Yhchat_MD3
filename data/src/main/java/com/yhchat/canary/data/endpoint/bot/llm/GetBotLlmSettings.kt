package com.yhchat.canary.data.endpoint.bot.llm

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.BotIdRequest
import com.yhchat.canary.data.model.BotLlmSettingData
import com.yhchat.canary.data.model.BotLlmSettingRefResponse
import javax.inject.Inject
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag

class GetBotLlmSettings @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal interface Api {
        @POST("v1/bot/llm/llm-setting-ref-info")
        suspend fun call(@Tag session: AccountSession, @Body request: BotIdRequest): Response<BotLlmSettingRefResponse>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(botId: String): Result<BotLlmSettingData> = client.authenticated(owner, { session ->
        api.call(session, BotIdRequest(botId))
    }) { body ->
        requireSuccess(body.code, body.msg, "获取大模型配置失败")
        requireNotNull(body.data) { "大模型配置为空" }
    }
}
