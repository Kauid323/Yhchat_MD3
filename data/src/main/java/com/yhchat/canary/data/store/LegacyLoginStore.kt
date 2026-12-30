package com.yhchat.canary.data.store

import android.content.Context
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.local.AppDatabase
import com.yhchat.canary.data.local.SecureTokenStorage
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/** Only the login migration may read credentials from Room. Never pin a DAO across accounts. */
class LegacyLoginStore @Inject constructor(@ApplicationContext private val context: Context) {
    private val storage = SecureTokenStorage.getInstance(context)

    internal suspend fun read(userId: String?): String? {
        if (!storage.canRestoreLegacy()) return null
        val owner = userId?.takeIf { it.isNotBlank() } ?: "default"
        return AppDatabase.getDatabase(context, owner).userTokenDao().getTokenSync()?.token
    }

    internal suspend fun removeMatching(session: AccountSession) {
        val dao = AppDatabase.getDatabase(context, session.userId).userTokenDao()
        val row = dao.getTokenSync() ?: return
        // An obsolete credential is not the active login. It must not prevent signing out.
        if (row.token != session.token) return
        check(storage.isCurrent(session)) { "当前账号已切换" }
        check(dao.deleteIfMatches(row.token, row.loginTime) == 1) { "登录状态已变化，请重试退出" }
    }
}
