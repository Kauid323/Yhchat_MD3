package com.yhchat.canary.data.endpoint.bot.llm

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.BotLlmRefParamItem
import com.yhchat.canary.data.model.BotLlmRefParamsResponse
import com.yhchat.canary.data.model.StickyOperationRequest
import javax.inject.Inject
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag

class GetBotLlmRefParams @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal interface Api {
        @POST("v1/bot/llm/llm-setting-ref-params")
        suspend fun call(@Tag session: AccountSession, @Body request: StickyOperationRequest): Response<BotLlmRefParamsResponse>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(chatId: String, chatType: Int): Result<List<BotLlmRefParamItem>> = client.authenticated(owner, { session ->
        api.call(session, StickyOperationRequest(chatId = chatId, chatType = chatType))
    }) { body ->
        requireSuccess(body.code, body.msg, "获取机器人参数失败")
        body.data?.list.orEmpty()
    }
}
