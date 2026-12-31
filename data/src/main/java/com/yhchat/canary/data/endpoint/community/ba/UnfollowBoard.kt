package com.yhchat.canary.data.endpoint.community.ba

import com.yhchat.canary.data.api.UnfollowBoardRequest
import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.ApiStatus
import javax.inject.Inject
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag

class UnfollowBoard @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal interface Api {
        @POST("v1/community/ba/user-unfollow-ba")
        suspend fun call(@Tag session: AccountSession, @Body request: UnfollowBoardRequest): Response<ApiStatus>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(boardId: Int): Result<ApiStatus> =
        client.authenticated(owner, { session ->
            api.call(session, UnfollowBoardRequest(baId = boardId))
        }) { body ->
            requireSuccess(body.code, body.message, "取消关注分区失败")
            body
        }
}
