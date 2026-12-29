package com.yhchat.canary.data.endpoint.bot

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.model.BotInfo
import com.yhchat.canary.data.model.BotInfoResponse
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import javax.inject.Inject

class GetPublicBotInfo @Inject constructor(private val client: YhClient) {
    internal interface Api {
        @POST("v1/bot/bot-info")
        suspend fun call(@Body body: Map<String, String>): Response<BotInfoResponse>
    }

    private val api = client.publicWebEndpoint(Api::class.java)

    suspend operator fun invoke(botId: String): Result<BotInfo> =
        client.publicWeb({ api.call(mapOf("botId" to botId)) }) { reply ->
            requireSuccess(reply.code, reply.msg, "获取机器人信息失败")
            requireNotNull(reply.data?.bot) { "未返回机器人信息" }
        }
}
