package com.yhchat.canary.data.store

import android.content.Context
import androidx.room.withTransaction
import com.yhchat.canary.data.local.AppDatabase
import com.yhchat.canary.data.local.CachedConversation
import com.yhchat.canary.data.model.AtData
import com.yhchat.canary.data.model.Conversation
import com.yhchat.canary.data.model.StickyData
import org.json.JSONArray
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ConversationStore @Inject constructor(
    @ApplicationContext private val context: Context,
    private val blocklist: BlocklistFilter
) {
    private fun database(userId: String): AppDatabase {
        require(userId.isNotBlank())
        return AppDatabase.getDatabase(context, userId)
    }

    private fun preferences(userId: String) =
        context.getSharedPreferences("conversation_local_$userId", Context.MODE_PRIVATE)

    // Only older installations which already saved an order can opt back into it.
    fun hasLegacyPinOrder(userId: String) = preferences(userId).contains("pin_order")

    fun legacyPinOrderEnabled(userId: String) = preferences(userId).getBoolean("use_legacy_pin_order", false)

    fun setLegacyPinOrderEnabled(userId: String, enabled: Boolean) {
        preferences(userId).edit().putBoolean("use_legacy_pin_order", enabled).apply()
    }

    fun readPinOrder(userId: String): List<String> {
        val raw = preferences(userId).getString("pin_order", null) ?: return emptyList()
        val order = try { JSONArray(raw) } catch (_: org.json.JSONException) { return emptyList() }
        return List(order.length()) { order.optString(it) }.distinct()
    }

    fun savePinOrder(userId: String, ids: List<String>) {
        preferences(userId).edit().putString("pin_order", JSONArray(ids.distinct()).toString()).apply()
    }

    fun reminders(userId: String): Set<String> =
        preferences(userId).getStringSet("unread", null).orEmpty().toSet()

    fun saveReminders(userId: String, ids: Set<String>) {
        preferences(userId).edit().putStringSet("unread", ids.toSet()).apply()
    }

    internal suspend fun visiblePins(userId: String, data: StickyData): StickyData {
        val blocked = blocklist.activeIds(userId)
        return data.copy(sticky = data.sticky.orEmpty()
            .filterNot { it.chatType == 1 && it.chatId in blocked }.distinctBy { it.chatId })
    }

    // Preserve optional wire-only fields without changing existing Room databases.
    private data class Details(val time: Long, val avatarId: Long?, val mention: AtData?)
    private val details = MutableStateFlow<Pair<String, Map<String, Details>>?>(null)

    fun observe(userId: String): Flow<List<Conversation>> {
        val db = database(userId)
        return combine(
            db.cachedConversationDao().getAllConversations(), blocklist.observeIds(userId), details
        ) { rows, blocked, snapshot ->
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

    internal suspend fun cachedConversation(userId: String, chatId: String, chatType: Int): CachedConversation? =
        database(userId).cachedConversationDao().getConversation(chatId)?.takeIf { it.chatType == chatType }

    internal suspend fun cachedNoNotify(userId: String, chatId: String, chatType: Int): Boolean =
        cachedConversation(userId, chatId, chatType)?.doNotDisturb == 1

    internal suspend fun setNoNotify(userId: String, chatId: String, enabled: Boolean) {
        database(userId).cachedConversationDao().updateDoNotDisturb(
            chatId, if (enabled) 1 else 0, System.currentTimeMillis()
        )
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
