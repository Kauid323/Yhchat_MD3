package com.yhchat.canary.data.endpoint.community.posts

import com.yhchat.canary.data.api.RecommendPostListRequest
import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.PostListResponse
import javax.inject.Inject
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag

class GetRecommendPostList @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal interface Api {
        @POST("v1/community/posts/post-list-recommend")
        suspend fun call(
            @Tag session: AccountSession,
            @Body request: RecommendPostListRequest
        ): Response<PostListResponse>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(size: Int = 20, page: Int = 1): Result<PostListResponse> =
        client.authenticated(owner, { session ->
            api.call(session, RecommendPostListRequest(size = size, page = page))
        }) { body ->
            requireSuccess(body.code, body.msg, "获取推荐文章失败")
            val data = checkNotNull(body.data) { "获取推荐文章失败：缺少数据" }
            body.copy(data = data.copy(posts = data.posts.orEmpty()), msg = body.msg.orEmpty())
        }
}
