package com.yhchat.canary.data.endpoint.user

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.RecommendGroup
import com.yhchat.canary.data.model.RecommendGroupListRequest
import com.yhchat.canary.data.model.RecommendGroupListResponse
import javax.inject.Inject
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag

class ListRecommendedGroups @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal interface Api {
        @POST("v1/user/recommend-list")
        suspend fun call(@Tag session: AccountSession, @Body request: RecommendGroupListRequest): Response<RecommendGroupListResponse>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(
        category: String = "",
        keyword: String = "",
        size: Int = 30,
        page: Int = 1
    ): Result<List<RecommendGroup>> =
        client.authenticated(owner, { session ->
            api.call(session, RecommendGroupListRequest(category, keyword, size, page))
        }) { response ->
            requireSuccess(response.code, response.msg, "获取推荐群聊失败")
            response.data?.groupList.orEmpty()
        }
}
