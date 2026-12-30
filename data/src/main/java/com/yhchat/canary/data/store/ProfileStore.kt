package com.yhchat.canary.data.store

import android.content.Context
import com.google.gson.Gson
import com.yhchat.canary.data.local.AppDatabase
import com.yhchat.canary.data.local.CachedProfileData
import com.yhchat.canary.data.model.UserProfile
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ProfileStore @Inject constructor(@ApplicationContext private val context: Context) {
    private val gson = Gson()

    private fun dao(ownerId: String) =
        AppDatabase.getDatabase(context, ownerId.also { require(it.isNotBlank()) }).cachedProfileDataDao()

    internal suspend fun read(ownerId: String): UserProfile? = withContext(Dispatchers.IO) {
        val row = dao(ownerId).getCachedData() ?: return@withContext null
        val age = System.currentTimeMillis() - row.timestamp
        if (age !in 0L until 86_400_000L) return@withContext null
        gson.fromJson(row.profileJson, UserProfile::class.java)?.takeIf { it.userId == ownerId }
    }

    internal suspend fun save(ownerId: String, profile: UserProfile) = withContext(Dispatchers.IO) {
        require(profile.userId == ownerId)
        dao(ownerId).insertCachedData(
            CachedProfileData(id = 1, profileJson = gson.toJson(profile), timestamp = System.currentTimeMillis())
        )
    }
}
