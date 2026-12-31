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

class EditBotSubscribedLink @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal interface Api {
        @POST("v1/bot/edit-subscribed-link")
        suspend fun call(@Tag session: AccountSession, @Body request: Request): Response<BaseResponse>
    }

    private val api = client.endpoint(Api::class.java)

    internal data class Request(
        @SerializedName("botId") val botId: String,
        @SerializedName("link") val link: String,
        @SerializedName("subscribeType") val subscribeType: Int
    )

    suspend operator fun invoke(botId: String, link: String, websocket: Boolean): Result<Unit> =
        client.authenticated(owner, { session ->
            api.call(session, Request(botId, link, if (websocket) 1 else 0))
        }) { body ->
            requireSuccess(body.code, body.message, "保存订阅地址失败")
        }
}
