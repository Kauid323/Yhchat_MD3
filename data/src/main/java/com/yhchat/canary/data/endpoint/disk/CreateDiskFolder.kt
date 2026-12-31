package com.yhchat.canary.data.endpoint.disk

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.ApiStatus
import com.yhchat.canary.data.model.CreateFolderRequest
import javax.inject.Inject
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag

class CreateDiskFolder @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal interface Api {
        @POST("v1/disk/create-folder")
        suspend fun call(@Tag session: AccountSession, @Body request: CreateFolderRequest): Response<ApiStatus>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(
        chatId: String, chatType: Int, folderName: String, parentFolderId: Long = 0
    ): Result<Unit> = client.command(owner, "创建文件夹失败") { session ->
        api.call(session, CreateFolderRequest(chatId, chatType, folderName, parentFolderId))
    }
}
