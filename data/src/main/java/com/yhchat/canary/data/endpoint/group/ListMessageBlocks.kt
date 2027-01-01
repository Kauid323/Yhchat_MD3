package com.yhchat.canary.data.endpoint.group

import com.google.gson.annotations.SerializedName
import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import javax.inject.Inject
import retrofit2.Response
import retrofit2.http.POST
import retrofit2.http.Tag

class ListMessageBlocks @Inject constructor(private val client: YhClient) {
    internal data class Entry(
        @SerializedName("senderId") val senderId: String?,
        @SerializedName("nickname") val nickname: String?,
        @SerializedName("avatarUrl") val avatarUrl: String?
    )

    internal data class Data(@SerializedName("list") val list: List<Entry?>?)

    internal data class Reply(
        @SerializedName("code") val code: Int,
        @SerializedName("msg") val msg: String?,
        @SerializedName("data") val data: Data?
    )

    internal interface Api {
        @POST("v1/group/message-blocks")
        suspend fun call(@Tag session: AccountSession): Response<Reply>
    }

    private val api by lazy { client.endpoint(Api::class.java) }

    internal suspend operator fun invoke(owner: SessionOwner): Result<Map<String, Entry>> =
        client.authenticated(owner, { session -> api.call(session) }) { body ->
            requireSuccess(body.code, body.msg, "获取消息黑名单失败")
            // A missing or malformed list is not an empty server snapshot.
            val entries = requireNotNull(body.data?.list) { "消息黑名单不完整" }
            entries.associate { item ->
                val entry = requireNotNull(item)
                val id = requireNotNull(entry.senderId?.takeIf { it.isNotBlank() })
                id to entry
            }
        }
}
