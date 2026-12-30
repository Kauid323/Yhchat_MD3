package com.yhchat.canary.data.endpoint.message

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.protobufBody
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.model.ChatMessage
import com.yhchat.canary.data.model.toChatMessage
import com.yhchat.canary.proto.list_message_by_mid_seq
import com.yhchat.canary.proto.list_message_by_mid_seq_send
import okhttp3.RequestBody
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag
import javax.inject.Inject

/** POST /v1/msg/list-message-by-mid-seq */
class GetMessageById @Inject constructor(private val client: YhClient) {
    internal interface Api {
        @POST("v1/msg/list-message-by-mid-seq")
        suspend fun call(@Tag session: AccountSession, @Body body: RequestBody): Response<ResponseBody>
    }

    private val api = client.endpoint(Api::class.java)
    private val version = client.sessionVersion()

    suspend operator fun invoke(
        chatId: String,
        chatType: Int,
        messageId: String,
        messageSequence: Long = -1L,
        count: Int = 30
    ): Result<ChatMessage?> = client.protobuf(null, { session ->
        check(session.version == version) { "当前账号已切换，请重新打开页面" }
        val request = list_message_by_mid_seq_send.newBuilder()
            .setChatId(chatId)
            .setChatType(chatType.toLong())
            .setMsgId(messageId)
            .setMsgCount(count.toLong())
            .setMsgSeq(messageSequence)
            .setUnknown(0)
            .build()
        api.call(session, request.protobufBody())
    }, list_message_by_mid_seq.parser()) { response ->
        requireSuccess(response.status.code, response.status.msg, "获取消息详情失败")
        response.msgList.firstOrNull()?.toChatMessage(chatId, chatType)
    }
}
