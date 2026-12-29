package com.yhchat.canary.data.endpoint.conversation

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.model.AtData
import com.yhchat.canary.data.model.Conversation
import com.yhchat.canary.proto.yh.CodeStatus
import com.yhchat.canary.proto.yh.ConversationListResponse
import com.yhchat.canary.proto.yh.ConversationListResponseConversationItem
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.POST
import retrofit2.http.Tag
import javax.inject.Inject

/** POST v1/conversation/list. No hash until callers can distinguish unchanged from empty. */
class ListConversations @Inject constructor(private val client: YhClient) {
    internal interface Api {
        @POST("v1/conversation/list")
        suspend fun call(@Tag session: AccountSession): Response<ResponseBody>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(expectedUserId: String? = null): Result<List<Conversation>> =
        client.protobuf(expectedUserId, api::call, ConversationListResponse.parser()) { page ->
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
