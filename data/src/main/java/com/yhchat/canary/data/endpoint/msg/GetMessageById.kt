package com.yhchat.canary.data.endpoint.msg

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.protobufBody
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.ChatMessage
import com.yhchat.canary.data.model.toChatMessage
import com.yhchat.canary.proto.list_message_by_mid_seq_send
import com.yhchat.canary.proto.yh.MsgListBySeqResponse
import okhttp3.RequestBody
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag
import javax.inject.Inject

/** POST /v1/msg/list-message-by-mid-seq */
class GetMessageById @Inject constructor(private val client: YhClient, private val owner: SessionOwner) {
    internal interface Api {
        @POST("v1/msg/list-message-by-mid-seq")
        suspend fun call(@Tag session: AccountSession, @Body body: RequestBody): Response<ResponseBody>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(
        chatId: String,
        chatType: Int,
        messageId: String,
        messageSequence: Long = -1L,
        count: Int = 30
    ): Result<ChatMessage?> = window(chatId, chatType, messageId, messageSequence, count).map { messages ->
        messages.firstOrNull { it.msgId == messageId }
    }

    /** Unlike list-message, the response includes the anchor and its surrounding messages. */
    suspend fun window(
        chatId: String,
        chatType: Int,
        messageId: String,
        messageSequence: Long = -1L,
        count: Int = 30
    ): Result<List<ChatMessage>> = client.protobuf(owner, { session ->
        // This route needs the uint64 sequence including UINT64_MAX for an unknown cursor.
        val request = list_message_by_mid_seq_send.newBuilder()
            .setChatId(chatId)
            .setChatType(chatType.toLong())
            .setMsgId(messageId)
            .setMsgCount(count.toLong())
            .setMsgSeq(messageSequence)
            .setUnknown(0)
            .build()
        api.call(session, request.protobufBody())
    }, MsgListBySeqResponse.parser()) { response ->
        requireSuccess(response.header.codeValue, response.header.message, "获取消息详情失败")
        response.msgsList.map { it.toChatMessage(chatId, chatType) }
    }
}
