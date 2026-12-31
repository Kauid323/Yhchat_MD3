package com.yhchat.canary.data.sync

import androidx.paging.PagingSource
import androidx.paging.PagingState
import com.yhchat.canary.data.endpoint.msg.ListMessages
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
    private val listMessages: ListMessages,
    private val chatId: String,
    private val chatType: Int,
    private val loadBlockedUserIds: suspend () -> Set<String>,
    private val initialMessages: List<ChatMessage> = emptyList(),
    private val fetchLatestWithInitialMessages: Boolean = false
) : PagingSource<ChatMessagePageKey, ChatMessage>() {

    override suspend fun load(params: LoadParams<ChatMessagePageKey>): LoadResult<ChatMessagePageKey, ChatMessage> {
        val key = params.key
        val cursor = key?.beforeMsgId
        return try {
            val blockedUserIds = loadBlockedUserIds()
            if (cursor == null && initialMessages.isNotEmpty() && !fetchLatestWithInitialMessages) {
                val initialCursor = initialMessages.minWithOrNull(
                    compareBy<ChatMessage> { it.sendTime }.thenBy { it.msgId }
                )?.msgId?.takeIf { it.isNotBlank() }
                val visibleMessages = initialMessages
                    .distinctBy { it.msgId }
                    .filter { it.sender.chatId.isBlank() || it.sender.chatId !in blockedUserIds }
                    .sortedWith(compareByDescending<ChatMessage> { it.sendTime }.thenByDescending { it.msgId })
                return LoadResult.Page(
                    data = visibleMessages,
                    prevKey = null,
                    nextKey = initialCursor?.let { ChatMessagePageKey(it) }
                )
            }

            val result = listMessages(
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
            val preserveInitialWindow = cursor == null &&
                fetchLatestWithInitialMessages && initialMessages.isNotEmpty()
            val sourceMessages = if (preserveInitialWindow) {
                LinkedHashMap<String, ChatMessage>().apply {
                    initialMessages.forEach { put(it.msgId, it) }
                    pageMessages.forEach { put(it.msgId, it) }
                }.values.toList()
            } else {
                pageMessages
            }
            val nextCursor = sourceMessages.minWithOrNull(
                compareBy<ChatMessage> { it.sendTime }.thenBy { it.msgId }
            )
                ?.msgId
                ?.takeIf { it.isNotBlank() && it != cursor }
            val endReached = if (preserveInitialWindow) {
                nextCursor == null
            } else {
                pageMessages.size < params.loadSize || nextCursor == null
            }
            val visibleMessages = buildList {
                key?.includeMessage?.let(::add)
                addAll(sourceMessages)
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
