package com.yhchat.canary.data.endpoint.friend

import com.google.gson.annotations.SerializedName
import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.ApiStatus
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag

internal class SetNoNotify(private val client: YhClient) {
    data class Request(
        @SerializedName("chatId") val chatId: String,
        @SerializedName("noNotify") val noNotify: Int
    )

    interface Api {
        @POST("v1/friend/no-notify")
        suspend fun call(@Tag session: AccountSession, @Body body: Request): Response<ApiStatus>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(chatId: String, enabled: Boolean, owner: SessionOwner): Result<Unit> =
        client.command(owner, "设置免打扰失败") { session ->
            api.call(session, Request(chatId, if (enabled) 1 else 0))
        }
}
