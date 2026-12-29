package com.yhchat.canary.data.repository

import android.util.Log
import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.endpoint.conversation.DismissNotification
import com.yhchat.canary.data.endpoint.conversation.ListConversations
import com.yhchat.canary.data.endpoint.conversation.RemoveConversation
import com.yhchat.canary.data.model.Conversation
import kotlinx.coroutines.CancellationException
import javax.inject.Inject

/**
 * 会话数据仓库
 */
class ConversationRepository @Inject constructor(
    client: YhClient,
    private val cacheRepository: CacheRepository
) {
    private val list = ListConversations(client)
    private val dismiss = DismissNotification(client)
    private val remove = RemoveConversation(client)

    suspend fun getConversations(expectedUserId: String? = null): Result<List<Conversation>> =
        list(expectedUserId)

    suspend fun dismissNotification(chatId: String, userId: String): Result<Boolean> =
        dismiss(chatId, userId)

    suspend fun removeConversation(chatId: String, userId: String): Result<Boolean> =
        remove(chatId, userId).onSuccess {
            try {
                cacheRepository.deleteConversationFromCache(chatId, userId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                Log.w("ConversationRepository", "Failed to delete conversation from cache", failure)
            }
        }

    /**
     * 更新会话的最后消息信息
     */
    suspend fun updateLastMessage(
        chatId: String,
        chatType: Int,
        lastMessage: String,
        lastMessageTime: Long,
        unreadCount: Int?
    ) {
        try {
            cacheRepository.updateConversationLastMessage(chatId, lastMessage, lastMessageTime)
        } catch (e: Exception) {
            // 日志记录错误，但不抛出异常
            Log.e("ConversationRepository", "Error updating last message", e)
        }
    }
}
