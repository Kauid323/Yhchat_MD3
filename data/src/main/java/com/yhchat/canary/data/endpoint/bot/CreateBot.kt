package com.yhchat.canary.data.endpoint.bot

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.protobufBody
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.proto.yh.CreateBotRequest
import com.yhchat.canary.proto.yh.CreateBotResponse
import javax.inject.Inject
import okhttp3.RequestBody
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag

class CreateBot @Inject constructor(private val client: YhClient) {
    internal interface Api {
        @POST("v1/bot/create-bot")
        suspend fun call(@Tag session: AccountSession, @Body body: RequestBody): Response<ResponseBody>
    }

    private val api = client.endpoint(Api::class.java)
    private val version = client.sessionVersion()

    suspend operator fun invoke(
        name: String, introduction: String, avatarUrl: String, isPrivate: Boolean
    ): Result<String> = client.protobuf(null, { session ->
        check(session.version == version) { "当前账号已切换，请重新打开页面" }
        val request = CreateBotRequest.newBuilder()
            .setName(name)
            .setIntroduction(introduction)
            .setAvatarUrl(avatarUrl)
            .setPrivate(isPrivate)
            .build()
        api.call(session, request.protobufBody())
    }, CreateBotResponse.parser()) { response ->
        requireSuccess(response.header.codeValue, response.header.message, "创建机器人失败")
        response.data.botId
    }
}
