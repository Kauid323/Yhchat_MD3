package com.yhchat.canary.data.endpoint.community.posts

import com.yhchat.canary.data.api.PostDetailRequest
import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.PostDetailResponse
import javax.inject.Inject
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag

class GetPostDetail @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal interface Api {
        @POST("v1/community/posts/post-detail")
        suspend fun call(
            @Tag session: AccountSession,
            @Body request: PostDetailRequest
        ): Response<PostDetailResponse>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(postId: Int): Result<PostDetailResponse> =
        client.authenticated(owner, { session ->
            api.call(session, PostDetailRequest(id = postId))
        }) { body ->
            requireSuccess(body.code, body.msg, "获取文章详情失败")
            val data = checkNotNull(body.data) { "未获取到文章详情，请重试" }
            val post = checkNotNull(data.post) { "未获取到文章详情，请重试" }
            checkNotNull(post.content) { "未获取到文章正文，请重试" }
            body
        }
}
