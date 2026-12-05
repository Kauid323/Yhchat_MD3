package com.yhchat.canary.data.repository

import androidx.paging.PagingSource
import androidx.paging.PagingState
import com.yhchat.canary.data.model.ChatMessage
import kotlinx.coroutines.CancellationException

/**
 * Cursor-based history source. The API returns messages strictly before [ChatMessagePageKey.beforeMsgId],
 * so pages are exposed newest-first for ChatScreen's reverse-layout LazyColumn.
 */
data class ChatMessagePageKey(
    val beforeMsgId: String,
    val includeMessage: ChatMessage? = null
)

class ChatMessagePagingSource(
    private val messageRepository: MessageRepository,
    private val chatId: String,
    private val chatType: Int,
    private val loadBlockedUserIds: suspend () -> Set<String>
) : PagingSource<ChatMessagePageKey, ChatMessage>() {

    override suspend fun load(params: LoadParams<ChatMessagePageKey>): LoadResult<ChatMessagePageKey, ChatMessage> {
        val key = params.key
        val cursor = key?.beforeMsgId
        return try {
            val result = messageRepository.getMessages(
                chatId = chatId,
                chatType = chatType,
                msgCount = params.loadSize,
                msgId = cursor
            )
            val responseMessages = result.getOrElse { return LoadResult.Error(it) }
            val pageMessages = if (cursor == null) {
                responseMessages
            } else {
                responseMessages.filterNot { it.msgId == cursor }
            }
            val nextCursor = pageMessages.minWithOrNull(
                compareBy<ChatMessage> { it.sendTime }.thenBy { it.msgId }
            )
                ?.msgId
                ?.takeIf { it.isNotBlank() && it != cursor }
            val endReached = pageMessages.size < params.loadSize || nextCursor == null
            val blockedUserIds = loadBlockedUserIds()
            val visibleMessages = buildList {
                key?.includeMessage?.let(::add)
                addAll(pageMessages)
            }
                .distinctBy { it.msgId }
                .filter { it.sender.chatId.isBlank() || it.sender.chatId !in blockedUserIds }
                .sortedWith(compareByDescending<ChatMessage> { it.sendTime }.thenByDescending { it.msgId })

            LoadResult.Page(
                data = visibleMessages,
                prevKey = null,
                nextKey = if (endReached) null else ChatMessagePageKey(requireNotNull(nextCursor))
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            LoadResult.Error(error)
        }
    }

    override fun getRefreshKey(state: PagingState<ChatMessagePageKey, ChatMessage>): ChatMessagePageKey? {
        val anchorMessage = state.anchorPosition
            ?.let(state::closestItemToPosition)
            ?.takeIf { it.msgId.isNotBlank() }
            ?: return null
        // list-message excludes its cursor. Include the anchor explicitly so refresh can keep it visible.
        return ChatMessagePageKey(beforeMsgId = anchorMessage.msgId, includeMessage = anchorMessage)
    }
}
