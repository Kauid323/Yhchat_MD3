package com.yhchat.canary.data.endpoint.sticker

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.StickerPackActionRequest
import com.yhchat.canary.data.model.StickerPackDetailData
import com.yhchat.canary.data.model.StickerPackDetailResponse
import javax.inject.Inject
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag

class GetStickerPackDetail @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal interface Api {
        @POST("v1/sticker/detail")
        suspend fun call(@Tag session: AccountSession, @Body request: StickerPackActionRequest): Response<StickerPackDetailResponse>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(packId: Long): Result<StickerPackDetailData> =
        client.authenticated(owner, { api.call(it, StickerPackActionRequest(packId)) }) { body ->
            requireSuccess(body.code, body.msg, "获取表情包详情失败")
            val data = requireNotNull(body.data) { "表情包详情为空" }
            requireNotNull(data.stickerPack) { "表情包信息为空" }
            data
        }
}
