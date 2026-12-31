package com.yhchat.canary.data.endpoint.community.posts

import com.yhchat.canary.data.api.MyPostListRequest
import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.LakesideSourceResponse
import com.yhchat.canary.data.model.LakesideSources
import com.yhchat.canary.data.model.MyPostListResponse
import javax.inject.Inject
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Tag

class GetMyPostList @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal interface Api {
        @POST("v1/community/posts/my-post-list")
        suspend fun call(
            @Tag session: AccountSession,
            @Body request: MyPostListRequest,
            @Header("User-Agent") userAgent: String? = null
        ): Response<ResponseBody>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(size: Int = 20, page: Int = 1): Result<MyPostListResponse> =
        client.authenticated(owner, { session ->
            api.call(session, MyPostListRequest(size = size, page = page))
        }) { wire ->
            val body = client.decodeJson(wire, MyPostListResponse::class.java)
            requireSuccess(body.code, body.msg, "获取我的文章失败")
            val data = checkNotNull(body.data) { "获取我的文章失败：缺少数据" }
            body.copy(data = data.copy(posts = data.posts.orEmpty()), msg = body.msg.orEmpty())
        }

    // The same route also serves the source picker, whose IDs can be strings and lists have aliases.
    internal suspend fun lakesideSources(page: Int): Result<LakesideSources> =
        client.authenticated(owner, { session ->
            api.call(session, MyPostListRequest(size = 12, page = page), "android 1.6.41")
        }) { wire ->
            val body = client.decodeJson(wire, LakesideSourceResponse::class.java)
            requireSuccess(body.code, body.message, "获取湖畔分享来源失败")
            checkNotNull(body.data) { "未返回湖畔分享来源" }
        }
}
