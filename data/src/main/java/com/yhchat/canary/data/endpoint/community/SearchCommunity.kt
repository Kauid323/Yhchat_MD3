package com.yhchat.canary.data.endpoint.community

import com.yhchat.canary.data.api.SearchRequest
import com.yhchat.canary.data.api.SearchResponse
import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import javax.inject.Inject
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag

class SearchCommunity @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal interface Api {
        @POST("v1/community/search")
        suspend fun call(@Tag session: AccountSession, @Body request: SearchRequest): Response<SearchResponse>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(
        keyword: String,
        typ: Int = 3,
        size: Int = 50,
        page: Int = 1
    ): Result<SearchResponse> =
        client.authenticated(owner, { session ->
            api.call(session, SearchRequest(typ = typ, keyword = keyword, size = size, page = page))
        }) { body ->
            requireSuccess(body.code, body.msg, "搜索社区失败")
            checkNotNull(body.data) { "搜索社区未返回数据" }
            body
        }
}
