package com.yhchat.canary.data.endpoint.beta

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.BetaInfo
import com.yhchat.canary.data.model.BetaInfoResponse
import javax.inject.Inject
import retrofit2.Response
import retrofit2.http.POST
import retrofit2.http.Tag

class GetBetaInfo @Inject constructor(private val client: YhClient, private val owner: SessionOwner) {
    internal interface Api {
        @POST("v1/beta/info")
        suspend fun call(@Tag session: AccountSession): Response<BetaInfoResponse>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(): Result<BetaInfo?> =
        client.authenticated(owner, api::call) { body ->
            requireSuccess(body.code, body.msg, "获取内测状态失败")
            body.data
        }
}
