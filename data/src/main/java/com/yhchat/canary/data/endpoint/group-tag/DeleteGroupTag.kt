package com.yhchat.canary.data.endpoint.grouptag

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.ApiStatus
import com.yhchat.canary.data.model.DeleteGroupTagRequest
import javax.inject.Inject
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag

class DeleteGroupTag @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal interface Api {
        @POST("v1/group-tag/delete")
        suspend fun call(@Tag session: AccountSession, @Body request: DeleteGroupTagRequest): Response<ApiStatus>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(id: Long): Result<Unit> =
        client.command(owner, "删除标签失败") { api.call(it, DeleteGroupTagRequest(id)) }
}
