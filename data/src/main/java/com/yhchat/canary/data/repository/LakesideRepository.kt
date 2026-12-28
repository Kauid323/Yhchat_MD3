package com.yhchat.canary.data.repository

import com.yhchat.canary.data.api.LakesideApiClient
import com.yhchat.canary.data.api.LakesideCard
import com.yhchat.canary.data.api.LakesideListRequest
import com.yhchat.canary.data.api.LakesidePage
import com.yhchat.canary.data.api.LakesidePublishRequest
import kotlinx.coroutines.flow.first

data class LakesideChoice(val id: String, val title: String)
data class LakesideChoicePage(val choices: List<LakesideChoice>, val hasMore: Boolean)

/** Uses the signed-in account for both discovery and publishing. */
class LakesideRepository(
    private val tokenRepository: TokenRepository
) {
    suspend fun list(request: LakesideListRequest): LakesidePage =
        LakesideApiClient.list(requireToken(), request)

    suspend fun detail(id: String): LakesideCard =
        LakesideApiClient.detail(requireToken(), id)

    suspend fun mine(page: Int): LakesidePage = LakesideApiClient.mine(requireToken(), page)

    suspend fun sources(type: Int, page: Int): LakesideChoicePage {
        val data = LakesideApiClient.sources(requireToken(), type, page)
        val rows = data.list.orEmpty()
        val choices = rows.mapNotNull { row ->
            if (type != 1 && (row.isDraft == 1 || (row.auditStatus ?: 0) != 0 || (row.visibleRange ?: 0) != 0)) {
                return@mapNotNull null
            }
            val id = if (type == 1) row.chatId else row.id
            val title = when (type) {
                1 -> row.nickname
                2 -> row.name
                else -> row.title
            }
            if (id.isNullOrBlank() || id == "0" || title.isNullOrBlank()) return@mapNotNull null
            LakesideChoice(id, title)
        }
        // Advance by the unfiltered response, even when one page only contains private items.
        val size = if (type == 1) 20 else 12
        val more = data.hasMore ?: data.total?.let { page * size < it } ?: (rows.size == size)
        return LakesideChoicePage(choices, rows.isNotEmpty() && more)
    }

    suspend fun publish(request: LakesidePublishRequest): String? =
        LakesideApiClient.publish(requireToken(), request)

    private suspend fun requireToken(): String = tokenRepository.getToken().first()?.token
        ?.takeIf(String::isNotBlank)
        ?: throw IllegalStateException("请先登录后查看湖畔内容")
}
