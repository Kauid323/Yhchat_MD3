package com.yhchat.canary.data.endpoint.live

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.model.LiveJoinRequest
import com.yhchat.canary.data.model.LiveJoinResponse
import javax.inject.Inject
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag

class JoinLiveRoom @Inject constructor(private val client: YhClient) {
    internal interface Api {
        @POST("v1/live/add")
        suspend fun call(@Tag session: AccountSession, @Body request: LiveJoinRequest): Response<LiveJoinResponse>
    }

    private val api = client.endpoint(Api::class.java)
    private val version = client.sessionVersion()

    suspend operator fun invoke(roomId: String, chatId: String): Result<LiveJoinResponse> =
        client.authenticated(null, { session ->
            check(session.version == version) { "当前账号已切换，请重新打开页面" }
            api.call(session, LiveJoinRequest(roomId = roomId, chatId = chatId))
        }) { body ->
            requireSuccess(body.code, body.message, "加入房间失败")
            check(body.data?.joinToken?.isNotBlank() == true) { "服务器未返回入会凭据" }
            body
        }
}
