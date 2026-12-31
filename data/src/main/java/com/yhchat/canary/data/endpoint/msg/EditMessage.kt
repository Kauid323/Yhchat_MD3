package com.yhchat.canary.data.endpoint.msg

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.protobufBody
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.proto.edit_message_send
import javax.inject.Inject
import okhttp3.RequestBody
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag

class EditMessage @Inject constructor(private val client: YhClient, private val owner: SessionOwner) {
    internal interface Api {
        @POST("v1/msg/edit-message")
        suspend fun call(@Tag session: AccountSession, @Body body: RequestBody): Response<ResponseBody>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(
        chatId: String,
        chatType: Int,
        msgId: String,
        content: String,
        contentType: Int,
        quoteMsgId: String? = null,
        quoteMsgText: String? = null,
        quoteImageUrl: String? = null,
        quoteImageName: String? = null,
        quoteVideoUrl: String? = null,
        quoteVideoTime: Long? = null,
        buttons: String? = null
    ): Result<Unit> = client.protobufCommand(owner, "编辑消息失败") { session ->
        // full.proto has no edit request. Keep the existing field numbers and nested content.
        val body = edit_message_send.Content.newBuilder().setText(content)
        if (!buttons.isNullOrEmpty()) body.setButtons(buttons)
        if (!quoteMsgText.isNullOrEmpty()) body.setQuoteMsgText(quoteMsgText)
        if (!quoteImageUrl.isNullOrEmpty()) body.setQuoteImageUrl(quoteImageUrl)
        if (!quoteImageName.isNullOrEmpty()) body.setQuoteImageName(quoteImageName)
        if (!quoteVideoUrl.isNullOrEmpty()) body.setQuoteVideoUrl(quoteVideoUrl)
        if (quoteVideoTime != null && quoteVideoTime > 0) body.setQuoteVideoTime(quoteVideoTime)
        val request = edit_message_send.newBuilder()
            .setMsgId(msgId)
            .setChatId(chatId)
            .setChatType(chatType)
            .setContent(body.build())
            .setContentType(contentType.toLong())
        if (!quoteMsgId.isNullOrEmpty()) request.setQuoteMsgId(quoteMsgId)
        api.call(session, request.build().protobufBody())
    }
}
