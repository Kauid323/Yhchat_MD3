package com.yhchat.canary.data.endpoint.bot

import com.yhchat.canary.data.api.BotGroupPermissionEditRequest
import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.model.ApiStatus
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag
import javax.inject.Inject

/** POST /v1/bot/group-permission-edit */
class EditBotGroupPermission @Inject constructor(private val client: YhClient) {
    internal interface Api {
        @POST("v1/bot/group-permission-edit")
        suspend fun call(
            @Tag session: AccountSession,
            @Body body: BotGroupPermissionEditRequest
        ): Response<ApiStatus>
    }

    private val api = client.endpoint(Api::class.java)
    private val version = client.sessionVersion()

    suspend operator fun invoke(
        groupId: String,
        botId: String,
        permissions: Map<String, Boolean>
    ): Result<Unit> = client.command(null, "更新机器人权限失败") { session ->
        check(session.version == version) { "当前账号已切换，请重新打开页面" }
        api.call(session, BotGroupPermissionEditRequest(botId, groupId, permissions))
    }
}
