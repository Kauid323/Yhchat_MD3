package com.yhchat.canary.data.endpoint.live

import com.google.gson.annotations.SerializedName
import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.LiveRoomInfoRequest
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.Headers
import retrofit2.http.POST
import retrofit2.http.Tag
import javax.inject.Inject

class LiveStreamInfo internal constructor(val streamKey: String, val url: String)

class GetLiveStreamInfo @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal class Reply(
        @SerializedName("code") val code: Int,
        @SerializedName("msg") val message: String?,
        @SerializedName("data") val data: Stream?
    )

    internal class Stream(
        @SerializedName("streamKey") val streamKey: String?,
        @SerializedName("url") val url: String?
    )

    internal interface Api {
        @Headers("Accept: application/json")
        @POST("v1/live/stream-info")
        suspend fun call(@Tag session: AccountSession, @Body request: LiveRoomInfoRequest): Response<Reply>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(roomId: String): Result<LiveStreamInfo> =
        client.authenticated(owner, { api.call(it, LiveRoomInfoRequest(roomId)) }) { body ->
            requireSuccess(body.code, body.message, "获取推流码失败")
            val stream = requireNotNull(body.data) { "获取推流码失败：服务器未返回推流信息" }
            val key = stream.streamKey.orEmpty().trim()
            val url = stream.url.orEmpty().trim()
            check(key.isNotEmpty() && url.isNotEmpty()) { "获取推流码失败：服务器未返回推流码或推流地址" }
            LiveStreamInfo(key, url)
        }
}
