package com.yhchat.canary.data.sync

import com.yhchat.canary.data.model.SavedAccount
import com.yhchat.canary.data.model.UserProfile
import com.yhchat.canary.data.store.AccountStore
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow

/** Coordinates account-list mutations without exposing credentials to UI. */
class AccountSync @Inject constructor(private val store: AccountStore) {
    fun observe(): Flow<List<SavedAccount>> = store.observe()
    fun currentUserId(): String? = store.currentUserId()
    suspend fun remember(profile: UserProfile) = store.remember(profile)
    suspend fun delete(userId: String) = store.delete(userId)
    suspend fun switchTo(userId: String): Boolean = store.switchTo(userId)
    suspend fun find(userId: String): SavedAccount? = store.find(userId)
}
