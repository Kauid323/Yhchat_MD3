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
import com.yhchat.canary.data.endpoint.sticky.TopSticky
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
    private val client: YhClient,
    private val list: ListConversations,
    private val listSticky: ListSticky,
    private val addSticky: AddSticky,
    private val deleteSticky: DeleteSticky,
    private val topSticky: TopSticky,
    private val store: ConversationStore
) {
    private val dismiss = DismissNotification(client)
    private val remove = RemoveConversation(client)
    private val noNotify = SetNoNotify(client)
    private val notificationChanges = Mutex()
    private val pinChanges = Mutex()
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

    private fun pinOwner(userId: String) = checkNotNull(client.activeOwner(userId)) { "当前账号已切换" }

    private suspend fun readPins(owner: SessionOwner): StickyData {
        val userId = checkNotNull(owner.currentUserId()) { "当前账号已切换" }
        val data = listSticky(owner).getOrThrow()
        val visible = store.visiblePins(userId, data)
        check(owner.currentUserId() == userId) { "当前账号已切换" }
        return visible
    }

    suspend fun pins(userId: String): StickyData {
        val owner = pinOwner(userId)
        return pinChanges.withLock { readPins(owner) }
    }

    suspend fun setPinned(userId: String, chatId: String, chatType: Int, pinned: Boolean) {
        val owner = pinOwner(userId)
        pinChanges.withLock {
            if (pinned) addSticky(owner, chatId, chatType).getOrThrow()
            else deleteSticky(owner, chatId, chatType).getOrThrow()
        }
    }

    data class PinUpdate(val data: StickyData, val error: String? = null)

    /** The drop supplies only a chat and a visible slot, never a client-side ordering. */
    suspend fun positionPin(
        userId: String, chatId: String, chatType: Int, index: Int?, allowAdd: Boolean
    ): PinUpdate {
        val owner = pinOwner(userId)
        return pinChanges.withLock {
            var snapshot = readPins(owner)
            fun indexOfChat() = snapshot.sticky.indexOfFirst { it.chatId == chatId && it.chatType == chatType }
            var from = indexOfChat()
            if (index == null) {
                if (from < 0) return@withLock PinUpdate(snapshot)
                val deletion = deleteSticky(owner, chatId, chatType)
                snapshot = readPins(owner)
                val error = if (indexOfChat() < 0) null else deletion.exceptionOrNull()?.message ?: "服务器尚未取消置顶"
                return@withLock PinUpdate(snapshot, error)
            }
            if (from < 0) {
                if (!allowAdd || snapshot.sticky.any { it.chatId == chatId }) {
                    return@withLock PinUpdate(snapshot, "置顶列表已变化，请重新拖动")
                }
                val addition = addSticky(owner, chatId, chatType)
                // Only the new list can supply the real sticky ID and the actual insertion point.
                snapshot = readPins(owner)
                if (addition.isFailure) {
                    return@withLock PinUpdate(snapshot, addition.exceptionOrNull()?.message ?: "添加置顶失败")
                }
                from = indexOfChat()
                if (from < 0) return@withLock PinUpdate(snapshot, "服务器未返回新置顶的会话")
            }
            val ids = snapshot.sticky.map { it.id }
            if (ids.any { it <= 0 } || ids.distinct().size != ids.size) {
                return@withLock PinUpdate(snapshot, "置顶记录 ID 异常，未执行排序")
            }
            val plan = PinOrder.move(ids, from, index.coerceIn(ids.indices))
            if (plan.requests.isEmpty()) return@withLock PinUpdate(snapshot)
            for (id in plan.requests) {
                val result = topSticky(owner, id)
                if (result.isFailure) {
                    // Earlier calls may already have succeeded. Never replay the stale plan.
                    return@withLock PinUpdate(readPins(owner), result.exceptionOrNull()?.message ?: "置顶排序未完成")
                }
            }
            val actual = readPins(owner)
            val matches = actual.sticky.map { it.id } == plan.target
            PinUpdate(actual, if (matches) null else "置顶顺序已变化，已显示服务器最新列表")
        }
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
