package com.yhchat.canary.data.endpoint.community

import com.yhchat.canary.data.api.ReportPostRequest
import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.ApiStatus
import javax.inject.Inject
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag

class SubmitCommunityReport @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal interface Api {
        @POST("v1/community/report")
        suspend fun call(@Tag session: AccountSession, @Body request: ReportPostRequest): Response<ApiStatus>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(
        typ: Int,
        id: Int,
        content: String,
        reason: String,
        url: String? = null
    ): Result<ApiStatus> =
        client.authenticated(owner, { session ->
            api.call(session, ReportPostRequest(typ = typ, id = id, content = content, reason = reason, url = url))
        }) { body ->
            requireSuccess(body.code, body.message, "举报失败")
            body
        }
}
