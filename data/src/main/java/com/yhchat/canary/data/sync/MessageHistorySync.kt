package com.yhchat.canary.data.sync

import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.endpoint.msg.GetMessageById
import com.yhchat.canary.data.model.ChatMessage
import com.yhchat.canary.data.store.MessageWriter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import javax.inject.Inject

/** Joins successive anchor windows without letting the blocked-user filter stall the cursor. */
class MessageHistorySync @Inject constructor(
    private val owner: SessionOwner,
    private val getMessage: GetMessageById,
    private val writer: MessageWriter
) {
    private suspend fun fetch(
        chatId: String, chatType: Int, messageId: String, sequence: Long, count: Int
    ): List<ChatMessage> {
        val userId = checkNotNull(owner.currentUserId()) { "当前账号已切换" }
        val page = getMessage.window(chatId, chatType, messageId, sequence, count).getOrThrow()
        currentCoroutineContext().ensureActive()
        check(owner.currentUserId() == userId) { "当前账号已切换" }
        try {
            writer.cacheHistory(userId, page)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: android.database.sqlite.SQLiteException) {
            // A full or unavailable cache must not prevent reading a valid server response.
        }
        currentCoroutineContext().ensureActive()
        check(owner.currentUserId() == userId) { "当前账号已切换" }
        return page
    }

    suspend fun refreshEdited(messageId: String, chatId: String, chatType: Int): ChatMessage? = try {
        fetch(chatId, chatType, messageId, -1L, 1).firstOrNull { it.msgId == messageId }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }

    suspend fun jumpWindow(
        chatId: String, chatType: Int, messageId: String, sequence: Long,
        earliestVisibleTime: Long?, blockedUserIds: Set<String>
    ): Map<String, ChatMessage> {
        val visible = linkedMapOf<String, ChatMessage>()
        val requested = mutableSetOf<String>()
        var cursor = messageId
        var cursorSeq = sequence
        var previousNewestTime: Long? = null
        for (iteration in 1..10) {
            if (!requested.add(cursor)) break
            val page = try {
                fetch(chatId, chatType, cursor, cursorSeq, 30)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                // Keep an already fetched anchor when filling a later gap fails.
                if (visible.isEmpty() || owner.currentUserId() == null) throw failure
                break
            }
            val newest = page.maxByOrNull { it.sendTime } ?: break
            for (message in page) {
                if (message.sender.chatId.isBlank() || message.sender.chatId !in blockedUserIds) {
                    visible.putIfAbsent(message.msgId, message)
                }
            }
            if (earliestVisibleTime == null || earliestVisibleTime - newest.sendTime <= 4 * 60 * 60 * 1000L ||
                previousNewestTime?.let { newest.sendTime < it } == true || newest.msgId.isBlank()
            ) break
            previousNewestTime = newest.sendTime
            cursor = newest.msgId
            cursorSeq = newest.msgSeq?.takeIf { it > 0L } ?: -1L
        }
        check(owner.currentUserId() != null) { "当前账号已切换" }
        return visible
    }
}
