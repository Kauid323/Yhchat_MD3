package com.yhchat.canary.data.endpoint.conversation

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.model.AtData
import com.yhchat.canary.data.model.Conversation
import com.yhchat.canary.proto.yh.CodeStatus
import com.yhchat.canary.proto.yh.ConversationListResponse
import com.yhchat.canary.proto.yh.ConversationListResponseConversationItem

/** POST v1/conversation/list. No hash until callers can distinguish unchanged from empty. */
internal class ListConversations(private val client: YhClient) {
    suspend operator fun invoke(expectedUserId: String?): Result<List<Conversation>> =
        client.authenticated(expectedUserId, { listConversations(it) }) { body ->
            val page = ConversationListResponse.parseFrom(body.byteStream())
            check(page.header.code == CodeStatus.CS_SUCCESS) {
                "获取会话列表失败: ${page.header.message}"
            }
            page.conversationsList.map { it.toConversation() }
        }
}

private fun ConversationListResponseConversationItem.toConversation() = Conversation(
    chatId = chatId,
    chatType = chatTypeValue,
    name = conversationName.ifBlank { chatName },
    chatContent = conversationContent,
    timestampMs = sort,
    unreadMessage = unreadCount.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt(),
    at = isAt.toInt(),
    avatarId = avatarId,
    avatarUrl = avatarUrl.ifEmpty { null },
    doNotDisturb = noNotify.toInt(),
    timestamp = msgTime,
    // The current UI has one mention jump target. Choose the newest by message sequence.
    atData = atRecordsList.maxByOrNull { it.sequence }?.let { record ->
        AtData(
            unknown = record.id,
            mentionedId = record.userId.ifEmpty { null },
            mentionedName = record.nickname.ifEmpty { null },
            mentionedIn = record.chatId.ifEmpty { null },
            mentionerId = record.sourceId.ifEmpty { null },
            mentionerName = record.sourceNickname.ifEmpty { null },
            msgSeq = record.sequence
        )
    },
    certificationLevel = certificationLevel.toInt()
)
