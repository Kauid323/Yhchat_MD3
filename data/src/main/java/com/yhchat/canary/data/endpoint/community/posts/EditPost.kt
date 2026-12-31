package com.yhchat.canary.data.endpoint.community.posts

import com.yhchat.canary.data.api.EditPostRequest
import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.EditPostData
import com.yhchat.canary.data.model.EditPostResponse
import javax.inject.Inject
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag

class EditPost @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal interface Api {
        @POST("v1/community/posts/edit")
        suspend fun call(@Tag session: AccountSession, @Body request: EditPostRequest): Response<EditPostResponse>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(
        postId: Int,
        title: String,
        content: String,
        contentType: Int
    ): Result<EditPostResponse> =
        client.authenticated(owner, { session ->
            val request = EditPostRequest(
                postId = postId,
                title = title,
                content = content,
                contentType = contentType
            )
            api.call(session, request)
        }) { body ->
            requireSuccess(body.code, body.msg, "编辑文章失败")
            // Older servers acknowledge the edit without returning a data object.
            val edited: EditPostData? = body.data
            body.copy(data = edited ?: EditPostData(postId), msg = body.msg.orEmpty())
        }
}
