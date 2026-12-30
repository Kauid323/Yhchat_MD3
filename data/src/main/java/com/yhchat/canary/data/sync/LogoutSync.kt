package com.yhchat.canary.data.sync

import android.content.Context
import com.yhchat.canary.data.local.SecureTokenStorage
import com.yhchat.canary.data.local.UserTokenDao
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/** Clears the active account atomically from the secure and legacy stores. */
class LogoutSync @Inject constructor(
    @ApplicationContext context: Context,
    private val userTokenDao: UserTokenDao
) {
    private val storage = SecureTokenStorage.getInstance(context)

    suspend operator fun invoke() {
        storage.clearTokens()
        userTokenDao.clearTokens()
    }
}
