package com.yhchat.canary.data.endpoint.community.posts

import com.yhchat.canary.data.api.MovePostRequest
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

class MovePost @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal interface Api {
        @POST("v1/community/posts/post-move")
        suspend fun call(@Tag session: AccountSession, @Body request: MovePostRequest): Response<ApiStatus>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(postId: Int, targetBaId: Int): Result<ApiStatus> =
        client.authenticated(owner, { session ->
            api.call(session, MovePostRequest(baId = targetBaId, id = postId))
        }) { body ->
            requireSuccess(body.code, body.message, "移动文章失败")
            body
        }
}
