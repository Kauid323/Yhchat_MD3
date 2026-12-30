package com.yhchat.canary.data.endpoint.bot

import com.yhchat.canary.data.api.BotUserSettingsGetRequest
import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.model.BotSettingItem
import com.yhchat.canary.data.model.BotSettingsResponse
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag
import javax.inject.Inject

/** POST /v1/bot/get-user-settings-json */
class GetBotUserSettings @Inject constructor(private val client: YhClient) {
    internal interface Api {
        @POST("v1/bot/get-user-settings-json")
        suspend fun call(@Tag session: AccountSession, @Body body: BotUserSettingsGetRequest): Response<BotSettingsResponse>
    }

    private val api = client.endpoint(Api::class.java)
    private val version = client.sessionVersion()

    suspend operator fun invoke(botId: String, groupId: String): Result<List<BotSettingItem>> =
        client.authenticated(null, { session ->
            check(session.version == version) { "当前账号已切换，请重新打开页面" }
            api.call(session, BotUserSettingsGetRequest(botId = botId, chatId = groupId))
        }) { body ->
            requireSuccess(body.code, body.msg, "获取机器人设置失败")
            body.data?.settingsJson.orEmpty()
        }
}
