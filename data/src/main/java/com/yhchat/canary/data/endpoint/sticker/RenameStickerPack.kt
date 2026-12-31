package com.yhchat.canary.data.endpoint.sticker

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.ApiStatus
import com.yhchat.canary.data.model.RenameStickerPackRequest
import javax.inject.Inject
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag

class RenameStickerPack @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal interface Api {
        @POST("v1/sticker/rename-pack")
        suspend fun call(@Tag session: AccountSession, @Body request: RenameStickerPackRequest): Response<ApiStatus>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(packId: Long, newName: String): Result<Unit> =
        client.command(owner, "重命名表情包失败") { session ->
            api.call(session, RenameStickerPackRequest(id = packId, name = newName))
        }
}
