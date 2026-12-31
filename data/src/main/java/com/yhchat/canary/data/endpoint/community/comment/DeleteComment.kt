package com.yhchat.canary.data.endpoint.community.comment

import com.yhchat.canary.data.api.DeleteCommentRequest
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

class DeleteComment @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal interface Api {
        @POST("v1/community/comment/delete")
        suspend fun call(@Tag session: AccountSession, @Body request: DeleteCommentRequest): Response<ApiStatus>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(commentId: Int): Result<ApiStatus> =
        client.authenticated(owner, { session ->
            api.call(session, DeleteCommentRequest(commentId = commentId))
        }) { body ->
            requireSuccess(body.code, body.message, "删除评论失败")
            body
        }
}
