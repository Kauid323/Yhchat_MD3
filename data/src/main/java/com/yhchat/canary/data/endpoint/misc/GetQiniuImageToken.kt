package com.yhchat.canary.data.endpoint.misc

import com.yhchat.canary.data.api.QiniuTokenResponse
import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Tag
import javax.inject.Inject

class GetQiniuImageToken @Inject constructor(private val client: YhClient) {
    internal interface Api {
        @GET("v1/misc/qiniu-token")
        suspend fun call(@Tag session: AccountSession): Response<QiniuTokenResponse>
    }

    private val api = client.endpoint(Api::class.java)

    internal suspend fun forSession(owner: SessionOwner): Result<String> =
        client.uploadTicket(owner, api::call)

    suspend operator fun invoke(ownerId: String): Result<String> =
        client.authenticated(ownerId, { api.call(it) }) { response ->
            requireSuccess(response.code, response.msg, "获取图片上传凭证失败")
            requireNotNull(response.data?.token?.takeIf { it.isNotBlank() }) { "图片上传凭证为空" }
        }
}
