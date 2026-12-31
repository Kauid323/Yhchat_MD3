package com.yhchat.canary.data.endpoint.bot.llm

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.BaseResponse
import com.yhchat.canary.data.model.BotLlmSaveRequest
import javax.inject.Inject
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag

class SaveBotLlmSettings @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal interface Api {
        @POST("v1/bot/llm/llm-save")
        suspend fun call(@Tag session: AccountSession, @Body request: BotLlmSaveRequest): Response<BaseResponse>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(request: BotLlmSaveRequest): Result<Unit> = client.authenticated(owner, { session ->
        api.call(session, request)
    }) { body ->
        requireSuccess(body.code, body.message, "保存失败")
    }
}
