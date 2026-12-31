package com.yhchat.canary.data.endpoint.bot

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.protobufBody
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.proto.bot.bot_stop
import com.yhchat.canary.proto.bot.bot_stop_send
import okhttp3.RequestBody
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag
import javax.inject.Inject

class SetBotStopped @Inject constructor(private val client: YhClient, private val owner: SessionOwner) {
    internal interface Api {
        @POST("v1/bot/stop-bot")
        suspend fun call(@Tag session: AccountSession, @Body body: RequestBody): Response<ResponseBody>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(botId: String, stopped: Boolean): Result<Unit> =
        client.protobuf(owner, { session ->
            val body = bot_stop_send.newBuilder().setBotId(botId)
                .setOperation(if (stopped) 1L else 0L).build()
            api.call(session, body.protobufBody())
        }, bot_stop.parser()) { result ->
            check(result.hasStatus()) { "服务器响应缺少操作状态，无法确认操作结果" }
            requireSuccess(result.status.code, result.status.msg, "机器人操作失败（状态码 ${result.status.code}）")
        }
}
