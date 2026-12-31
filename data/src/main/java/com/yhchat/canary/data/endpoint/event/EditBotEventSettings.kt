package com.yhchat.canary.data.endpoint.event

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.BaseResponse
import com.yhchat.canary.data.model.BotEventEditRequest
import javax.inject.Inject
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag

enum class BotEvent {
    MessageReceiveNormal,
    MessageReceiveInstruction,
    BotFollowed,
    BotUnfollowed,
    GroupJoin,
    GroupLeave,
    BotSetting
}

class EditBotEventSettings @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal interface Api {
        @POST("v1/event/edit")
        suspend fun call(@Tag session: AccountSession, @Body request: BotEventEditRequest): Response<BaseResponse>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(botId: String, event: BotEvent, enabled: Boolean): Result<Unit> =
        client.authenticated(owner, { session ->
            val value = if (enabled) 1 else 0
            val request = when (event) {
                BotEvent.MessageReceiveNormal -> BotEventEditRequest(botId, messageReceiveNormal = value, typ = "messageReceiveNormal")
                BotEvent.MessageReceiveInstruction -> BotEventEditRequest(botId, messageReceiveInstruction = value, typ = "messageReceiveInstruction")
                BotEvent.BotFollowed -> BotEventEditRequest(botId, botFollowed = value, typ = "botFollowed")
                BotEvent.BotUnfollowed -> BotEventEditRequest(botId, botUnfollowed = value, typ = "botUnfollowed")
                BotEvent.GroupJoin -> BotEventEditRequest(botId, groupJoin = value, typ = "groupJoin")
                BotEvent.GroupLeave -> BotEventEditRequest(botId, groupLeave = value, typ = "groupLeave")
                BotEvent.BotSetting -> BotEventEditRequest(botId, botSetting = value, typ = "botSetting")
            }
            api.call(session, request)
        }) { body ->
            requireSuccess(body.code, body.message, "更新订阅设置失败")
        }
}
