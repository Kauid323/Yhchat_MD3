package com.yhchat.canary.data.endpoint.lakeside

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.LakesidePublishRequest
import com.yhchat.canary.data.model.LakesidePublishResponse
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.Headers
import retrofit2.http.POST
import retrofit2.http.Tag
import javax.inject.Inject

class PublishLakesideCard @Inject constructor(private val client: YhClient, private val owner: SessionOwner) {
    internal interface Api {
        @Headers("User-Agent: android 1.6.41")
        @POST("v1/lakeside/publish")
        suspend fun call(@Tag session: AccountSession, @Body request: LakesidePublishRequest): Response<LakesidePublishResponse>
    }

    private val api = client.endpoint(Api::class.java)

    /** A transport failure or lost response is not proof that the server rejected a write. */
    class Rejected internal constructor(message: String) : IllegalStateException(message)

    suspend operator fun invoke(request: LakesidePublishRequest): Result<String?> {
        if (owner.currentUserId() == null) return Result.failure(Rejected("当前账号已切换，请重新打开页面"))
        return client.authenticated(owner, { api.call(it, request) }) { body ->
            if (body.code != 1) throw Rejected(body.message?.takeIf(String::isNotBlank) ?: "发布失败")
            body.data?.id?.takeIf(String::isNotBlank)
        }
    }
}
