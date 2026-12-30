package com.yhchat.canary.data.endpoint.bot

import com.yhchat.canary.data.api.BotGroupPermissionData
import com.yhchat.canary.data.api.BotGroupPermissionGetRequest
import com.yhchat.canary.data.api.BotGroupPermissionGetResponse
import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag
import javax.inject.Inject

/** POST /v1/bot/group-permission-get */
class GetBotGroupPermission @Inject constructor(private val client: YhClient) {
    internal interface Api {
        @POST("v1/bot/group-permission-get")
        suspend fun call(
            @Tag session: AccountSession,
            @Body body: BotGroupPermissionGetRequest
        ): Response<BotGroupPermissionGetResponse>
    }

    private val api = client.endpoint(Api::class.java)
    private val version = client.sessionVersion()

    suspend operator fun invoke(groupId: String, botId: String): Result<BotGroupPermissionData> =
        client.authenticated(null, { session ->
            check(session.version == version) { "当前账号已切换，请重新打开页面" }
            api.call(session, BotGroupPermissionGetRequest(botId, groupId))
        }) { body ->
            requireSuccess(body.code, body.msg, "获取机器人权限失败")
            checkNotNull(body.data) { "缺少机器人权限数据" }
        }
}
