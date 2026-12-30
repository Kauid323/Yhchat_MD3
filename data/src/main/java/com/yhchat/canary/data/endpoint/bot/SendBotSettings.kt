package com.yhchat.canary.data.endpoint.bot

import com.google.gson.JsonObject
import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.model.ApiStatus
import com.yhchat.canary.data.model.BotSettingSubmit
import com.yhchat.canary.data.model.BotSettingSubmitter
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag
import javax.inject.Inject

/** POST /v1/bot/send-setting-json */
class SendBotSettings @Inject constructor(private val client: YhClient) {
    internal interface Api {
        @POST("v1/bot/send-setting-json")
        suspend fun call(@Tag session: AccountSession, @Body body: JsonObject): Response<ApiStatus>
    }

    private val api = client.endpoint(Api::class.java)
    private val version = client.sessionVersion()

    suspend operator fun invoke(
        botId: String,
        groupId: String,
        items: List<BotSettingSubmit>
    ): Result<Unit> = client.authenticated(null, { session ->
        check(session.version == version) { "当前账号已切换，请重新打开页面" }
        api.call(session, BotSettingSubmitter.buildRequest(botId, groupId, items))
    }) { body ->
        requireSuccess(body.code, body.message, "保存机器人设置失败")
    }
}
