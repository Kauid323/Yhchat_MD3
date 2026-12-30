package com.yhchat.canary.data.endpoint.instruction

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.model.BotInstruction
import com.yhchat.canary.data.model.BotInstructionListResponse
import com.yhchat.canary.data.model.BotInstructionRequest
import javax.inject.Inject
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag

class GetInstructionList @Inject constructor(private val client: YhClient) {
    internal interface Api {
        @POST("v1/instruction/web-list")
        suspend fun call(
            @Tag session: AccountSession,
            @Body request: BotInstructionRequest
        ): Response<BotInstructionListResponse>
    }

    private val api = client.endpoint(Api::class.java)
    private val version = client.sessionVersion()

    suspend operator fun invoke(botId: String): Result<List<BotInstruction>> =
        client.authenticated(null, { session ->
            check(session.version == version) { "当前账号已切换，请重新打开页面" }
            api.call(session, BotInstructionRequest(botId))
        }) { body ->
            requireSuccess(body.code, body.msg, "获取机器人指令失败")
            body.data?.list.orEmpty()
        }
}
