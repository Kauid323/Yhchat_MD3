package com.yhchat.canary.data.endpoint.user

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.RecommendCategoryRequest
import com.yhchat.canary.data.model.RecommendCategoryResponse
import javax.inject.Inject
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag

class ListRecommendCategories @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal interface Api {
        @POST("v1/user/recommend-category-list")
        suspend fun call(@Tag session: AccountSession, @Body request: RecommendCategoryRequest): Response<RecommendCategoryResponse>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(): Result<List<String>> =
        client.authenticated(owner, { session ->
            api.call(session, RecommendCategoryRequest())
        }) { response ->
            requireSuccess(response.code, response.msg, "获取群聊分类失败")
            response.data?.categories.orEmpty()
        }
}
