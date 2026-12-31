package com.yhchat.canary.data.endpoint.share

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.CreateShareRequest
import com.yhchat.canary.data.model.CreateShareResponse
import com.yhchat.canary.data.model.ShareData
import javax.inject.Inject
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag

class CreateShare @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal interface Api {
        @POST("v1/share/create")
        suspend fun call(@Tag session: AccountSession, @Body body: CreateShareRequest): Response<CreateShareResponse>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(chatId: String, chatType: Int, chatName: String): Result<ShareData> =
        client.authenticated(owner, { api.call(it, CreateShareRequest(chatId = chatId, chatType = chatType, chatName = chatName)) }) { response ->
            requireSuccess(response.code, response.msg, "创建分享链接失败")
            requireNotNull(response.data) { "创建分享链接失败：响应数据为空" }
        }
}
