package com.yhchat.canary.data.endpoint.disk

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.DiskFile
import com.yhchat.canary.data.model.FileListResponse
import com.yhchat.canary.data.model.GetFileListRequest
import javax.inject.Inject
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag

class ListDiskFiles @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal interface Api {
        @POST("v1/disk/file-list")
        suspend fun call(@Tag session: AccountSession, @Body request: GetFileListRequest): Response<FileListResponse>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(
        chatId: String, chatType: Int, folderId: Long = 0, sort: String = "name_asc"
    ): Result<List<DiskFile>> = client.authenticated(owner, { session ->
        api.call(session, GetFileListRequest(chatId, chatType, folderId, sort))
    }) { body ->
        requireSuccess(body.code, body.msg, "获取文件列表失败")
        body.data?.list.orEmpty()
    }
}
