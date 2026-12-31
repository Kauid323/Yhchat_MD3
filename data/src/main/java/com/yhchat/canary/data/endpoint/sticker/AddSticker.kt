package com.yhchat.canary.data.endpoint.sticker

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.AddStickerRequest
import com.yhchat.canary.data.model.ApiStatus
import javax.inject.Inject
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag

class AddSticker @Inject constructor(private val client: YhClient) {
    internal interface Api {
        @POST("v1/sticker/add-sticker")
        suspend fun call(@Tag session: AccountSession, @Body request: AddStickerRequest): Response<ApiStatus>
    }

    private val api = client.endpoint(Api::class.java)

    internal suspend operator fun invoke(owner: SessionOwner, packId: Long, name: String, key: String): Result<Unit> =
        client.command(owner, "添加表情至表情包失败") { session ->
            api.call(session, AddStickerRequest(name = name, url = key, stickerPackId = packId))
        }
}
