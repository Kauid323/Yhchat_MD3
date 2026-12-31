package com.yhchat.canary.data.endpoint.msg

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.protobufBody
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.ChatMessage
import com.yhchat.canary.data.model.toChatMessage
import com.yhchat.canary.proto.list_message_by_seq_send
import com.yhchat.canary.proto.yh.MsgListBySeqRequest
import com.yhchat.canary.proto.yh.MsgListBySeqResponse
import okhttp3.RequestBody
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag
import javax.inject.Inject

class ListMessagesBySequence @Inject constructor(private val client: YhClient, private val owner: SessionOwner) {
    internal interface Api {
        @POST("v1/msg/list-message-by-seq")
        suspend fun call(@Tag session: AccountSession, @Body body: RequestBody): Response<ResponseBody>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(
        chatId: String, chatType: Int, msgSeq: Long = 0L
    ): Result<List<ChatMessage>> = client.protobuf(owner, { session ->
        val body = if (msgSeq == msgSeq.toInt().toLong()) {
            MsgListBySeqRequest.newBuilder().setChatId(chatId).setChatTypeValue(chatType)
                .setSequence(msgSeq.toInt()).build().protobufBody()
        } else {
            // The primary schema uses int32 here; never truncate a 64-bit history cursor.
            list_message_by_seq_send.newBuilder().setChatId(chatId).setChatType(chatType.toLong())
                .setMsgSeq(msgSeq).build().protobufBody()
        }
        api.call(session, body)
    }, MsgListBySeqResponse.parser()) { response ->
        requireSuccess(response.header.codeValue, response.header.message, "按序号获取消息失败")
        response.msgsList.map { it.toChatMessage(chatId, chatType) }
    }
}
