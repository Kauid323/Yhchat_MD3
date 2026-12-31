package com.yhchat.canary.data.websocket

import com.google.protobuf.InvalidProtocolBufferException
import com.yhchat.canary.data.model.ChatMessage
import com.yhchat.canary.data.model.toChatMessage
import com.yhchat.canary.proto.chat_ws_go.file_send_message
import com.yhchat.canary.proto.yh.BotBoardMessage
import com.yhchat.canary.proto.yh.MsgInput
import com.yhchat.canary.proto.yh.PushMessage
import com.yhchat.canary.proto.yh.StreamMessage
import com.yhchat.canary.proto.yh.WSMessage

/** Decode the shared envelope once. The server uses cmd rather than a stable Any type URL. */
object WebSocketMessageParser {
    fun parseWebSocketMessage(bytes: ByteArray): ParsedMessage? = parseWebSocketMessage(bytes, "")

    internal fun parseWebSocketMessage(bytes: ByteArray, userId: String): ParsedMessage? {
        return try {
            val frame = WSMessage.parseFrom(bytes)
            val seq = frame.header.reqId
            val cmd = frame.header.cmd
            val payload = frame.data.value
            when (cmd) {
                "heartbeat_ack" -> ParsedMessage.HeartbeatAck(seq)
                "push_message", "edit_message" -> {
                    if (payload.isEmpty) return null
                    val message = PushMessage.parseFrom(payload).toChatMessage(userId)
                    if (cmd == "push_message") ParsedMessage.NewMessage(message, seq)
                    else ParsedMessage.EditedMessage(message, seq)
                }
                "draft_input" -> MsgInput.parseFrom(payload).let {
                    if (it.chatId.isBlank()) null else ParsedMessage.DraftInput(it.chatId, it.input, seq)
                }
                "bot_board_message" -> BotBoardMessage.parseFrom(payload).let {
                    if (payload.isEmpty) null else ParsedMessage.BotBoardMessage(
                        it.botId, it.chatId, it.chatTypeValue, it.content, it.contentTypeValue,
                        it.sendTime, it.botNickname, seq
                    )
                }
                "stream_message" -> StreamMessage.parseFrom(payload).let {
                    if (payload.isEmpty) null else ParsedMessage.StreamMessage(it.msgId, it.recvId, it.chatId, it.text, seq)
                }
                // FileSend in full.proto has a different wire layout from the legacy desktop transfer.
                "file_send_message" -> file_send_message.FileSendData.FileSender.parseFrom(payload).let {
                    if (payload.isEmpty) null else ParsedMessage.FileSendMessage(
                        it.sendUserId, it.userId, it.sendType, it.data, it.sendDeviceId, seq
                    )
                }
                else -> ParsedMessage.Unknown(cmd, seq)
            }
        } catch (_: InvalidProtocolBufferException) {
            null
        }
    }
}

/**
 * 解析后的消息类型
 */
sealed class ParsedMessage {
    data class HeartbeatAck(val seq: String) : ParsedMessage()
    
    data class NewMessage(
        val message: ChatMessage,
        val seq: String
    ) : ParsedMessage()
    
    data class EditedMessage(
        val message: ChatMessage,
        val seq: String
    ) : ParsedMessage()
    
    data class DraftInput(
        val chatId: String,
        val input: String,
        val seq: String
    ) : ParsedMessage()
    
    data class FileSendMessage(
        val sendUserId: String,
        val userId: String,
        val sendType: String,
        val data: String,
        val sendDeviceId: String,
        val seq: String
    ) : ParsedMessage()
    
    data class BotBoardMessage(
        val botId: String,
        val chatId: String,
        val chatType: Int,
        val content: String,
        val contentType: Int,
        val lastUpdateTime: Long,
        val botName: String,
        val seq: String
    ) : ParsedMessage()
    
    data class StreamMessage(
        val msgId: String,
        val recvId: String,
        val chatId: String,
        val content: String,
        val seq: String
    ) : ParsedMessage()
    
    data class Unknown(
        val cmd: String,
        val seq: String
    ) : ParsedMessage()
}