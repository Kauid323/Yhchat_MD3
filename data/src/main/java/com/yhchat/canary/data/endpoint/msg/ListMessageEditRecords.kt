package com.yhchat.canary.data.endpoint.msg

import com.google.gson.annotations.SerializedName
import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.MessageEditRecord
import javax.inject.Inject
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag

class ListMessageEditRecords @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal data class Request(
        @SerializedName("msgId") val msgId: String,
        @SerializedName("size") val size: Int,
        @SerializedName("page") val page: Int
    )

    internal data class Reply(
        @SerializedName("code") val code: Int,
        @SerializedName("msg") val message: String?,
        @SerializedName("data") val data: Page?
    )

    internal data class Page(@SerializedName("list") val records: List<Record?>?)

    internal data class Record(
        @SerializedName("id") val id: Long,
        @SerializedName("msgId") val msgId: String?,
        @SerializedName("contentType") val contentType: Int?,
        @SerializedName("contentOld") val contentOld: String?,
        @SerializedName("createTime") val createTime: Long,
        @SerializedName("msgTime") val msgTime: Long
    )

    internal interface Api {
        @POST("v1/msg/list-message-edit-record")
        suspend fun call(@Tag session: AccountSession, @Body request: Request): Response<Reply>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(msgId: String, size: Int = 10, page: Int = 1): Result<List<MessageEditRecord>> =
        client.authenticated(owner, { api.call(it, Request(msgId, size, page)) }) { body ->
            requireSuccess(body.code, body.message, "获取编辑记录失败")
            body.data?.records.orEmpty().filterNotNull().map { record ->
                MessageEditRecord(
                    id = record.id,
                    msgId = record.msgId.orEmpty(),
                    contentType = record.contentType ?: 1,
                    contentOld = record.contentOld.orEmpty(),
                    createTime = record.createTime,
                    msgTime = record.msgTime
                )
            }
        }
}
