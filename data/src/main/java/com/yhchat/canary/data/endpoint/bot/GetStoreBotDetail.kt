package com.yhchat.canary.data.endpoint.bot

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.BotDetailData
import com.yhchat.canary.data.model.BotDetailRequest
import com.yhchat.canary.data.model.BotDetailResponse
import javax.inject.Inject
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag

class GetStoreBotDetail @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal interface Api {
        @POST("v1/bot/bot-detail")
        suspend fun call(@Tag session: AccountSession, @Body request: BotDetailRequest): Response<BotDetailResponse>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(botId: String): Result<BotDetailData> =
        client.authenticated(owner, { session ->
            api.call(session, BotDetailRequest(id = botId))
        }) { response ->
            requireSuccess(response.code, response.msg, "获取机器人详情失败")
            requireNotNull(response.data) { "机器人详情为空" }
        }
}
