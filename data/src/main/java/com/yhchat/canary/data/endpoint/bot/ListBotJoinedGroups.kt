package com.yhchat.canary.data.endpoint.bot

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.protobufBody
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.BotUsageGroup
import com.yhchat.canary.data.model.BotUsagePage
import com.yhchat.canary.proto.yh.JoinGroupListRequest
import com.yhchat.canary.proto.yh.JoinGroupListResponse
import javax.inject.Inject
import okhttp3.RequestBody
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag

class ListBotJoinedGroups @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal interface Api {
        @POST("v1/bot/join-group-list")
        suspend fun call(@Tag session: AccountSession, @Body request: RequestBody): Response<ResponseBody>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(
        botId: String,
        page: Int = 1,
        size: Int = 20,
        keywords: String = ""
    ): Result<BotUsagePage<BotUsageGroup>> = client.protobuf(owner, { session ->
        val request = JoinGroupListRequest.newBuilder()
            .setBotId(botId)
            .setKeywords(keywords)
            .setData(JoinGroupListRequest.Data.newBuilder().setPage(page).setSize(size).build())
            .build()
        api.call(session, request.protobufBody())
    }, JoinGroupListResponse.parser()) { response ->
        requireSuccess(response.header.codeValue, response.header.message, "获取群聊列表失败")
        BotUsagePage(
            items = response.groupList.map { BotUsageGroup(it.id, it.name, it.avatarUrl) },
            total = response.total
        )
    }
}
