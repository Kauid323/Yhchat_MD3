package com.yhchat.canary.data.endpoint.community.posts

import com.yhchat.canary.data.api.CreatePostRequest
import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.CreatePostResponse
import javax.inject.Inject
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag

class CreatePost @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal interface Api {
        @POST("v1/community/posts/create")
        suspend fun call(
            @Tag session: AccountSession,
            @Body request: CreatePostRequest
        ): Response<CreatePostResponse>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(
        boardId: Int,
        title: String,
        content: String,
        contentType: Int,
        groupId: String = ""
    ): Result<CreatePostResponse> =
        client.authenticated(owner, { session ->
            val request = CreatePostRequest(
                baId = boardId,
                groupId = groupId,
                title = title,
                content = content,
                contentType = contentType
            )
            api.call(session, request)
        }) { body ->
            requireSuccess(body.code, body.msg, "发表文章失败")
            checkNotNull(body.data) { "发表文章未返回数据" }
            body
        }
}
