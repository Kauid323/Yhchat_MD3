package com.yhchat.canary.data.endpoint.sticker

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.StickerPack
import com.yhchat.canary.data.model.StickerPackListResponse
import javax.inject.Inject
import retrofit2.Response
import retrofit2.http.POST
import retrofit2.http.Tag

class ListStickerPacks @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal interface Api {
        @POST("v1/sticker/list")
        suspend fun call(@Tag session: AccountSession): Response<StickerPackListResponse>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(): Result<List<StickerPack>> =
        client.authenticated(owner, { api.call(it) }) { body ->
            requireSuccess(body.code, body.msg, "获取表情包列表失败")
            body.data?.stickerPacks.orEmpty()
        }
}
