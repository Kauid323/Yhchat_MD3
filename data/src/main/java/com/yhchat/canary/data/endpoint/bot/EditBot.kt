package com.yhchat.canary.data.endpoint.bot

import com.google.gson.annotations.SerializedName
import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.BaseResponse
import javax.inject.Inject
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag

class EditBot @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal data class Request(
        @SerializedName("botId") val botId: String,
        @SerializedName("nickname") val nickname: String,
        @SerializedName("introduction") val introduction: String,
        @SerializedName("avatarUrl") val avatarUrl: String,
        @SerializedName("private") val visibility: Int
    )

    internal interface Api {
        @POST("v1/bot/web-edit-bot")
        suspend fun call(@Tag session: AccountSession, @Body request: Request): Response<BaseResponse>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(
        botId: String,
        nickname: String,
        introduction: String,
        avatarUrl: String,
        isPrivate: Boolean
    ): Result<Unit> = client.authenticated(owner, { session ->
        api.call(session, Request(botId, nickname, introduction, avatarUrl, if (isPrivate) 1 else 0))
    }) { response ->
        requireSuccess(response.code, response.message, "编辑机器人信息失败")
    }
}
