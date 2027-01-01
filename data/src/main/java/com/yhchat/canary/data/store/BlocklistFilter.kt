package com.yhchat.canary.data.store

import android.content.Context
import android.content.SharedPreferences
import com.yhchat.canary.data.local.AppDatabase
import com.yhchat.canary.data.local.BlockedUser
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

data class BlocklistSnapshot(val enabled: Boolean, val users: List<BlockedUser>, val pendingCount: Int = 0)

/** Long-lived conversation and socket consumers must always supply the event's account. */
@Singleton
class BlocklistFilter @Inject constructor(@ApplicationContext private val context: Context) {
    private companion object {
        const val ENABLED = "blocklist_enabled"
    }

    internal fun database(account: String): AppDatabase {
        require(account.isNotBlank())
        return AppDatabase.getDatabase(context, account)
    }

    private fun settings(account: String): SharedPreferences {
        require(account.isNotBlank())
        return context.getSharedPreferences("blocklist_settings_$account", Context.MODE_PRIVATE)
    }

    @Synchronized
    internal fun setEnabled(account: String, enabled: Boolean) {
        settings(account).edit().putBoolean(ENABLED, enabled).apply()
    }

    @Synchronized
    internal fun enableIfUnset(account: String) {
        if (!settings(account).contains(ENABLED)) setEnabled(account, true)
    }

    private fun enabled(account: String) = callbackFlow<Boolean> {
        val prefs = settings(account)
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == null || key == ENABLED) trySend(prefs.getBoolean(ENABLED, false))
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        trySend(prefs.getBoolean(ENABLED, false))
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }.distinctUntilChanged()

    internal fun observe(account: String): Flow<BlocklistSnapshot> = combine(
        enabled(account), database(account).blockedUserDao().getAllBlockedUsers()
    ) { enabled, users -> BlocklistSnapshot(enabled, users) }

    internal fun observeIds(account: String): Flow<Set<String>> = observe(account).map { state ->
        if (state.enabled) state.users.mapTo(hashSetOf()) { it.userId } else emptySet<String>()
    }.distinctUntilChanged()

    internal suspend fun activeIds(account: String): Set<String> {
        if (!settings(account).getBoolean(ENABLED, false)) return emptySet()
        return database(account).blockedUserDao().getAllBlockedUsersSync().mapTo(hashSetOf()) { it.userId }
    }

    internal suspend fun isBlocked(account: String, sender: String): Boolean {
        if (sender.isBlank() || !settings(account).getBoolean(ENABLED, false)) return false
        return try {
            database(account).blockedUserDao().isUserBlocked(sender)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // A failed local lookup must not tear down the live message collector.
            false
        }
    }
}
