package com.yhchat.canary.data.endpoint.msg

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.model.ApiStatus
import com.yhchat.canary.data.model.MsgForwardReceive
import com.yhchat.canary.data.model.MsgForwardRequest
import javax.inject.Inject
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag

class ForwardMessage @Inject constructor(private val client: YhClient) {
    internal interface Api {
        @POST("v1/msg/msg-forward")
        suspend fun call(@Tag session: AccountSession, @Body request: MsgForwardRequest): Response<ApiStatus>
    }

    private val api = client.endpoint(Api::class.java)
    private val version = client.sessionVersion()

    suspend operator fun invoke(
        msgId: String, sourceChatType: Int, receive: List<MsgForwardReceive>
    ): Result<Boolean> = client.command(null, "转发失败") { session ->
        check(session.version == version) { "当前账号已切换，请重新打开页面" }
        api.call(session, MsgForwardRequest(msgId, sourceChatType, receive))
    }.map { true }
}
