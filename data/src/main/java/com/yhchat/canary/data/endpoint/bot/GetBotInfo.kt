package com.yhchat.canary.data.endpoint.bot

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.protobufBody
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.BotProfile
import com.yhchat.canary.proto.yh.BotInfoRequest
import com.yhchat.canary.proto.yh.BotInfoResponse
import javax.inject.Inject
import okhttp3.RequestBody
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag

class GetBotInfo @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal interface Api {
        @POST("v1/bot/bot-info")
        suspend fun call(@Tag session: AccountSession, @Body body: RequestBody): Response<ResponseBody>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(botId: String): Result<BotProfile> = client.protobuf(owner, { session ->
        val request = BotInfoRequest.newBuilder().setId(botId).build()
        api.call(session, request.protobufBody())
    }, BotInfoResponse.parser()) { response ->
        requireSuccess(response.header.codeValue, response.header.message, "获取机器人信息失败")
        check(response.hasData()) { "机器人信息为空" }
        val bot = response.data
        BotProfile(
            botId = bot.botId,
            name = bot.botName,
            nameId = bot.botNameId,
            avatarUrl = bot.botAvatar,
            avatarId = bot.botAvatarId,
            introduction = bot.botDescription,
            createBy = bot.createBy,
            createTime = bot.createTime,
            headcount = bot.headcount,
            isPrivate = bot.getPrivate() == 1,
            stopped = bot.getIsStop() != 0L,
            alwaysAgree = bot.alwaysAgree == 1L,
            doNotDisturb = bot.noNotify == 1,
            pinned = bot.getIsSticky() == 1L,
            groupLimit = bot.groupLimit == 1L
        )
    }
}
