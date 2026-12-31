package com.yhchat.canary.data.endpoint.msg

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.protobufBody
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.proto.yh.ButtonReportRequest
import javax.inject.Inject
import okhttp3.RequestBody
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag

class ReportButtonClick @Inject constructor(private val client: YhClient, private val owner: SessionOwner) {
    internal interface Api {
        @POST("v1/msg/button-report")
        suspend fun call(@Tag session: AccountSession, @Body body: RequestBody): Response<ResponseBody>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(
        chatId: String, chatType: Int, msgId: String, senderId: String, buttonValue: String
    ): Result<Unit> = client.protobufCommand(owner, "按钮上报失败") { session ->
        val request = ButtonReportRequest.newBuilder()
            .setMsgId(msgId)
            .setChatTypeValue(chatType)
            .setChatId(chatId)
            .setSenderId(senderId)
            .setValue(buttonValue)
            .build()
        api.call(session, request.protobufBody())
    }
}
