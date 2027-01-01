package com.yhchat.canary.data.endpoint.group

import com.google.gson.annotations.SerializedName
import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.ApiStatus
import javax.inject.Inject
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag

class SetMessageBlock @Inject constructor(private val client: YhClient) {
    internal data class Request(
        @SerializedName("senderId") val senderId: String,
        @SerializedName("blocked") val blocked: Boolean
    )

    internal interface Api {
        @POST("v1/group/set-message-block")
        suspend fun call(@Tag session: AccountSession, @Body body: Request): Response<ApiStatus>
    }

    private val api by lazy { client.endpoint(Api::class.java) }

    internal suspend operator fun invoke(owner: SessionOwner, senderId: String, blocked: Boolean): Result<Unit> =
        client.command(owner, "设置消息屏蔽失败") { session ->
            api.call(session, Request(senderId, blocked))
        }
}
