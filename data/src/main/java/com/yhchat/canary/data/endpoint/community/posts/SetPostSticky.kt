package com.yhchat.canary.data.endpoint.community.posts

import com.yhchat.canary.data.api.PostStickyRequest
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

class SetPostSticky @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal interface Api {
        @POST("v1/community/posts/edit-sticky")
        suspend fun call(@Tag session: AccountSession, @Body request: PostStickyRequest): Response<ApiStatus>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(postId: Int): Result<ApiStatus> =
        client.authenticated(owner, { session ->
            api.call(session, PostStickyRequest(postId = postId))
        }) { body ->
            requireSuccess(body.code, body.message, "调整文章置顶失败")
            body
        }
}
