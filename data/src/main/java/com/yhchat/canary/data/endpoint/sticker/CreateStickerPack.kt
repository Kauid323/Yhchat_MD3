package com.yhchat.canary.data.endpoint.sticker

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.CreateStickerPackRequest
import com.yhchat.canary.data.model.CreateStickerPackResponse
import javax.inject.Inject
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag

class CreateStickerPack @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal interface Api {
        @POST("v1/sticker/create-pack")
        suspend fun call(@Tag session: AccountSession, @Body request: CreateStickerPackRequest): Response<CreateStickerPackResponse>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(name: String): Result<Long> =
        client.authenticated(owner, { api.call(it, CreateStickerPackRequest(name)) }) { body ->
            requireSuccess(body.code, body.msg, "创建表情包失败")
            requireNotNull(body.data?.id) { "缺少表情包 ID" }
        }
}
