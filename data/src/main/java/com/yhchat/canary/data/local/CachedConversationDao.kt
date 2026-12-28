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

    @Query("DELETE FROM cached_conversations WHERE chatId NOT IN (:chatIds) AND lastUpdateTime <= :staleBeforeMs")
    suspend fun deleteStaleConversationsMissingFrom(chatIds: List<String>, staleBeforeMs: Long)

    @Query("DELETE FROM cached_conversations WHERE lastUpdateTime <= :staleBeforeMs")
    suspend fun deleteAllStaleConversations(staleBeforeMs: Long)

    @Transaction
    suspend fun reconcileConversations(conversations: List<CachedConversation>, staleBeforeMs: Long) {
        if (conversations.isNotEmpty()) {
            insertConversations(conversations)
            deleteStaleConversationsMissingFrom(conversations.map { it.chatId }, staleBeforeMs)
        } else {
            deleteAllStaleConversations(staleBeforeMs)
        }
    }

    @Query("UPDATE cached_conversations SET unreadMessage = 0, at = 0, lastUpdateTime = :updatedAt WHERE chatId = :chatId AND timestampMs <= :throughMs")
    suspend fun markAsRead(chatId: String, throughMs: Long, updatedAt: Long)

    @Query("UPDATE cached_conversations SET unreadMessage = unreadMessage + 1, chatContent = :lastMessage, timestampMs = :timestamp, lastUpdateTime = :updatedAt WHERE chatId = :chatId")
    suspend fun updateLastMessage(chatId: String, lastMessage: String, timestamp: Long, updatedAt: Long)

    @Query("UPDATE cached_conversations SET doNotDisturb = :doNotDisturb, lastUpdateTime = :updatedAt WHERE chatId = :chatId")
    suspend fun updateDoNotDisturb(chatId: String, doNotDisturb: Int, updatedAt: Long)

}
