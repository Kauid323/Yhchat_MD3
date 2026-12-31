package com.yhchat.canary.data.endpoint.grouptag

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.ApiStatus
import com.yhchat.canary.data.model.RelateUserTagRequest
import javax.inject.Inject
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag

class CancelRelateUserTag @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal interface Api {
        @POST("v1/group-tag/relate-cancel")
        suspend fun call(@Tag session: AccountSession, @Body request: RelateUserTagRequest): Response<ApiStatus>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(userId: String, tagId: Long): Result<Unit> =
        client.command(owner, "取消关联失败") { api.call(it, RelateUserTagRequest(userId, tagId)) }
}
