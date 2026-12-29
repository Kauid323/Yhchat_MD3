package com.yhchat.canary.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/**
 * 缓存会话数据访问对象
 */
@Dao
interface CachedConversationDao {
    
    @Query("SELECT * FROM cached_conversations ORDER BY timestampMs DESC")
    fun getAllConversations(): Flow<List<CachedConversation>>
    
    @Query("SELECT * FROM cached_conversations ORDER BY timestampMs DESC")
    suspend fun getAllConversationsSync(): List<CachedConversation>
    
    @Query("SELECT * FROM cached_conversations WHERE chatId = :chatId")
    suspend fun getConversation(chatId: String): CachedConversation?
    
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertConversation(conversation: CachedConversation)
    
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertConversations(conversations: List<CachedConversation>)
    
    @Update
    suspend fun updateConversation(conversation: CachedConversation)
    
    @Delete
    suspend fun deleteConversation(conversation: CachedConversation)
    
    @Query("DELETE FROM cached_conversations")
    suspend fun clearAllConversations()

    @Query("DELETE FROM cached_conversations WHERE lastUpdateTime < :startedAt")
    suspend fun deleteStaleRows(startedAt: Long)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertMissing(rows: List<CachedConversation>)

    @Transaction
    suspend fun reconcileConversations(conversations: List<CachedConversation>, staleBeforeMs: Long) {
        // Preserve reads, edits and pushes committed during the request. No large NOT IN clause.
        deleteStaleRows(staleBeforeMs)
        insertMissing(conversations)
    }

    @Query("UPDATE cached_conversations SET unreadMessage = 0, at = 0, lastUpdateTime = :updatedAt WHERE chatId = :chatId AND timestampMs <= :throughMs")
    suspend fun markAsRead(chatId: String, throughMs: Long, updatedAt: Long)

    @Query("UPDATE cached_conversations SET chatContent = :content, lastUpdateTime = :updatedAt WHERE chatId = :chatId AND timestampMs = :sentAt")
    suspend fun editPreview(chatId: String, content: String, sentAt: Long, updatedAt: Long)

    @Transaction
    suspend fun applyMessage(chatId: String, preview: String, sentAt: Long, incoming: Boolean, newPrivate: CachedConversation?) {
        val current = getConversation(chatId)
        if (current == null) {
            if (newPrivate != null) insertConversation(newPrivate)
            return
        }
        if (sentAt < current.timestampMs) return
        updateConversation(current.copy(
            chatContent = preview,
            timestampMs = sentAt,
            timestamp = sentAt / 1000,
            unreadMessage = if (incoming && current.unreadMessage < Int.MAX_VALUE) current.unreadMessage + 1 else current.unreadMessage,
            lastUpdateTime = System.currentTimeMillis()
        ))
    }

    @Query("UPDATE cached_conversations SET doNotDisturb = :doNotDisturb, lastUpdateTime = :updatedAt WHERE chatId = :chatId")
    suspend fun updateDoNotDisturb(chatId: String, doNotDisturb: Int, updatedAt: Long)

}
