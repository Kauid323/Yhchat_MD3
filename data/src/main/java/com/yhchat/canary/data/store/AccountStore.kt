package com.yhchat.canary.data.store

import android.content.Context
import com.yhchat.canary.data.local.SavedAccountDao
import com.yhchat.canary.data.local.SecureTokenStorage
import com.yhchat.canary.data.model.SavedAccount
import com.yhchat.canary.data.model.UserProfile
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Cross-account metadata store; credentials remain inside SecureTokenStorage. */
@Singleton
class AccountStore @Inject constructor(
    @ApplicationContext context: Context,
    private val dao: SavedAccountDao
) {
    private val storage = SecureTokenStorage.getInstance(context)
    private val accountLock = Mutex()

    fun observe(): Flow<List<SavedAccount>> = dao.getAllAccounts()

    fun currentUserId(): String? = storage.getUserId()

    suspend fun remember(profile: UserProfile) {
        dao.insertAccount(
            SavedAccount(
                userId = profile.userId,
                name = profile.nickname.ifBlank { "User ${profile.userId}" },
                avatarUrl = profile.avatarUrl,
                displayId = profile.userId
            )
        )
    }

    suspend fun delete(userId: String) {
        dao.deleteAccountById(userId)
        storage.removeAccountToken(userId)
    }

    suspend fun switchTo(userId: String): Boolean = accountLock.withLock {
        val token = storage.getAccountToken(userId)?.takeIf { it.isNotBlank() } ?: return@withLock false
        storage.saveUserToken(token, userId)
        true
    }

    suspend fun find(userId: String): SavedAccount? = dao.getAccount(userId)
}
