package com.yhchat.canary.data.endpoint.grouptag

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.ApiStatus
import com.yhchat.canary.data.model.CreateGroupTagRequest
import javax.inject.Inject
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag

class CreateGroupTag @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal interface Api {
        @POST("v1/group-tag/create")
        suspend fun call(@Tag session: AccountSession, @Body request: CreateGroupTagRequest): Response<ApiStatus>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(groupId: String, tag: String, color: String, desc: String = "", sort: Int = 0): Result<Unit> =
        client.command(owner, "创建标签失败") { api.call(it, CreateGroupTagRequest(groupId, tag, color, desc, sort)) }
}
