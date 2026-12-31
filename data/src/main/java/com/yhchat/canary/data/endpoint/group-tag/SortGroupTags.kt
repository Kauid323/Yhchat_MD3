package com.yhchat.canary.data.endpoint.grouptag

import com.google.gson.Gson
import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.ApiStatus
import com.yhchat.canary.data.model.GroupTag
import com.yhchat.canary.data.model.SortGroupTagItem
import com.yhchat.canary.data.model.SortGroupTagRequest
import javax.inject.Inject
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag

class SortGroupTags @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal interface Api {
        @POST("v1/group-tag/sort")
        suspend fun call(@Tag session: AccountSession, @Body request: SortGroupTagRequest): Response<ApiStatus>
    }

    private val api = client.endpoint(Api::class.java)

    private val gson = Gson()

    suspend operator fun invoke(groupId: String, tags: List<GroupTag>): Result<Unit> =
        client.command(owner, "标签排序失败") { session ->
            // The API expects a JSON string of descending ranks, not an array.
            val order = tags.mapIndexed { index, tag ->
                SortGroupTagItem(groupId, tag.id.toString(), (tags.size - index).toString())
            }
            api.call(session, SortGroupTagRequest(gson.toJson(order), groupId))
        }
}
