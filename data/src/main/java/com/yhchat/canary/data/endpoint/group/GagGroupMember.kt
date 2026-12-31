package com.yhchat.canary.data.endpoint.group

import com.google.gson.annotations.SerializedName
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.model.ApiStatus
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag
import javax.inject.Inject

class GagGroupMember @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal data class Request(
        @SerializedName("groupId") val groupId: String,
        @SerializedName("userId") val userId: String,
        @SerializedName("gag") val seconds: Int
    )

    internal interface Api {
        @POST("v1/group/gag-member")
        suspend fun call(@Tag session: AccountSession, @Body body: Request): Response<ApiStatus>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(groupId: String, userId: String, seconds: Int): Result<Unit> =
        client.command(owner, "禁言群成员失败") { session ->
            api.call(session, Request(groupId, userId, seconds))
        }
}
