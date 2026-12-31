package com.yhchat.canary.data.endpoint.lakeside

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.LakesideCard
import com.yhchat.canary.data.model.LakesideDetailRequest
import com.yhchat.canary.data.model.LakesideDetailResponse
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.Headers
import retrofit2.http.POST
import retrofit2.http.Tag
import javax.inject.Inject

class GetLakesideDetail @Inject constructor(private val client: YhClient, private val owner: SessionOwner) {
    internal interface Api {
        @Headers("User-Agent: android 1.6.41")
        @POST("v1/lakeside/detail")
        suspend fun call(@Tag session: AccountSession, @Body request: LakesideDetailRequest): Response<LakesideDetailResponse>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(id: String): Result<LakesideCard> =
        client.authenticated(owner, { api.call(it, LakesideDetailRequest(id)) }) { body ->
            requireSuccess(body.code, body.message, "湖畔详情请求失败")
            requireNotNull(body.data) { "湖畔详情内容为空" }
        }
}
