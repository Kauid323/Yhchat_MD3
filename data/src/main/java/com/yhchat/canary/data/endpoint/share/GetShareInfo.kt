package com.yhchat.canary.data.endpoint.share

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.ShareInfo
import com.yhchat.canary.data.model.ShareInfoRequest
import com.yhchat.canary.data.model.ShareInfoResponse
import javax.inject.Inject
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag

class GetShareInfo @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal interface Api {
        @POST("v1/share/info")
        suspend fun call(@Tag session: AccountSession, @Body body: ShareInfoRequest): Response<ShareInfoResponse>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(key: String, ts: String): Result<ShareInfo> =
        client.authenticated(owner, { api.call(it, ShareInfoRequest(key = key, ts = ts)) }) { response ->
            requireSuccess(response.code, response.message, "获取分享信息失败")
            requireNotNull(response.data?.share) { "获取分享信息失败：响应数据为空" }
        }
}
