package com.yhchat.canary.data.model

import com.yhchat.canary.proto.Msg

/** Converts wire messages inside the data layer so UI code never handles protobuf models. */
fun Msg.toChatMessage(chatId: String, chatType: Int): ChatMessage {
    val wireSender = this.sender
    val wireContent = this.content
    val sender = MessageSender(
        chatId = wireSender.chatId,
        chatType = wireSender.chatType,
        name = wireSender.name,
        avatarUrl = wireSender.avatarUrl,
        tagOld = wireSender.tagOldList,
        tag = wireSender.tagList.map { MessageTag(id = it.id, text = it.text, color = it.color) }
    )
    val content = MessageContent(
        text = wireContent.text.ifBlank { null },
        buttons = wireContent.buttons.ifBlank { null },
        imageUrl = wireContent.imageUrl.ifBlank { null },
        fileName = wireContent.fileName.ifBlank { null },
        fileUrl = wireContent.fileUrl.ifBlank { null },
        form = wireContent.form.ifBlank { null },
        quoteMsgText = wireContent.quoteMsgText.ifBlank { null },
        quoteImageUrl = wireContent.quoteImageUrl.ifBlank { null },
        quoteImageName = wireContent.quoteImageName.ifBlank { null },
        quoteVideoUrl = wireContent.quoteVideoUrl.ifBlank { null },
        quoteVideoTime = wireContent.quoteVideoTime.takeIf { it > 0 },
        stickerUrl = wireContent.stickerUrl.ifBlank { null },
        postId = wireContent.postId.ifBlank { null },
        postTitle = wireContent.postTitle.ifBlank { null },
        postContent = wireContent.postContent.ifBlank { null },
        postContentType = wireContent.postContentType.ifBlank { null },
        expressionId = wireContent.expressionId.ifBlank { null },
        fileSize = wireContent.fileSize.takeIf { it > 0 },
        videoUrl = wireContent.videoUrl.ifBlank { null },
        audioUrl = wireContent.audioUrl.ifBlank { null },
        audioTime = wireContent.audioTime.takeIf { it > 0 },
        stickerItemId = wireContent.stickerItemId.takeIf { it > 0 },
        stickerPackId = wireContent.stickerPackId.takeIf { it > 0 },
        callText = wireContent.callText.ifBlank { null },
        callStatusText = wireContent.callStatusText.ifBlank { null },
        width = wireContent.width.takeIf { it > 0 },
        height = wireContent.height.takeIf { it > 0 }
    )
    val command = if (hasCmd()) MessageCmd(cmd.name, cmd.type) else null
    return ChatMessage(
        msgId = msgId,
        sender = sender,
        direction = direction,
        contentType = contentType,
        content = content,
        sendTime = sendTime,
        cmd = command,
        msgDeleteTime = msgDeleteTime.takeIf { it > 0 },
        quoteMsgId = quoteMsgId.ifBlank { null },
        msgSeq = msgSeq,
        editTime = editTime.takeIf { it > 0 },
        chatId = chatId,
        chatType = chatType
    )
}

fun ChatSearchMessage.toChatMessage(): ChatMessage = ChatMessage(
    msgId = id,
    sender = MessageSender(
        chatId = chatId,
        chatType = chatType,
        name = name,
        avatarUrl = avatarUrl.orEmpty(),
        tagOld = emptyList(),
        tag = emptyList()
    ),
    direction = "left",
    contentType = type.toIntOrNull() ?: 1,
    content = MessageContent(text = content.takeIf { it.isNotBlank() }),
    sendTime = time,
    msgSeq = sequence,
    chatId = chatId,
    chatType = chatType
)
