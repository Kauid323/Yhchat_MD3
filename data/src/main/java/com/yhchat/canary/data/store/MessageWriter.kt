package com.yhchat.canary.data.store

import android.content.Context
import androidx.room.withTransaction
import com.yhchat.canary.data.local.AppDatabase
import com.yhchat.canary.data.local.CachedConversation
import com.yhchat.canary.data.local.CachedMessage
import com.yhchat.canary.data.local.SecureTokenStorage
import com.yhchat.canary.data.model.ChatMessage
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/** Persist each live message and its conversation preview in the same account transaction. */
class MessageWriter @Inject constructor(@ApplicationContext private val context: Context) {
    private fun database(owner: String?): AppDatabase? {
        if (owner.isNullOrBlank() || SecureTokenStorage.getInstance(context).getUserId() != owner) return null
        return AppDatabase.getDatabase(context, owner)
    }

    internal suspend fun delete(owner: String?, msgId: String) {
        database(owner)?.cachedMessageDao()?.deleteMessage(msgId)
    }

    /** A history fetch must not increment unread counts or undo a newer socket edit. */
    internal suspend fun cacheHistory(owner: String, page: List<ChatMessage>) {
        val rows = page.mapNotNull { it.toCachedMessage(owner) }
        if (rows.isEmpty()) return
        val db = database(owner) ?: return
        db.withTransaction {
            val dao = db.cachedMessageDao()
            val cached = dao.getByIds(rows.map { it.msgId }).associateBy { it.msgId }
            val updates = rows.filter { row ->
                val existing = cached[row.msgId] ?: return@filter true
                (existing.msgDeleteTime ?: 0L) <= (row.msgDeleteTime ?: 0L) &&
                    (row.msgDeleteTime != null || (existing.editTime ?: 0L) <= (row.editTime ?: 0L))
            }
            if (updates.isNotEmpty()) dao.insertMessages(updates)
        }
    }

    internal suspend fun apply(owner: String?, message: ChatMessage, edited: Boolean) {
        val db = database(owner) ?: return
        val row = message.toCachedMessage(owner) ?: return
        val incoming = message.sender.chatId != owner
        val preview = message.preview(row.chatType)
        db.withTransaction {
            val messages = db.cachedMessageDao()
            val conversations = db.cachedConversationDao()
            if (!edited && messages.getMessage(row.msgId) != null) return@withTransaction
            messages.insertMessage(row)
            if (edited) {
                if (messages.getLastMessage(row.chatId, row.chatType)?.msgId == row.msgId) {
                    conversations.editPreview(row.chatId, preview, row.sendTime, System.currentTimeMillis())
                }
                return@withTransaction
            }
            // Unknown groups need server metadata. A new private chat can be built from the sender.
            val newPrivate = if (incoming && message.chatId == message.recvId) CachedConversation(
                chatId = row.chatId, chatType = row.chatType, name = message.sender.name,
                chatContent = preview, timestampMs = row.sendTime, timestamp = row.sendTime / 1000,
                unreadMessage = 1, at = 0, avatarUrl = message.sender.avatarUrl
            ) else null
            conversations.applyMessage(row.chatId, preview, row.sendTime, incoming, newPrivate)
        }
    }

    private fun ChatMessage.preview(type: Int): String {
        val text = when {
            !content.text.isNullOrEmpty() -> content.text.orEmpty()
            !content.imageUrl.isNullOrEmpty() -> "[图片]"
            !content.fileUrl.isNullOrEmpty() -> "[文件]${content.fileName.orEmpty()}"
            !content.audioUrl.isNullOrEmpty() -> "[语音]"
            !content.videoUrl.isNullOrEmpty() -> "[视频]"
            !content.stickerUrl.isNullOrEmpty() -> "[表情]"
            !content.postTitle.isNullOrEmpty() -> "[文章]${content.postTitle}"
            else -> "[消息]"
        }
        return if (type == 2 || type == 3) "${sender.name}：$text" else text
    }
}

private fun ChatMessage.toCachedMessage(owner: String?): CachedMessage? {
    val fromPeer = chatId == recvId && sender.chatId != owner
    val targetId = if (fromPeer) sender.chatId else chatId ?: return null
    val targetType = if (fromPeer) sender.chatType else chatType ?: return null
    if (targetId.isBlank() || msgId.isBlank()) return null
    return CachedMessage(
        msgId = msgId, chatId = targetId, chatType = targetType,
        senderChatId = sender.chatId, senderName = sender.name, senderAvatarUrl = sender.avatarUrl,
        direction = direction, contentType = contentType, contentText = content.text,
        contentImageUrl = content.imageUrl, contentFileName = content.fileName,
        contentFileUrl = content.fileUrl, quoteMsgText = content.quoteMsgText,
        quoteImageUrl = content.quoteImageUrl, sendTime = sendTime, msgSeq = msgSeq,
        editTime = editTime, msgDeleteTime = msgDeleteTime, quoteMsgId = quoteMsgId
    )
}
