package com.yhchat.canary.data.endpoint.community.ba

import com.google.gson.annotations.SerializedName
import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.CommunityGroup
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag
import javax.inject.Inject

class ListBoardGroups @Inject constructor(private val client: YhClient, private val owner: SessionOwner) {
    internal data class Request(
        @SerializedName("baId") val boardId: Int,
        @SerializedName("size") val size: Int,
        @SerializedName("page") val page: Int
    )

    internal data class Reply(
        @SerializedName("code") val code: Int,
        @SerializedName("msg") val msg: String?,
        @SerializedName("data") val data: Page?
    )

    internal data class Page(@SerializedName("groups") val groups: List<CommunityGroup>?)

    internal interface Api {
        @POST("v1/community/ba/group-list")
        suspend fun call(@Tag session: AccountSession, @Body body: Request): Response<Reply>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(boardId: Int, page: Int, size: Int): Result<List<CommunityGroup>> =
        client.authenticated(owner, { api.call(it, Request(boardId, size, page)) }) { reply ->
            requireSuccess(reply.code, reply.msg, "加载群聊列表失败")
            requireNotNull(reply.data) { "未返回群聊列表" }.groups.orEmpty()
        }
}
