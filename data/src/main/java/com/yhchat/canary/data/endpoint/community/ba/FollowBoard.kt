package com.yhchat.canary.data.endpoint.community.ba

import com.yhchat.canary.data.api.FollowBoardRequest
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

class FollowBoard @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal interface Api {
        @POST("v1/community/ba/user-follow-ba")
        suspend fun call(@Tag session: AccountSession, @Body request: FollowBoardRequest): Response<ApiStatus>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(boardId: Int, followSource: Int = 2): Result<ApiStatus> =
        client.authenticated(owner, { session ->
            api.call(session, FollowBoardRequest(baId = boardId, followSource = followSource))
        }) { body ->
            requireSuccess(body.code, body.message, "关注分区失败")
            body
        }
}
