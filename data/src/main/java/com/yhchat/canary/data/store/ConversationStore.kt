package com.yhchat.canary.data.store

import android.content.Context
import androidx.room.withTransaction
import com.yhchat.canary.data.local.AppDatabase
import com.yhchat.canary.data.local.CachedConversation
import com.yhchat.canary.data.model.AtData
import com.yhchat.canary.data.model.Conversation
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ConversationStore @Inject constructor(@ApplicationContext private val context: Context) {
    private fun database(userId: String): AppDatabase {
        require(userId.isNotBlank())
        return AppDatabase.getDatabase(context, userId)
    }

    // Preserve optional wire-only fields without changing existing Room databases.
    private data class Details(val time: Long, val avatarId: Long?, val mention: AtData?)
    private val details = MutableStateFlow<Pair<String, Map<String, Details>>?>(null)

    fun observe(userId: String): Flow<List<Conversation>> {
        val db = database(userId)
        val prefs = context.getSharedPreferences("blocklist_settings_$userId", Context.MODE_PRIVATE)
        return combine(
            db.cachedConversationDao().getAllConversations(), db.blockedUserDao().getAllBlockedUsers(), details
        ) { rows, blockedUsers, snapshot ->
            val blocked = if (prefs.getBoolean("blocklist_enabled", false)) {
                blockedUsers.mapTo(hashSetOf()) { it.userId }
            } else emptySet<String>()
            val extras = snapshot?.takeIf { it.first == userId }?.second
            rows.mapNotNull { row ->
                if (row.chatType == 1 && row.chatId in blocked) return@mapNotNull null
                val extra = extras?.get(row.chatId)?.takeIf { it.time == row.timestampMs }
                Conversation(
                    chatId = row.chatId, chatType = row.chatType, name = row.name,
                    chatContent = row.chatContent, timestampMs = row.timestampMs, timestamp = row.timestamp,
                    unreadMessage = row.unreadMessage, at = row.at, avatarUrl = row.avatarUrl,
                    doNotDisturb = row.doNotDisturb, certificationLevel = row.certificationLevel,
                    avatarId = extra?.avatarId, atData = if (row.at > 0) extra?.mention else null
                )
            }
        }
    }

    internal suspend fun reconcile(userId: String, rows: List<Conversation>, startedAt: Long) {
        val local = rows.map { row ->
            CachedConversation(
                chatId = row.chatId, chatType = row.chatType, name = row.name,
                chatContent = row.chatContent, timestampMs = row.timestampMs, timestamp = row.timestamp,
                unreadMessage = row.unreadMessage, at = row.at, avatarUrl = row.avatarUrl,
                doNotDisturb = row.doNotDisturb, certificationLevel = row.certificationLevel
            )
        }
        database(userId).cachedConversationDao().reconcileConversations(local, startedAt)
        details.value = userId to rows.associate { it.chatId to Details(it.timestampMs, it.avatarId, it.atData) }
    }

    internal suspend fun markRead(userId: String, chatId: String, through: Long) {
        database(userId).cachedConversationDao().markAsRead(chatId, through, System.currentTimeMillis())
    }

    internal suspend fun remove(userId: String, chatId: String) {
        val db = database(userId)
        db.withTransaction {
            val rows = db.cachedConversationDao()
            val current = rows.getConversation(chatId) ?: return@withTransaction
            rows.deleteConversation(current)
            db.cachedMessageDao().clearChatMessages(chatId)
        }
    }
}
