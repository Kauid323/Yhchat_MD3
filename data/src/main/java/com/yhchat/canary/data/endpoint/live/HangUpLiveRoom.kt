package com.yhchat.canary.data.endpoint.live

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.ApiStatus
import com.yhchat.canary.data.model.LiveHangUpRequest
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag
import javax.inject.Inject

class HangUpLiveRoom @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal interface Api {
        @POST("v1/live/hang_up")
        suspend fun call(@Tag session: AccountSession, @Body request: LiveHangUpRequest): Response<ApiStatus>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(roomId: String): Result<Unit> =
        client.command(owner, "挂断房间失败") { api.call(it, LiveHangUpRequest(roomId)) }
}
