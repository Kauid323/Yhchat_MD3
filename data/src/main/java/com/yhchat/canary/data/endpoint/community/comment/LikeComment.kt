package com.yhchat.canary.data.endpoint.community.comment

import com.yhchat.canary.data.api.LikeCommentRequest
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

class LikeComment @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal interface Api {
        @POST("v1/community/comment/comment-like")
        suspend fun call(@Tag session: AccountSession, @Body request: LikeCommentRequest): Response<ApiStatus>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(commentId: Int): Result<ApiStatus> =
        client.authenticated(owner, { session ->
            api.call(session, LikeCommentRequest(id = commentId))
        }) { body ->
            requireSuccess(body.code, body.message, "点赞评论失败")
            body
        }
}
