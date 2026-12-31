package com.yhchat.canary.data.endpoint.user

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.RecommendBot
import com.yhchat.canary.data.model.RecommendBotListResponse
import javax.inject.Inject
import retrofit2.Response
import retrofit2.http.POST
import retrofit2.http.Tag

class ListRecommendedBots @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal interface Api {
        @POST("v1/user/recommend")
        suspend fun call(@Tag session: AccountSession): Response<RecommendBotListResponse>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(): Result<List<RecommendBot>> =
        client.authenticated(owner, { session ->
            api.call(session)
        }) { response ->
            requireSuccess(response.code, response.msg, "获取推荐机器人失败")
            response.data?.botList.orEmpty()
        }
}
