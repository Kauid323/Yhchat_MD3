package com.yhchat.canary.data.sync

import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.endpoint.community.draft.DeleteDraft
import com.yhchat.canary.data.endpoint.community.posts.CreatePost
import com.yhchat.canary.data.endpoint.community.posts.GetMyPostList
import com.yhchat.canary.data.model.CommunityPost
import com.yhchat.canary.data.model.Draft
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

class CommunityDraftSync @Inject constructor(
    private val owner: SessionOwner,
    private val myPosts: GetMyPostList,
    private val createPost: CreatePost,
    private val deleteDraft: DeleteDraft
) {
    /** Some servers only expose drafts as isDraft=1 rows in the user's post history. */
    suspend fun getDraftList(): Result<List<Draft>> = try {
        val pageSize = 50
        val drafts = linkedMapOf<Int, Draft>()
        var page = 1
        var loaded = 0L
        while (true) {
            currentCoroutineContext().ensureActive()
            val data = myPosts(size = pageSize, page = page).getOrThrow().data
            loaded += data.posts.size
            for (post in data.posts) {
                if (post.isDraft == 1) drafts.putIfAbsent(post.id, post.toDraft())
            }
            if (data.posts.size < pageSize || loaded >= data.total) break
            page++
        }
        val sorted = drafts.values.sortedByDescending { it.updateTime }
        currentCoroutineContext().ensureActive()
        check(owner.currentUserId() != null) { "当前账号已切换" }
        Result.success(sorted)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        Result.failure(failure)
    }

    /** Await cleanup before the editor closes. A failed cleanup must not trigger a duplicate post. */
    suspend fun publish(
        draftId: String,
        boardId: Int,
        title: String,
        content: String,
        contentType: Int,
        groupId: String = ""
    ): Result<Int?> {
        val published = createPost(boardId, title, content, contentType, groupId)
        if (published.isSuccess && draftId.isNotBlank() && owner.currentUserId() != null) {
            deleteDraft(draftId)
        }
        currentCoroutineContext().ensureActive()
        return published.map { response ->
            // Publication is final even if the account changed during draft cleanup.
            response.data.postId.takeIf { owner.currentUserId() != null }
        }
    }

    private fun CommunityPost.toDraft(): Draft {
        val updated = when {
            editTime > 0 -> editTime
            updateTime > 0 -> updateTime
            lastActive > 0 -> lastActive
            else -> createTime
        }
        return Draft(
            id = id.toString(),
            title = title.orEmpty(),
            content = content.orEmpty(),
            boardId = baId,
            boardName = if (baId > 0) "分区 $baId" else "未分区",
            isMarkdownMode = contentType == 2,
            createTime = createTime.toMillis(),
            updateTime = updated.toMillis()
        )
    }

    private fun Long.toMillis(): Long = if (this in 1L..999_999_999_999L) this * 1000L else this
}
