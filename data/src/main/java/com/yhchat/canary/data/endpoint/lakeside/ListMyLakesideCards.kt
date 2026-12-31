package com.yhchat.canary.data.endpoint.lakeside

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.LakesideListResponse
import com.yhchat.canary.data.model.LakesidePage
import com.yhchat.canary.data.model.LakesidePageRequest
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.Headers
import retrofit2.http.POST
import retrofit2.http.Tag
import javax.inject.Inject

class ListMyLakesideCards @Inject constructor(private val client: YhClient, private val owner: SessionOwner) {
    internal interface Api {
        @Headers("User-Agent: android 1.6.41")
        @POST("v1/lakeside/mine")
        suspend fun call(@Tag session: AccountSession, @Body request: LakesidePageRequest): Response<LakesideListResponse>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(page: Int): Result<LakesidePage> =
        client.authenticated(owner, { api.call(it, LakesidePageRequest(page, size = 50, tab = 1)) }) { body ->
            requireSuccess(body.code, body.message, "加载我的发布失败")
            requireNotNull(body.data) { "我的发布未返回列表" }
        }
}
