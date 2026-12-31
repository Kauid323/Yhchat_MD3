package com.yhchat.canary.data.endpoint.community.comment

import com.yhchat.canary.data.api.CommentPostRequest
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

class CommentPost @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal interface Api {
        @POST("v1/community/comment/comment")
        suspend fun call(@Tag session: AccountSession, @Body request: CommentPostRequest): Response<ApiStatus>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(postId: Int, content: String, commentId: Int = 0): Result<ApiStatus> =
        client.authenticated(owner, { session ->
            api.call(session, CommentPostRequest(postId = postId, commentId = commentId, content = content))
        }) { body ->
            requireSuccess(body.code, body.message, "发表评论失败")
            body
        }
}
