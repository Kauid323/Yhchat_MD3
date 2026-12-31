package com.yhchat.canary.data.sync

import com.yhchat.canary.data.endpoint.user.ListRecommendedBots
import com.yhchat.canary.data.endpoint.user.ListRecommendedGroups
import com.yhchat.canary.data.model.RecommendBot
import com.yhchat.canary.data.model.RecommendGroup
import com.yhchat.canary.data.store.DiscoverSnapshot
import com.yhchat.canary.data.store.DiscoverStore
import javax.inject.Inject
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

class DiscoverSync @Inject constructor(
    private val store: DiscoverStore,
    private val listGroups: ListRecommendedGroups,
    private val listBots: ListRecommendedBots
) {
    suspend fun cached(): DiscoverSnapshot? = store.read()

    suspend fun refresh(
        onGroups: (Result<List<RecommendGroup>>) -> Unit,
        onBots: (Result<List<RecommendBot>>) -> Unit
    ): Unit = coroutineScope {
        val groups = async { listGroups(size = PAGE_SIZE).also(onGroups) }
        val bots = async { listBots().map { it.take(23) }.also(onBots) }
        // Cache only a complete pair from this refresh, never mixed with an old page.
        val firstPage = groups.await().getOrNull()
        val recommendations = bots.await().getOrNull()
        if (!firstPage.isNullOrEmpty() && !recommendations.isNullOrEmpty()) {
            store.write(DiscoverSnapshot(firstPage, recommendations))
        }
    }

    companion object {
        const val PAGE_SIZE = 20
    }
}
