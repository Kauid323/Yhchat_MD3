package com.yhchat.canary.data.endpoint.community.ba

import com.google.gson.annotations.SerializedName
import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.BoardsByCreateItem
import com.yhchat.canary.data.model.BoardsByCreateResponse
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag
import javax.inject.Inject

class ListBoardsByCreate @Inject constructor(private val client: YhClient, private val owner: SessionOwner) {
    internal data class Request(@SerializedName("userId") val userId: String)

    internal interface Api {
        @POST("v1/community/ba/list-by-create")
        suspend fun call(@Tag session: AccountSession, @Body body: Request): Response<BoardsByCreateResponse>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(userId: String): Result<List<BoardsByCreateItem>> =
        client.authenticated(owner, { session -> api.call(session, Request(userId)) }) { response ->
            requireSuccess(response.code, response.msg, "获取用户创建的板块失败")
            response.data.boards.orEmpty()
        }
}
