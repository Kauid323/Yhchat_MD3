package com.yhchat.canary.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/** One desired state per sender, including unblocks whose local user row is already gone. */
@Entity(tableName = "pending_message_blocks")
data class PendingMessageBlock(@PrimaryKey val userId: String, val blocked: Boolean)

/**
 * 被屏蔽用户数据访问对象
 */
@Dao
interface BlockedUserDao {
    
    @Query("SELECT * FROM blocked_users ORDER BY blockedTime DESC")
    fun getAllBlockedUsers(): Flow<List<BlockedUser>>
    
    @Query("SELECT * FROM blocked_users ORDER BY blockedTime DESC")
    suspend fun getAllBlockedUsersSync(): List<BlockedUser>
    
    @Query("SELECT * FROM blocked_users WHERE userId = :userId")
    suspend fun getBlockedUser(userId: String): BlockedUser?
    
    @Query("SELECT EXISTS(SELECT 1 FROM blocked_users WHERE userId = :userId)")
    suspend fun isUserBlocked(userId: String): Boolean
    
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBlockedUser(user: BlockedUser)
    
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBlockedUsers(users: List<BlockedUser>)
    
    @Update
    suspend fun updateBlockedUser(user: BlockedUser)
    
    @Delete
    suspend fun deleteBlockedUser(user: BlockedUser)
    
    @Query("DELETE FROM blocked_users WHERE userId = :userId")
    suspend fun deleteBlockedUserById(userId: String)
    
    @Query("DELETE FROM blocked_users")
    suspend fun clearAllBlockedUsers()
    
    @Query("SELECT COUNT(*) FROM blocked_users")
    suspend fun getBlockedUsersCount(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun enqueue(change: PendingMessageBlock)

    @Query("SELECT * FROM pending_message_blocks")
    suspend fun pendingChanges(): List<PendingMessageBlock>

    @Query("DELETE FROM pending_message_blocks WHERE blocked = 1")
    suspend fun discardPendingAdds()

    @Query("SELECT EXISTS(SELECT 1 FROM pending_message_blocks WHERE userId = :userId AND blocked = :blocked)")
    suspend fun isPending(userId: String, blocked: Boolean): Boolean

    @Query("SELECT COUNT(*) FROM pending_message_blocks")
    fun observePendingCount(): Flow<Int>

    // A reply to a previous request must not clear a newer, opposite local action.
    @Query("DELETE FROM pending_message_blocks WHERE userId = :userId AND blocked = :blocked")
    suspend fun acknowledge(userId: String, blocked: Boolean)
}

