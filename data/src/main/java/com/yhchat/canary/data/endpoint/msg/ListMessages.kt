package com.yhchat.canary.data.endpoint.msg

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.protobufBody
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.ChatMessage
import com.yhchat.canary.data.model.toChatMessage
import com.yhchat.canary.proto.yh.MsgListRequest
import com.yhchat.canary.proto.yh.MsgListResponse
import okhttp3.RequestBody
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag
import javax.inject.Inject

/** History strictly before the cursor. An absent cursor starts at the latest page. */
class ListMessages @Inject constructor(private val client: YhClient, private val owner: SessionOwner) {
    internal interface Api {
        @POST("v1/msg/list-message")
        suspend fun call(@Tag session: AccountSession, @Body body: RequestBody): Response<ResponseBody>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(
        chatId: String, chatType: Int, msgCount: Int = 20, msgId: String? = null
    ): Result<List<ChatMessage>> = client.protobuf(owner, { session ->
        val request = MsgListRequest.newBuilder()
            .setChatId(chatId).setChatTypeValue(chatType)
            .setSize(msgCount).setPreviousMsgId(msgId.orEmpty()).build()
        api.call(session, request.protobufBody())
    }, MsgListResponse.parser()) { response ->
        requireSuccess(response.header.codeValue, response.header.message, "获取消息失败")
        response.msgsList.map { it.toChatMessage(chatId, chatType) }
    }
}
