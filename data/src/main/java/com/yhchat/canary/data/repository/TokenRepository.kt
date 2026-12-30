package com.yhchat.canary.data.repository

import android.content.Context
import com.yhchat.canary.data.local.SecureTokenStorage
import com.yhchat.canary.data.local.UserToken
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/** Read-only bridge for callers not yet migrated to YhClient. Only LoginSync may restore Room data. */
class TokenRepository @Inject constructor(@ApplicationContext context: Context) {
    private val storage = SecureTokenStorage.getInstance(context)

    fun getToken(): Flow<UserToken?> = flow {
        emit(getTokenSync()?.let { UserToken(token = it) })
    }

    suspend fun getTokenSync(): String? = storage.getUserToken()?.takeIf { it.isNotBlank() }

    fun getUserIdSync(): String? = storage.getUserId()
}
