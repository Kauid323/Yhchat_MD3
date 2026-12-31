package com.yhchat.canary.data.endpoint.disk

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.ApiStatus
import com.yhchat.canary.data.model.RenameFileRequest
import javax.inject.Inject
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag

class RenameDiskFile @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal interface Api {
        @POST("v1/disk/rename")
        suspend fun call(@Tag session: AccountSession, @Body request: RenameFileRequest): Response<ApiStatus>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(
        id: Long, objectType: Int, name: String
    ): Result<Unit> = client.command(owner, "重命名文件失败") { session ->
        api.call(session, RenameFileRequest(id, objectType, name))
    }
}
