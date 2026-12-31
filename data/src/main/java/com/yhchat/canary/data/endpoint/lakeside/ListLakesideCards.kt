package com.yhchat.canary.data.endpoint.lakeside

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.LakesideListRequest
import com.yhchat.canary.data.model.LakesideListResponse
import com.yhchat.canary.data.model.LakesidePage
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.Headers
import retrofit2.http.POST
import retrofit2.http.Tag
import javax.inject.Inject

class ListLakesideCards @Inject constructor(private val client: YhClient, private val owner: SessionOwner) {
    internal interface Api {
        @Headers("User-Agent: android 1.6.41")
        @POST("v1/lakeside/list")
        suspend fun call(@Tag session: AccountSession, @Body request: LakesideListRequest): Response<LakesideListResponse>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(request: LakesideListRequest): Result<LakesidePage> =
        client.authenticated(owner, { api.call(it, request) }) { body ->
            requireSuccess(body.code, body.message, "湖畔请求失败")
            body.data ?: LakesidePage()
        }
}
