package com.yhchat.canary.data.endpoint.group

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.protobufBody
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.model.GroupBot
import com.yhchat.canary.proto.yh.BotListRequest
import com.yhchat.canary.proto.yh.GroupBotResponse
import okhttp3.RequestBody
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag
import javax.inject.Inject

/** POST /v1/group/bot-list */
class ListGroupBots @Inject constructor(private val client: YhClient) {
    internal interface Api {
        @POST("v1/group/bot-list")
        suspend fun call(@Tag session: AccountSession, @Body body: RequestBody): Response<ResponseBody>
    }

    private val api = client.endpoint(Api::class.java)
    private val version = client.sessionVersion()

    suspend operator fun invoke(groupId: String): Result<List<GroupBot>> =
        client.protobuf(null, { session ->
            check(session.version == version) { "当前账号已切换，请重新打开页面" }
            val request = BotListRequest.newBuilder().setGroupId(groupId).build()
            api.call(session, request.protobufBody())
        }, GroupBotResponse.parser()) { response ->
            requireSuccess(response.header.codeValue, response.header.message, "获取群机器人列表失败")
            response.botList.map { bot ->
                GroupBot(
                    botId = bot.botId,
                    name = bot.botName,
                    avatarUrl = bot.botAvatar,
                    introduction = bot.botDescription,
                    headcount = bot.headcount,
                    hasSettings = bot.settingJson.isNotBlank()
                )
            }
        }
}
