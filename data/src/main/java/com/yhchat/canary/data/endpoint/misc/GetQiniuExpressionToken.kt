package com.yhchat.canary.data.endpoint.misc

import com.yhchat.canary.data.api.QiniuTokenResponse
import com.yhchat.canary.data.core.network.UploadTicket
import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Tag
import javax.inject.Inject

class GetQiniuExpressionToken @Inject constructor(private val client: YhClient) {
    internal interface Api {
        @GET("v1/misc/qiniu-token-expression")
        suspend fun call(@Tag session: AccountSession): Response<QiniuTokenResponse>
    }

    private val api = client.endpoint(Api::class.java)

    internal suspend fun forSession(owner: SessionOwner): Result<UploadTicket> =
        client.uploadTicket(owner, api::call)
}
