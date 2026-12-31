package com.yhchat.canary.data.endpoint.msg

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.protobufBody
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.ChatMessage
import com.yhchat.canary.data.model.toChatMessage
import com.yhchat.canary.proto.yh.MsgListBySeqResponse
import com.yhchat.canary.proto.yh.PicListMsgByMidSeqRequest
import okhttp3.RequestBody
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag
import javax.inject.Inject

class ListPictureMessages @Inject constructor(private val client: YhClient, private val owner: SessionOwner) {
    internal interface Api {
        @POST("v1/msg/pic-list-message-by-mid-seq")
        suspend fun call(@Tag session: AccountSession, @Body body: RequestBody): Response<ResponseBody>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(
        chatId: String, chatType: Int, referenceSeq: Long, older: Boolean
    ): Result<List<ChatMessage>> = client.protobuf(owner, { session ->
        require(referenceSeq > 0) { "图片消息缺少有效序号" }
        val request = PicListMsgByMidSeqRequest.newBuilder()
            .setChatId(chatId).setChatTypeValue(chatType).setImageId(referenceSeq)
            .setEarlierQuantities(if (older) 10L else 0L)
            .setLatestQuantities(if (older) 0L else 10L).build()
        api.call(session, request.protobufBody())
    }, MsgListBySeqResponse.parser()) { response ->
        requireSuccess(response.header.codeValue, response.header.message, "加载图片失败")
        response.msgsList.map { it.toChatMessage(chatId, chatType) }
    }
}
