package com.yhchat.canary.data.endpoint.search

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.SearchData
import com.yhchat.canary.data.model.SearchRequest
import com.yhchat.canary.data.model.SearchResponse
import javax.inject.Inject
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag

class HomeSearch @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal interface Api {
        @POST("v1/search/home-search")
        suspend fun call(@Tag session: AccountSession, @Body body: SearchRequest): Response<SearchResponse>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(word: String): Result<SearchData> =
        client.authenticated(owner, { api.call(it, SearchRequest(word = word)) }) { response ->
            requireSuccess(response.code, response.msg, "搜索失败")
            requireNotNull(response.data) { "搜索失败：响应数据为空" }
        }
}
