package com.yhchat.canary.data.endpoint.msg

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.protobufBody
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.model.SendMessagePayload
import com.yhchat.canary.data.websocket.WebSocketService
import com.yhchat.canary.proto.yh.Content
import com.yhchat.canary.proto.yh.MediaInfo
import com.yhchat.canary.proto.yh.MsgSendRequest
import com.yhchat.canary.proto.yh.MsgSendResponse
import java.security.SecureRandom
import javax.inject.Inject
import okhttp3.RequestBody
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag

class SendMessage @Inject constructor(
    private val client: YhClient,
    private val webSocket: WebSocketService
) {
    internal interface Api {
        @POST("v1/msg/send-message")
        suspend fun call(@Tag session: AccountSession, @Body body: RequestBody): Response<ResponseBody>
    }

    private val api = client.endpoint(Api::class.java)
    private val version = client.sessionVersion()

    suspend operator fun invoke(
        chatId: String,
        chatType: Int,
        text: String,
        contentType: Int = 1,
        quoteMsgId: String? = null,
        quoteMsgText: String? = null,
        quoteImageUrl: String? = null,
        quoteImageName: String? = null,
        quoteVideoUrl: String? = null,
        quoteVideoTime: Long? = null,
        commandId: Long? = null,
        mentionedIds: List<String>? = null
    ): Result<Boolean> = invoke(chatId, chatType, SendMessagePayload(
        contentType = contentType,
        text = text,
        quoteMsgId = quoteMsgId,
        quoteMsgText = quoteMsgText,
        quoteImageUrl = quoteImageUrl,
        quoteImageName = quoteImageName,
        quoteVideoUrl = quoteVideoUrl,
        quoteVideoTime = quoteVideoTime,
        commandId = commandId,
        mentionedIds = mentionedIds
    ))

    suspend operator fun invoke(chatId: String, chatType: Int, payload: SendMessagePayload): Result<Boolean> =
        sendWithId(chatId, chatType, payload).map { true }

    /** Plugins use the actual client ID to recall a previously sent message. */
    suspend fun sendWithId(chatId: String, chatType: Int, payload: SendMessagePayload): Result<String> {
        val id = messageId()
        return submit(id, chatId, chatType, payload) { id }
            .onSuccess { webSocket.clearDraftAfterSend(version, chatId) }
    }

    internal suspend fun startCall(id: String, groupId: String, title: String): Result<String> =
        submit(id, groupId, 2, SendMessagePayload(contentType = 13, roomName = title)) { it.liveJoinToken }

    private suspend fun <T> submit(
        id: String, chatId: String, chatType: Int, payload: SendMessagePayload, decode: (MsgSendResponse) -> T
    ): Result<T> = client.protobuf(null, { session ->
        check(session.version == version) { "当前账号已切换，请重新打开页面" }
        val request = MsgSendRequest.newBuilder()
            .setMsgId(id)
            .setChatId(chatId)
            .setChatTypeValue(chatType)
            .setContentTypeValue(payload.contentType)
            .setContent(payload.content())
        payload.quoteMsgId?.let(request::setParentId)
        payload.commandId?.let(request::setInstructionId)
        payload.media?.let { media ->
            val info = MediaInfo.newBuilder()
                .setFileName(media.fileKey)
                .setStorageLocation(media.fileKey)
                .setMimeType(media.fileType)
            media.fileHash?.let(info::setEtag)
            media.fileSize?.let(info::setSize)
            media.imageWidth?.let(info::setWidth)
            media.imageHeight?.let(info::setHeight)
            media.fileSuffix?.let(info::setExtensionStr)
            request.setMediaInfo(info.build())
        }
        api.call(session, request.build().protobufBody())
    }, MsgSendResponse.parser()) { response ->
        requireSuccess(response.header.codeValue, response.header.message, "发送消息失败")
        decode(response)
    }

    private fun SendMessagePayload.content(): Content {
        val body = Content.newBuilder()
        val actions = buttons?.takeIf { it.isNotBlank() } ?: text?.takeIf { contentType == 14 }
        // Empty text is valid for a command. Quoted content alone is not a message.
        require(text != null || !actions.isNullOrBlank() || !form.isNullOrBlank() || imageKey != null ||
            fileKey != null || postId != null || expressionId != null || videoKey != null || audioKey != null ||
            (contentType == 13 && !roomName.isNullOrBlank())) { "发送内容为空" }
        text?.let(body::setText)
        actions?.takeIf { it.isNotBlank() }?.let(body::setButtons)
        form?.takeIf { it.isNotBlank() }?.let(body::setFormJson)
        roomName?.takeIf { it.isNotBlank() }?.let(body::setLiveType)
        imageKey?.let(body::setImageName)
        fileKey?.let {
            body.setFileUrl(it)
            fileName?.let(body::setFileName)
        }
        if (imageKey != null || fileKey != null) fileSize?.let(body::setFileSize)
        postId?.let {
            body.setPostId(it).setPostTitle(postTitle.orEmpty()).setPostContent(postContent.orEmpty())
                .setPostContentType(postType ?: "1")
        }
        expressionId?.let(body::setExpressionId)
        stickerItemId?.let(body::setStickerId)
        stickerPackId?.let(body::setStickerPackId)
        videoKey?.let(body::setVideoUrl)
        audioKey?.let {
            body.setAudioUrl(it)
            audioTime?.let(body::setAudioDuration)
        }
        quoteMsgText?.let(body::setParent)
        quoteImageUrl?.let(body::setParentImgUrl)
        quoteImageName?.let(body::setParentImgName)
        quoteVideoUrl?.let(body::setParentVideoUrl)
        quoteVideoTime?.takeIf { it > 0 }?.let(body::setParentVideoDuration)
        mentionedIds?.let(body::addAllAt)
        botLlmParams?.takeIf { it.isNotBlank() }?.let(body::setLlmParams)
        return body.build()
    }

    private companion object {
        val random = SecureRandom()
        const val HEX = "0123456789abcdef"

        // Preserve the existing 32-character ID, including its timestamp prefix and variant bits.
        fun messageId(): String {
            val bytes = ByteArray(16).also(random::nextBytes)
            val now = System.currentTimeMillis()
            for (i in 0..5) bytes[i] = (now ushr ((5 - i) * 8)).toByte()
            bytes[6] = ((bytes[6].toInt() and 0x0f) or 0x40).toByte()
            bytes[8] = ((bytes[8].toInt() and 0x3f) or 0x80).toByte()
            return buildString(32) {
                for (byte in bytes) {
                    val value = byte.toInt() and 0xff
                    append(HEX[value ushr 4]).append(HEX[value and 15])
                }
            }
        }
    }
}
