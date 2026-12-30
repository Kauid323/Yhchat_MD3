package com.yhchat.canary.data.sync

import android.content.Context
import com.yhchat.canary.data.local.SecureTokenStorage
import com.yhchat.canary.data.store.LegacyLoginStore
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Clears only the session snapshot owned by the settings page. */
class LogoutSync @Inject constructor(
    @ApplicationContext context: Context,
    private val legacyLogins: LegacyLoginStore
) {
    private val storage = SecureTokenStorage.getInstance(context)
    private val version = storage.version()

    suspend operator fun invoke() {
        val session = storage.session(null)
        check(session.version == version) { "账号已切换，请在当前账号设置中重新操作" }
        legacyLogins.removeMatching(session)
        currentCoroutineContext().ensureActive()
        check(storage.clearTokensIfCurrent(session)) { "账号已切换，请重新操作" }
    }
}
