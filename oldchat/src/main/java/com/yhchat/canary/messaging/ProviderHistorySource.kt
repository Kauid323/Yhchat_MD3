package com.yhchat.canary.messaging

import androidx.paging.PagingSource
import androidx.paging.PagingState
import com.yhchat.canary.data.model.ChatMessage
import com.yhchat.canary.data.repository.ChatMessagePageKey
import kotlinx.coroutines.CancellationException

internal class ProviderHistorySource(
    private val provider: ChatProvider,
    private val chat: String,
    private val type: Int
) : PagingSource<ChatMessagePageKey, ChatMessage>() {
    override suspend fun load(params: LoadParams<ChatMessagePageKey>): LoadResult<ChatMessagePageKey, ChatMessage> {
        return try {
            val cursor = params.key?.beforeMsgId
            val page = provider.history(chat, type, cursor)
            val next = page.lastOrNull()?.msgId?.takeIf { it != cursor }
            LoadResult.Page(page, null, next?.let { ChatMessagePageKey(it) })
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            LoadResult.Error(e)
        }
    }

    override fun getRefreshKey(state: PagingState<ChatMessagePageKey, ChatMessage>): ChatMessagePageKey? = null
}
