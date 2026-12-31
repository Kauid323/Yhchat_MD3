package com.yhchat.canary.data.endpoint.community.comment

import com.yhchat.canary.data.api.CommentReplyListRequest
import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.CommentListResponse
import javax.inject.Inject
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag

class GetCommentReplyList @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal interface Api {
        @POST("v1/community/comment/comment-reply-list")
        suspend fun call(
            @Tag session: AccountSession,
            @Body request: CommentReplyListRequest
        ): Response<CommentListResponse>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(commentId: Int, size: Int = 10, page: Int = 1): Result<CommentListResponse> =
        client.authenticated(owner, { session ->
            api.call(session, CommentReplyListRequest(commentId = commentId, size = size, page = page))
        }) { body ->
            requireSuccess(body.code, body.msg, "获取评论回复失败")
            val data = checkNotNull(body.data) { "获取评论回复失败：缺少数据" }
            body.copy(data = data.copy(comments = data.comments.orEmpty()), msg = body.msg.orEmpty())
        }
}
