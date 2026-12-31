package com.yhchat.canary.data.store

import android.content.Context
import com.google.gson.Gson
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.local.AppDatabase
import com.yhchat.canary.data.local.CachedDiscoverData
import com.yhchat.canary.data.model.RecommendBot
import com.yhchat.canary.data.model.RecommendGroup
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class DiscoverSnapshot(val groups: List<RecommendGroup>, val bots: List<RecommendBot>)

class DiscoverStore @Inject constructor(
    @ApplicationContext private val context: Context,
    private val owner: SessionOwner
) {
    private val gson = Gson()

    internal suspend fun read(): DiscoverSnapshot? = withContext(Dispatchers.IO) {
        val userId = owner.currentUserId() ?: return@withContext null
        try {
            val row = AppDatabase.getDatabase(context, userId).cachedDiscoverDataDao()
                .getCachedData() ?: return@withContext null
            if (System.currentTimeMillis() - row.timestamp !in 0L until 86_400_000L) return@withContext null
            val groups = gson.fromJson(row.groupsJson, Array<RecommendGroup>::class.java).toList()
            val bots = gson.fromJson(row.botsJson, Array<RecommendBot>::class.java).toList()
            DiscoverSnapshot(groups, bots).takeIf { owner.currentUserId() == userId }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // A damaged or unavailable cache must not prevent a refresh.
            null
        }
    }

    internal suspend fun write(snapshot: DiscoverSnapshot) = withContext(Dispatchers.IO) {
        val userId = owner.currentUserId() ?: return@withContext
        try {
            val row = CachedDiscoverData(
                groupsJson = gson.toJson(snapshot.groups),
                botsJson = gson.toJson(snapshot.bots),
                timestamp = System.currentTimeMillis()
            )
            if (owner.currentUserId() != userId) return@withContext
            AppDatabase.getDatabase(context, userId).cachedDiscoverDataDao().insertCachedData(row)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // The network response is still usable if the cache cannot be written.
        }
    }
}
