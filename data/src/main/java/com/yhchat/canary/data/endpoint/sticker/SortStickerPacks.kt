package com.yhchat.canary.data.endpoint.sticker

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.ApiStatus
import com.yhchat.canary.data.model.StickerPackSortRequest
import javax.inject.Inject
import org.json.JSONArray
import org.json.JSONObject
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag

class SortStickerPacks @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal interface Api {
        @POST("v1/sticker/sort")
        suspend fun call(@Tag session: AccountSession, @Body request: StickerPackSortRequest): Response<ApiStatus>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(packIds: List<Long>): Result<Unit> =
        client.command(owner, "表情包排序失败") { session ->
            // The API expects a JSON string with string-valued ids and descending ranks.
            val order = JSONArray()
            packIds.forEachIndexed { index, id ->
                order.put(JSONObject().put("id", id.toString()).put("sort", (packIds.size - index).toString()))
            }
            api.call(session, StickerPackSortRequest(order.toString()))
        }
}
