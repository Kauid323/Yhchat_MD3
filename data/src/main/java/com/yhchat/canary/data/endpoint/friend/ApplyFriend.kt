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
import javax.inject.Inject

class ApplyFriend @Inject constructor(private val client: YhClient, private val owner: SessionOwner) {
    internal data class Request(
        @SerializedName("chatId") val chatId: String,
        @SerializedName("chatType") val chatType: Int,
        @SerializedName("remark") val remark: String
    )

    internal interface Api {
        @POST("v1/friend/apply")
        suspend fun call(@Tag session: AccountSession, @Body body: Request): Response<ApiStatus>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(
        chatId: String,
        chatType: Int,
        remark: String = "",
        expectedUserId: String? = null
    ): Result<Unit> = client.command(owner, "申请失败") { session ->
        check(expectedUserId == null || expectedUserId == session.userId) { "当前账号已切换" }
        api.call(session, Request(chatId, chatType, remark))
    }
}
