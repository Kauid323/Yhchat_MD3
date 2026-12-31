package com.yhchat.canary.data.endpoint.group

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.GroupLiveRoomsRequest
import com.yhchat.canary.data.model.LiveRoomItem
import com.yhchat.canary.data.model.LiveRoomsResponse
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag
import javax.inject.Inject

class ListGroupLiveRooms @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal interface Api {
        @POST("v1/group/live-room")
        suspend fun call(@Tag session: AccountSession, @Body request: GroupLiveRoomsRequest): Response<LiveRoomsResponse>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(groupId: String): Result<List<LiveRoomItem>> =
        client.authenticated(owner, { api.call(it, GroupLiveRoomsRequest(groupId)) }) { body ->
            requireSuccess(body.code, body.message, "获取直播房间失败")
            body.data?.rooms.orEmpty()
        }
}
