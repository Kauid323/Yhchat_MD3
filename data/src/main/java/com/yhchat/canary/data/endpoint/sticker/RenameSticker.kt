package com.yhchat.canary.data.endpoint.sticker

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.ApiStatus
import com.yhchat.canary.data.model.RenameStickerRequest
import javax.inject.Inject
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag

class RenameSticker @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal interface Api {
        @POST("v1/sticker/rename-sticker")
        suspend fun call(@Tag session: AccountSession, @Body request: RenameStickerRequest): Response<ApiStatus>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(stickerId: Long, newName: String): Result<Unit> =
        client.command(owner, "重命名表情失败") { session ->
            api.call(session, RenameStickerRequest(id = stickerId, name = newName))
        }
}
