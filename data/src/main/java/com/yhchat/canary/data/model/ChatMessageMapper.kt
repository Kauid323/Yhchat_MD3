package com.yhchat.canary.data.model

import com.yhchat.canary.proto.yh.Content
import com.yhchat.canary.proto.yh.MsgListResponseMsgItem
import com.yhchat.canary.proto.yh.PushMessage
import com.yhchat.canary.proto.yh.Sender

/** Converts wire messages inside the data layer so UI code never handles protobuf models. */
private fun Sender.toMessageSender() = MessageSender(
    chatId = senderId,
    chatType = senderTypeValue,
    name = senderNickname,
    avatarUrl = senderAvatarUrl,
    tagOld = tagsList,
    tag = tagGroupsList.map { MessageTag(id = it.id, text = it.tag, color = it.color) }
)

private fun Content.toMessageContent(): MessageContent {
    val wireContent = this
    return MessageContent(
        text = wireContent.text.ifEmpty { null },
        buttons = wireContent.buttons.ifBlank { null },
        imageUrl = wireContent.imageUrl.ifBlank { null },
        fileName = wireContent.fileName.ifBlank { null },
        fileUrl = wireContent.fileUrl.ifBlank { null },
        form = wireContent.formJson.ifBlank { null },
        quoteMsgText = wireContent.parent.ifEmpty { null },
        quoteImageUrl = wireContent.parentImgUrl.ifBlank { null },
        quoteImageName = wireContent.parentImgName.ifBlank { null },
        quoteVideoUrl = wireContent.parentVideoUrl.ifBlank { null },
        quoteVideoTime = wireContent.parentVideoDuration.takeIf { it > 0 },
        stickerUrl = wireContent.imageName.ifBlank { null },
        postId = wireContent.postId.ifBlank { null },
        postTitle = wireContent.postTitle.ifBlank { null },
        postContent = wireContent.postContent.ifBlank { null },
        postContentType = wireContent.postContentType.ifBlank { null },
        expressionId = wireContent.expressionId.ifBlank { null },
        fileSize = wireContent.fileSize.takeIf { it > 0 },
        videoUrl = wireContent.videoUrl.ifBlank { null },
        audioUrl = wireContent.audioUrl.ifBlank { null },
        audioTime = wireContent.audioDuration.takeIf { it > 0 },
        stickerItemId = wireContent.stickerId.takeIf { it > 0 },
        stickerPackId = wireContent.stickerPackId.takeIf { it > 0 },
        callText = wireContent.liveType.ifBlank { null },
        callStatusText = wireContent.liveStatusText.ifBlank { null },
        width = wireContent.imageWidth.takeIf { it > 0 },
        height = wireContent.imageHeight.takeIf { it > 0 }
    )
}

internal fun PushMessage.toChatMessage(userId: String): ChatMessage = ChatMessage(
    msgId = msgId,
    sender = sender.toMessageSender(),
    direction = when {
        sender.senderId.isBlank() -> ""
        sender.senderId == userId -> "right"
        else -> "left"
    },
    contentType = contentTypeValue,
    content = content.toMessageContent(),
    sendTime = sendTime,
    cmd = if (hasInstruction()) MessageCmd(
        instruction.name, instruction.instructionType.takeIf { it != 0 } ?: instruction.id.toInt()
    ) else null,
    msgDeleteTime = isRecall.takeIf { it > 0 },
    quoteMsgId = parentId.ifBlank { null },
    msgSeq = sequence.takeIf { it > 0 },
    editTime = editTime.takeIf { it > 0 },
    chatId = chatId.ifBlank { null },
    chatType = chatTypeValue.takeIf { it > 0 },
    recvId = recvId.ifBlank { null }
)

internal fun MsgListResponseMsgItem.toChatMessage(chatId: String, chatType: Int): ChatMessage {
    val command = if (hasInstruction()) MessageCmd(instruction.name, instruction.instructionType) else null
    return ChatMessage(
        msgId = msgId,
        sender = sender.toMessageSender(),
        direction = position,
        contentType = contentTypeValue,
        content = content.toMessageContent(),
        sendTime = sendTime,
        cmd = command,
        msgDeleteTime = isRecall.takeIf { it > 0 },
        quoteMsgId = parentId.ifBlank { null },
        msgSeq = sequence,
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
