package com.yhchat.canary.data.sync

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.endpoint.conversation.DismissNotification
import com.yhchat.canary.data.endpoint.conversation.ListConversations
import com.yhchat.canary.data.endpoint.conversation.RemoveConversation
import com.yhchat.canary.data.endpoint.friend.SetNoNotify
import com.yhchat.canary.data.endpoint.sticky.AddSticky
import com.yhchat.canary.data.endpoint.sticky.DeleteSticky
import com.yhchat.canary.data.endpoint.sticky.ListSticky
import com.yhchat.canary.data.model.StickyData
import com.yhchat.canary.data.store.ConversationStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/** Network results update Room, not a separate copy of the list in the UI. */
@Singleton
class ConversationSync @Inject constructor(
    client: YhClient,
    private val list: ListConversations,
    private val listSticky: ListSticky,
    private val addSticky: AddSticky,
    private val deleteSticky: DeleteSticky,
    private val store: ConversationStore
) {
    private val dismiss = DismissNotification(client)
    private val remove = RemoveConversation(client)
    private val noNotify = SetNoNotify(client)
    private val notificationChanges = Mutex()
    private val writes = Mutex()
    private val revisions = mutableMapOf<String, Long>()

    private fun advance(userId: String): Long = ((revisions[userId] ?: 0L) + 1).also {
        revisions[userId] = it
    }

    suspend fun refresh(userId: String) {
        val ticket = writes.withLock { advance(userId) }
        val startedAt = System.currentTimeMillis()
        val rows = list(userId).getOrThrow()
        writes.withLock {
            // A confirmed deletion must not be undone by a snapshot requested before it.
            if (ticket == revisions[userId]) store.reconcile(userId, rows, startedAt)
        }
    }

    suspend fun pins(userId: String): StickyData =
        store.visiblePins(userId, listSticky(userId).getOrThrow())

    suspend fun setPinned(userId: String, chatId: String, chatType: Int, pinned: Boolean) {
        if (pinned) addSticky(userId, chatId, chatType).getOrThrow()
        else deleteSticky(userId, chatId, chatType).getOrThrow()
    }

    internal suspend fun cachedNoNotify(userId: String, chatId: String, chatType: Int): Boolean = try {
        store.cachedNoNotify(userId, chatId, chatType)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        false
    }

    internal suspend fun setNoNotify(owner: SessionOwner, chatId: String, enabled: Boolean): Result<Unit> =
        notificationChanges.withLock {
            val userId = owner.currentUserId() ?: return@withLock Result.failure(IllegalStateException("当前账号已切换"))
            noNotify(chatId, enabled, owner).onSuccess {
                writes.withLock {
                    advance(userId)
                    try {
                        store.setNoNotify(userId, chatId, enabled)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        // The server already confirmed the change. The next refresh repairs Room.
                        android.util.Log.w("ConversationSync", "免打扰已设置，等待刷新会话缓存")
                    }
                }
            }
        }

    suspend fun markRead(userId: String, chatId: String, through: Long) {
        dismiss(chatId, userId).getOrThrow()
        store.markRead(userId, chatId, through)
    }

    suspend fun delete(userId: String, chatId: String) {
        remove(chatId, userId).getOrThrow()
        writes.withLock {
            advance(userId)
            store.remove(userId, chatId)
        }
    }
}
