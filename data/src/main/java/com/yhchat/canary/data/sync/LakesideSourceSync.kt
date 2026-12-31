package com.yhchat.canary.data.sync

import com.yhchat.canary.data.endpoint.community.ba.GetBoardList
import com.yhchat.canary.data.endpoint.community.posts.GetMyPostList
import com.yhchat.canary.data.endpoint.lakeside.ListLakesideOwnedGroups
import com.yhchat.canary.data.model.LakesideChoice
import com.yhchat.canary.data.model.LakesideChoicePage
import javax.inject.Inject

/** Choose the correct source API and expose only public, approved, non-draft items. */
class LakesideSourceSync @Inject constructor(
    private val groups: ListLakesideOwnedGroups,
    private val boards: GetBoardList,
    private val posts: GetMyPostList
) {
    suspend fun sources(type: Int, page: Int): LakesideChoicePage {
        val data = when (type) {
            1 -> groups(page)
            2 -> boards.lakesideSources(page)
            3 -> posts.lakesideSources(page)
            else -> error("不支持的来源类型")
        }.getOrThrow()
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
}
