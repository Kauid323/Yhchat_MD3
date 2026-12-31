package com.yhchat.canary.data.endpoint.lakeside

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.LakesidePageRequest
import com.yhchat.canary.data.model.LakesideSourceResponse
import com.yhchat.canary.data.model.LakesideSources
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.Headers
import retrofit2.http.POST
import retrofit2.http.Tag
import javax.inject.Inject

class ListLakesideOwnedGroups @Inject constructor(private val client: YhClient, private val owner: SessionOwner) {
    internal interface Api {
        @Headers("User-Agent: android 1.6.41")
        @POST("v1/lakeside/owned-groups")
        suspend fun call(@Tag session: AccountSession, @Body request: LakesidePageRequest): Response<LakesideSourceResponse>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(page: Int): Result<LakesideSources> =
        client.authenticated(owner, { api.call(it, LakesidePageRequest(page, size = 20)) }) { body ->
            requireSuccess(body.code, body.message, "来源加载失败")
            requireNotNull(body.data) { "未返回来源列表" }
        }
}
