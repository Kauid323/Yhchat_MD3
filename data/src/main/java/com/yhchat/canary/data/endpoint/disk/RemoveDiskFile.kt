package com.yhchat.canary.data.endpoint.disk

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.ApiStatus
import com.yhchat.canary.data.model.RemoveFileRequest
import javax.inject.Inject
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag

class RemoveDiskFile @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal interface Api {
        @POST("v1/disk/remove")
        suspend fun call(@Tag session: AccountSession, @Body request: RemoveFileRequest): Response<ApiStatus>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(
        id: Long, objectType: Int
    ): Result<Unit> = client.command(owner, "删除文件失败") { session ->
        api.call(session, RemoveFileRequest(id, objectType))
    }
}
