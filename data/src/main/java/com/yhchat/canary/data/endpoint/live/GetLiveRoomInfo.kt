package com.yhchat.canary.data.endpoint.live

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.LiveRoomInfo
import com.yhchat.canary.data.model.LiveRoomInfoRequest
import com.yhchat.canary.data.model.LiveRoomInfoResponse
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag
import javax.inject.Inject

class GetLiveRoomInfo @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal interface Api {
        @POST("v1/live/room-info")
        suspend fun call(@Tag session: AccountSession, @Body request: LiveRoomInfoRequest): Response<LiveRoomInfoResponse>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(roomId: String): Result<LiveRoomInfo> =
        client.authenticated(owner, { api.call(it, LiveRoomInfoRequest(roomId)) }) { body ->
            requireSuccess(body.code, body.message, "获取房间详情失败")
            requireNotNull(body.data?.room) { "房间详情为空" }
        }
}
