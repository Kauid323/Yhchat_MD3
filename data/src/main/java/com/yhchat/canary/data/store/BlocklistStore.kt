package com.yhchat.canary.data.store

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.local.BlockedUser
import com.yhchat.canary.data.local.BlockedUserDao
import com.yhchat.canary.data.local.PendingMessageBlock
import com.yhchat.canary.data.local.SecureTokenStorage
import com.yhchat.canary.data.sync.BlocklistSync
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** Each screen owns one generation. A delayed picker callback cannot address the next login. */
class BlocklistStore @Inject constructor(
    @ApplicationContext private val context: Context,
    private val owner: SessionOwner,
    private val filter: BlocklistFilter,
    private val sync: BlocklistSync
) {
    private fun account(): String = checkNotNull(owner.currentUserId()) { "当前账号已切换，请重新打开页面" }

    fun observe(): Flow<BlocklistSnapshot> = flow {
        val id = account()
        sync.request(owner)
        val pending = filter.database(id).blockedUserDao().observePendingCount()
        emitAll(combine(filter.observe(id), pending) { state, count ->
            state.copy(pendingCount = count)
        }.onEach { account() })
    }

    suspend fun activeIds(): Set<String> {
        val id = owner.currentUserId() ?: throw CancellationException("账号已切换")
        val ids = try {
            filter.activeIds(id)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            emptySet<String>()
        }
        if (owner.currentUserId() != id) throw CancellationException("账号已切换")
        return ids
    }

    suspend fun isBlocked(sender: String): Boolean {
        val id = owner.currentUserId() ?: return true
        return filter.isBlocked(id, sender) || owner.currentUserId() != id
    }

    fun setEnabled(enabled: Boolean): Result<Unit> = runCatching {
        synchronized(SecureTokenStorage.getInstance(context)) {
            filter.setEnabled(account(), enabled)
        }
    }

    private suspend fun <T> perform(action: suspend () -> T): Result<T> = try {
        Result.success(withContext(Dispatchers.IO) { action() })
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        Result.failure(error)
    }

    private suspend fun write(operation: suspend BlockedUserDao.() -> Unit) {
        val db = filter.database(account())
        db.withTransaction {
            account()
            db.blockedUserDao().operation()
            currentCoroutineContext().ensureActive()
            account()
        }
    }

    suspend fun block(userId: String, userName: String, avatarUrl: String?) = perform {
        require(userId.isNotBlank()) { "缺少用户 ID" }
        write {
            if (!isUserBlocked(userId)) {
                insertBlockedUser(BlockedUser(userId, userName, avatarUrl = avatarUrl))
            }
            enqueue(PendingMessageBlock(userId, true))
        }
        setEnabled(true).getOrThrow()
        sync.request(owner)
    }

    suspend fun update(user: BlockedUser) = perform { write { updateBlockedUser(user) } }

    suspend fun unblock(userId: String) = perform {
        require(userId.isNotBlank()) { "缺少用户 ID" }
        write {
            deleteBlockedUserById(userId)
            enqueue(PendingMessageBlock(userId, false))
        }
        sync.request(owner)
    }

    suspend fun exportTo(uri: Uri) = perform {
        val users = filter.database(account()).blockedUserDao().getAllBlockedUsersSync()
        val rows = JSONArray()
        for (user in users) {
            currentCoroutineContext().ensureActive()
            rows.put(JSONObject().apply {
                put("userId", user.userId)
                put("userName", user.userName)
                put("reason", user.reason)
                put("blockedTime", user.blockedTime)
                put("avatarUrl", user.avatarUrl.orEmpty())
            })
        }
        val json = JSONObject().apply {
            put("version", 1)
            put("exportTime", System.currentTimeMillis())
            put("blockedUsers", rows)
        }.toString(2)
        account()
        checkNotNull(context.contentResolver.openOutputStream(uri)) { "无法写入文件" }.use {
            it.write(json.toByteArray(Charsets.UTF_8))
        }
    }

    suspend fun importFrom(uri: Uri, merge: Boolean): Result<Int> = perform {
        account()
        val input = checkNotNull(context.contentResolver.openInputStream(uri)) { "无法读取文件" }
        val root = input.bufferedReader(Charsets.UTF_8).use { JSONObject(it.readText()) }
        val rows = root.getJSONArray("blockedUsers")
        val users = List(rows.length()) { i ->
            currentCoroutineContext().ensureActive()
            val row = rows.getJSONObject(i)
            val id = row.getString("userId")
            require(!row.isNull("userId") && id.isNotBlank()) { "缺少用户 ID" }
            BlockedUser(
                userId = id,
                userName = row.optString("userName", ""),
                reason = row.optString("reason", ""),
                blockedTime = row.optLong("blockedTime", System.currentTimeMillis()),
                avatarUrl = if (row.isNull("avatarUrl")) null else row.optString("avatarUrl")
            )
        }
        // Validate the entire backup before touching existing rows. Replacement is all-or-nothing.
        write {
            if (!merge) {
                // A local backup is not authority to unblock anyone on the server.
                discardPendingAdds()
                clearAllBlockedUsers()
            }
            insertBlockedUsers(users)
            for (user in users) enqueue(PendingMessageBlock(user.userId, true))
        }
        if (users.isNotEmpty()) filter.enableIfUnset(account())
        sync.request(owner)
        users.size
    }
}
