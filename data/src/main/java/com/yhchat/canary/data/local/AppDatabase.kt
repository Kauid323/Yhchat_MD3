package com.yhchat.canary.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.yhchat.canary.data.model.SavedAccount
import java.util.concurrent.ConcurrentHashMap

/**
 * 应用数据库 - 用户级别隔离存储
 * 每个账号拥有独立的数据库文件 yhchat_database_{userId}，切换账号时自动切换到对应数据库，
 * 原有账号数据完全保留，再次切换回来时直接加载对应数据。
 */
@Database(
    entities = [
        UserToken::class, 
        CachedConversation::class, 
        CachedMessage::class, 
        BlockedUser::class,
        PendingMessageBlock::class,
        SavedAccount::class,
        CachedDiscoverData::class,
        CachedProfileData::class,
        DownloadedFileRecord::class,
        ShareTargetPreference::class,
        AudioPlaylist::class,
        AudioPlaylistItem::class
    ],
    version = 11,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    
    abstract fun userTokenDao(): UserTokenDao
    abstract fun cachedConversationDao(): CachedConversationDao
    abstract fun cachedMessageDao(): CachedMessageDao
    abstract fun blockedUserDao(): BlockedUserDao
    abstract fun savedAccountDao(): SavedAccountDao
    abstract fun cachedDiscoverDataDao(): CachedDiscoverDataDao
    abstract fun cachedProfileDataDao(): CachedProfileDataDao
    abstract fun downloadedFileRecordDao(): DownloadedFileRecordDao
    abstract fun shareTargetPreferenceDao(): ShareTargetPreferenceDao
    abstract fun audioPlaylistDao(): AudioPlaylistDao
    
    companion object {
        private val INSTANCES = ConcurrentHashMap<String, AppDatabase>()

        private val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE pending_message_blocks (userId TEXT NOT NULL PRIMARY KEY, blocked INTEGER NOT NULL)"
                )
                // The old list was local-only. Protect every row until the server confirms it.
                db.execSQL("INSERT INTO pending_message_blocks (userId, blocked) SELECT userId, 1 FROM blocked_users")
            }
        }
        
        fun getDatabase(context: Context, userId: String? = null): AppDatabase {
            val appContext = context.applicationContext
            val resolvedUserId = userId?.takeIf { it.isNotBlank() } 
                ?: SecureTokenStorage.getInstance(appContext).getUserId()?.takeIf { it.isNotBlank() }
                ?: "default"
                
            val existing = INSTANCES[resolvedUserId]
            if (existing != null) {
                return existing
            }
            return synchronized(INSTANCES) {
                INSTANCES[resolvedUserId] ?: run {
                    val dbName = if (resolvedUserId == "default") "yhchat_database" else "yhchat_database_$resolvedUserId"
                    val db = Room.databaseBuilder(
                        appContext,
                        AppDatabase::class.java,
                        dbName
                    )
                        .addMigrations(MIGRATION_10_11)
                        .fallbackToDestructiveMigration(dropAllTables = true)
                        .build()
                    INSTANCES[resolvedUserId] = db
                    db
                }
            }
        }
        
        /**
         * 清除数据库实例（用于测试或重置）
         */
        fun clearInstance(userId: String? = null) {
            if (userId != null) {
                INSTANCES.remove(userId)?.let {
                    try { it.close() } catch (_: Exception) {}
                }
            } else {
                INSTANCES.values.forEach { db ->
                    try { db.close() } catch (_: Exception) {}
                }
                INSTANCES.clear()
            }
        }
    }
}
