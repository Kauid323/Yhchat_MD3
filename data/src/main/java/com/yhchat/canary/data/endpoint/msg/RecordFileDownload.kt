package com.yhchat.canary.data.endpoint.msg

import com.google.gson.annotations.SerializedName
import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.ApiStatus
import javax.inject.Inject
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag

class RecordFileDownload @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal data class Request(
        @SerializedName("msgId") val msgId: String,
        @SerializedName("downloadPath") val downloadPath: String
    )

    internal interface Api {
        @POST("v1/msg/file-download-record")
        suspend fun call(@Tag session: AccountSession, @Body request: Request): Response<ApiStatus>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(msgId: String, downloadPath: String): Result<Unit> =
        client.command(owner, "记录文件下载失败") { api.call(it, Request(msgId, downloadPath)) }
}
