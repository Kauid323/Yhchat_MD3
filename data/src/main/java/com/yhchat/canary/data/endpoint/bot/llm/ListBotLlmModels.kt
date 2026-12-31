package com.yhchat.canary.data.endpoint.bot.llm

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.BotLlmGroup
import com.yhchat.canary.data.model.BotLlmSettingListResponse
import javax.inject.Inject
import retrofit2.Response
import retrofit2.http.POST
import retrofit2.http.Tag

class ListBotLlmModels @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal interface Api {
        @POST("v1/bot/llm/llm-setting-list")
        suspend fun call(@Tag session: AccountSession): Response<BotLlmSettingListResponse>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(): Result<List<BotLlmGroup>> = client.authenticated(owner, { session ->
        api.call(session)
    }) { body ->
        requireSuccess(body.code, body.msg, "获取模型列表失败")
        body.data?.list.orEmpty()
    }
}
