package com.yhchat.canary.data.endpoint.group.recommend

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.RecommendGroup
import com.yhchat.canary.data.model.SearchRecommendGroupRequest
import com.yhchat.canary.data.model.SearchRecommendGroupResponse
import javax.inject.Inject
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag

class SearchRecommendedGroups @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal interface Api {
        @POST("v1/group/recommend/list")
        suspend fun call(@Tag session: AccountSession, @Body request: SearchRecommendGroupRequest): Response<SearchRecommendGroupResponse>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(keyword: String, categoryId: Int? = null): Result<List<RecommendGroup>> =
        client.authenticated(owner, { session ->
            api.call(session, SearchRecommendGroupRequest(keyword, categoryId))
        }) { response ->
            requireSuccess(response.code, response.msg, "搜索群聊失败")
            response.data?.groups.orEmpty().map { group ->
                RecommendGroup(
                    chatId = group.groupId,
                    banId = group.banId,
                    nickname = group.name,
                    introduction = group.introduction,
                    avatarUrl = group.avatarUrl,
                    headcount = group.headcount,
                    createTime = group.createTime
                )
            }
        }
}
