package com.yhchat.canary.ui.community

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.endpoint.community.SubmitCommunityReport
import com.yhchat.canary.data.endpoint.community.ba.GetBoardList
import com.yhchat.canary.data.endpoint.community.comment.CommentPost
import com.yhchat.canary.data.endpoint.community.comment.DeleteComment
import com.yhchat.canary.data.endpoint.community.comment.GetCommentList
import com.yhchat.canary.data.endpoint.community.comment.GetCommentReplyList
import com.yhchat.canary.data.endpoint.community.comment.LikeComment
import com.yhchat.canary.data.endpoint.community.posts.CollectPost
import com.yhchat.canary.data.endpoint.community.posts.DeletePost
import com.yhchat.canary.data.endpoint.community.posts.GetPostDetail
import com.yhchat.canary.data.endpoint.community.posts.LikePost
import com.yhchat.canary.data.endpoint.community.posts.MovePost
import com.yhchat.canary.data.endpoint.community.posts.RewardPost
import com.yhchat.canary.data.endpoint.community.posts.SetPostSticky
import com.yhchat.canary.data.model.ApiStatus
import com.yhchat.canary.data.model.CommunityBoard
import com.yhchat.canary.data.model.CommunityComment
import com.yhchat.canary.data.model.CommunityPost
import com.yhchat.canary.utils.upload.AttachmentUploader
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 文章详情ViewModel
 */
@HiltViewModel
class PostDetailViewModel @Inject constructor(
    private val owner: SessionOwner,
    private val getPostDetail: GetPostDetail,
    private val getCommentList: GetCommentList,
    private val getCommentReplyList: GetCommentReplyList,
    private val sendComment: CommentPost,
    private val removeComment: DeleteComment,
    private val toggleCommentLike: LikeComment,
    private val togglePostLike: LikePost,
    private val toggleCollection: CollectPost,
    private val sendReward: RewardPost,
    private val removePost: DeletePost,
    private val getBoardList: GetBoardList,
    private val moveToBoard: MovePost,
    private val setPostSticky: SetPostSticky,
    private val report: SubmitCommunityReport,
    private val uploads: AttachmentUploader
) : ViewModel() {

    private val _postDetailState = MutableStateFlow(PostDetailState())
    val postDetailState: StateFlow<PostDetailState> = _postDetailState.asStateFlow()
    
    private val _commentListState = MutableStateFlow(CommentListState())
    val commentListState: StateFlow<CommentListState> = _commentListState.asStateFlow()

    private val _commentReplyStates = MutableStateFlow<Map<Int, CommentReplyListState>>(emptyMap())
    val commentReplyStates: StateFlow<Map<Int, CommentReplyListState>> = _commentReplyStates.asStateFlow()
    private var replyStatePostId: Int? = null
    private var replyRequestVersion: Long = 0L
    private val pendingReplyRefreshes = mutableSetOf<Int>()

    /** 同一条评论的切换请求尚未完成时禁止重复发送。 */
    private val pendingCommentLikes = mutableSetOf<Int>()
    private var commentLikeVersion: Long = 0L
    private val commentLikeUpdates = mutableMapOf<Int, CommentLikeUpdate>()

    private data class CommentLikeUpdate(val version: Long, val liked: String, val count: Int)

    private val _followingBoardListState = MutableStateFlow(BoardListState())
    val followingBoardListState: StateFlow<BoardListState> = _followingBoardListState.asStateFlow()

    private val _communityReportState = MutableStateFlow(CommunityReportState())
    val communityReportState: StateFlow<CommunityReportState> = _communityReportState.asStateFlow()

    /**
     * 评论是否正在发送。
     *
     * 单独一个 flow 而不是塞进 [CommentListState]：它是「输入面板上那一次点击」的状态，
     * 跟列表数据无关。塞进列表状态会让每次发送都触发整个列表重组。
     */
    private val _commentSending = MutableStateFlow(false)
    val commentSending: StateFlow<Boolean> = _commentSending.asStateFlow()
    
    private var postDetailJob: Job? = null
    private var commentListJob: Job? = null

    /** 编辑保存后只刷新正文详情，不重置评论、滚动位置或显示加载占位。 */
    fun refreshPostAfterEdit(postId: Int) {
        postDetailJob?.cancel()
        postDetailJob = viewModelScope.launch {
            try {
                check(postId > 0) { "无效的文章 ID" }
                _postDetailState.update { it.copy(isLoading = false, isRefreshing = false, error = null) }
                val response = getPostDetail(postId).getOrThrow()
                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                _postDetailState.update {
                    it.copy(
                        post = response.data.post,
                        board = response.data.board,
                        isAdmin = response.data.isAdmin,
                        isLoading = false,
                        isRefreshing = false,
                        error = null
                    )
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _postDetailState.update { it.copy(error = "文章已保存，刷新失败：${error.message ?: "请下拉重试"}") }
            }
        }
    }

    fun loadPostDetail(postId: Int, isRefresh: Boolean = false) {
        postDetailJob?.cancel()
        if (owner.currentUserId() == null || postId <= 0) {
            val error = if (postId <= 0) "无效的文章 ID" else "请先登录后再查看文章"
            _postDetailState.value = PostDetailState(error = error)
            return
        }
        postDetailJob = viewModelScope.launch {
            _postDetailState.update { it.copy(isLoading = !isRefresh, isRefreshing = isRefresh, error = null) }
            getPostDetail(postId)
                .onSuccess { response ->
                    kotlinx.coroutines.currentCoroutineContext().ensureActive()
                    // Author controls need only the signed-in ID, not a second profile request.
                    _postDetailState.value = PostDetailState(
                        post = response.data.post,
                        board = response.data.board,
                        isAdmin = response.data.isAdmin,
                        currentUserId = owner.currentUserId()
                    )
                    
                    // 同时加载评论列表(仅在初次加载或非刷新时)
                    if (!isRefresh || _commentListState.value.comments.isEmpty()) {
                        loadCommentList(postId)
                    }
                }
                .onFailure { error ->
                    kotlinx.coroutines.currentCoroutineContext().ensureActive()
                    _postDetailState.value = _postDetailState.value.copy(
                        isLoading = false,
                        isRefreshing = false,
                        error = error.message?.takeIf { it.isNotBlank() } ?: "无法加载文章，请重试"
                    )
                }
        }
    }
    
    private fun loadCommentList(postId: Int, page: Int = 1) {
        if (page > 1 && commentListJob?.isActive == true) return
        commentListJob?.cancel()
        if (page == 1 && replyStatePostId != postId) {
            replyStatePostId = postId
            replyRequestVersion += 1
            pendingReplyRefreshes.clear()
            _commentReplyStates.value = emptyMap()
        }
        commentListJob = viewModelScope.launch {
            _commentListState.update { it.copy(isLoading = true, error = null) }
            val likeVersion = commentLikeVersion
            val pendingLikes = pendingCommentLikes.toSet()
            getCommentList(postId, page = page)
                .onSuccess { response ->
                    kotlinx.coroutines.currentCoroutineContext().ensureActive()
                    val incoming = reconcileCommentLikes(response.data.comments, likeVersion, pendingLikes)
                    val merged = if (page == 1) {
                        incoming
                    } else {
                        // 按 id 去重后再拼。
                        //
                        // 后端是「倒序 + 按页切片」，发评论或别人发评论会让后面的条目整体后移，
                        // 于是同一个 id 可能同时出现在第 1 页和第 2 页的返回里。
                        // 直接相加会得到重复条目 —— LazyColumn 的 key 撞车直接抛
                        // IllegalArgumentException（"Key already used"）。
                        //
                        // 保留先到的那份（old 在前），因为它已经渲染过，
                        // 换成新的那份会让对应的 item 重建、位置闪一下。
                        val knownIds = _commentListState.value.comments.mapTo(HashSet()) { it.id }
                        _commentListState.value.comments +
                            incoming.filter { it.id !in knownIds }
                    }

                    // 保留接口的最新在前顺序；后续页直接追加更早评论，按 id 去重。
                    val newComments = merged.distinctBy { it.id }

                    _commentListState.value = CommentListState(
                        comments = newComments,
                        isAdmin = response.data.isAdmin,
                        total = response.data.total,
                        currentPage = page,
                        hasMore = newComments.size < response.data.total,
                        isLoading = false,
                        error = null
                    )
                }
                .onFailure { error ->
                    _commentListState.value = _commentListState.value.copy(
                        isLoading = false,
                        error = error.message
                    )
                }
        }
    }
    
    /**
     * 按父楼层加载楼中楼回复。各楼层独立分页，loading 在启动协程前同步置位，避免快速点击重复请求。
     */
    fun loadCommentReplies(
        postId: Int,
        parentCommentId: Int,
        refresh: Boolean = false,
        loadMore: Boolean = false
    ) {
        if (replyStatePostId != postId) {
            replyStatePostId = postId
            replyRequestVersion += 1
            pendingReplyRefreshes.clear()
            _commentReplyStates.value = emptyMap()
        }
        val requestVersion = replyRequestVersion
        val current = _commentReplyStates.value[parentCommentId] ?: CommentReplyListState()
        if (current.isLoading) {
            if (refresh) pendingReplyRefreshes.add(parentCommentId)
            return
        }
        val page = when {
            refresh -> 1
            current.retryPage != null -> current.retryPage
            current.currentPage == 0 -> 1
            loadMore && current.hasMore -> current.currentPage + 1
            else -> return
        }
        _commentReplyStates.update { states ->
            states + (parentCommentId to current.copy(isLoading = true, error = null, retryPage = null))
        }

        viewModelScope.launch {
            try {
                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                if (requestVersion != replyRequestVersion || replyStatePostId != postId) return@launch

                val likeVersion = commentLikeVersion
                val pendingLikes = pendingCommentLikes.toSet()
                val response = getCommentReplyList(parentCommentId, page = page)
                    .getOrThrow()
                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                if (requestVersion != replyRequestVersion || replyStatePostId != postId) return@launch

                val latest = _commentReplyStates.value[parentCommentId] ?: current
                val replies = reconcileCommentLikes(response.data.comments, likeVersion, pendingLikes)
                val merged = if (page == 1) {
                    replies.distinctBy { it.id }
                } else {
                    (latest.replies + replies).distinctBy { it.id }
                }
                val pageMadeProgress = merged.size > latest.replies.size || page == 1
                _commentReplyStates.update { states ->
                    states + (parentCommentId to latest.copy(
                        replies = merged,
                        total = response.data.total,
                        currentPage = page,
                        hasMore = pageMadeProgress && merged.size < response.data.total,
                        isLoading = false,
                        error = null,
                        retryPage = null
                    ))
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (requestVersion != replyRequestVersion || replyStatePostId != postId) return@launch
                _commentReplyStates.update { states ->
                    val latest = states[parentCommentId] ?: current
                    states + (parentCommentId to latest.copy(
                        isLoading = false,
                        error = error.message ?: "加载回复失败",
                        retryPage = page
                    ))
                }
            } finally {
                if (requestVersion == replyRequestVersion && replyStatePostId == postId) {
                    _commentReplyStates.update { states ->
                        val latest = states[parentCommentId] ?: current
                        states + (parentCommentId to latest.copy(isLoading = false))
                    }
                    if (pendingReplyRefreshes.remove(parentCommentId)) {
                        loadCommentReplies(postId, parentCommentId, refresh = true)
                    }
                }
            }
        }
    }

    fun commentPost(
        postId: Int,
        content: String,
        commentId: Int = 0,
        onSuccess: () -> Unit = {}
    ) {
        if (_commentSending.value) return
        _commentSending.value = true
        _commentListState.update { it.copy(error = null) }
        viewModelScope.launch {
            try {
                sendComment(postId, content, commentId).getOrThrow()
                // 刷新顶层评论计数，并按所属楼层刷新回复列表。
                loadCommentList(postId)
                if (commentId > 0) loadCommentReplies(postId, commentId, refresh = true)
                onSuccess()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                _commentListState.update { it.copy(error = e.message ?: "发送评论失败") }
            } finally {
                // 放 finally：异常或取消也要把发送键放开
                _commentSending.value = false
            }
        }
    }

    fun loadMoreComments(postId: Int) {
        val state = _commentListState.value
        if (state.hasMore && !state.isLoading) {
            loadCommentList(postId, state.currentPage + 1)
        }
    }

    private fun findComment(commentId: Int): CommunityComment? {
        val pending = ArrayDeque<Pair<CommunityComment, Int>>()
        val seen = java.util.Collections.newSetFromMap(
            java.util.IdentityHashMap<CommunityComment, Boolean>()
        )
        fun enqueue(comments: List<CommunityComment?>?, depth: Int) {
            comments.orEmpty().forEach { comment ->
                if (comment != null && seen.add(comment)) pending.addLast(comment to depth)
            }
        }
        enqueue(_commentListState.value.comments, 0)
        _commentReplyStates.value.values.forEach { enqueue(it.replies, 0) }
        while (pending.isNotEmpty()) {
            val (comment, depth) = pending.removeFirst()
            if (comment.id == commentId) return comment
            if (depth < 32) enqueue(comment.replies, depth + 1)
        }
        return null
    }

    /**
     * Gson can populate null collection entries and non-null Kotlin string fields without
     * invoking the constructor. Normalize before copy() or publishing UI state.
     * Track identity on the current path: data-class hashCode/equals recurse through replies.
     */
    private fun mapCommentTree(
        comments: List<CommunityComment?>?,
        transform: (CommunityComment) -> CommunityComment
    ): List<CommunityComment> {
        val path = java.util.Collections.newSetFromMap(
            java.util.IdentityHashMap<CommunityComment, Boolean>()
        )
        fun visit(comment: CommunityComment?, depth: Int): CommunityComment? {
            if (comment == null || !path.add(comment)) return null
            try {
                val replies: List<CommunityComment?>? = comment.replies
                val safe = comment.copy(
                    senderId = comment.senderId.orEmpty(),
                    content = comment.content.orEmpty(),
                    senderNickname = comment.senderNickname.orEmpty(),
                    senderAvatar = comment.senderAvatar.orEmpty(),
                    createTimeText = comment.createTimeText.orEmpty(),
                    isLiked = comment.isLiked.orEmpty().ifEmpty { "0" },
                    // Keep this comment, but cut off malformed excessively deep descendants.
                    replies = if (depth >= 32) emptyList() else
                        replies?.mapNotNull { visit(it, depth + 1) }
                )
                return transform(safe)
            } finally {
                path.remove(comment)
            }
        }
        return comments.orEmpty().mapNotNull { visit(it, 0) }
    }

    /** 列表请求开始后发生的点赞，以及当时尚未完成的点赞，以本地结果为准。 */
    private fun reconcileCommentLikes(
        comments: List<CommunityComment?>?,
        requestVersion: Long,
        pendingAtRequest: Set<Int>
    ): List<CommunityComment> = mapCommentTree(comments) { comment ->
        val update = commentLikeUpdates[comment.id]?.takeIf {
            it.version > requestVersion || comment.id in pendingAtRequest || comment.id in pendingCommentLikes
        }
        if (update == null) comment else comment.copy(isLiked = update.liked, likeNum = update.count)
    }

    private fun recordCommentLike(commentId: Int, liked: String, likeNum: Int) {
        commentLikeVersion += 1
        commentLikeUpdates[commentId] = CommentLikeUpdate(commentLikeVersion, liked, likeNum)
        updateCommentLike(commentId, liked, likeNum)
    }

    private fun updateCommentLike(commentId: Int, liked: String, likeNum: Int) {
        fun applyLikeState(comments: List<CommunityComment?>?) = mapCommentTree(comments) { comment ->
            if (comment.id == commentId) comment.copy(isLiked = liked, likeNum = likeNum) else comment
        }

        _commentListState.update { state ->
            state.copy(comments = applyLikeState(state.comments))
        }
        _commentReplyStates.update { states ->
            states.mapValues { (_, replyState) ->
                replyState.copy(replies = applyLikeState(replyState.replies))
            }
        }
    }

    fun likeComment(commentId: Int) {
        if (!pendingCommentLikes.add(commentId)) return
        val previous = findComment(commentId)
        if (previous == null) {
            pendingCommentLikes.remove(commentId)
            return
        }

        val wasLiked = previous.isLiked == "1"
        val optimisticLiked = if (wasLiked) "0" else "1"
        val optimisticCount = (previous.likeNum + if (wasLiked) -1 else 1).coerceAtLeast(0)
        recordCommentLike(commentId, optimisticLiked, optimisticCount)

        viewModelScope.launch {
            try {
                toggleCommentLike(commentId).getOrThrow()
                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                recordCommentLike(commentId, optimisticLiked, optimisticCount)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                recordCommentLike(commentId, previous.isLiked, previous.likeNum)
                throw cancelled
            } catch (error: Exception) {
                recordCommentLike(commentId, previous.isLiked, previous.likeNum)
                _commentListState.update { it.copy(error = error.message ?: "点赞失败") }
            } finally {
                pendingCommentLikes.remove(commentId)
            }
        }
    }

    fun likePost(postId: Int) = updatePost(postId) { togglePostLike(postId) }

    fun collectPost(postId: Int) = updatePost(postId) { toggleCollection(postId) }

    fun rewardPost(postId: Int, amount: Double) = updatePost(postId) { sendReward(postId, amount) }

    private fun updatePost(postId: Int, request: suspend () -> Result<ApiStatus>) {
        viewModelScope.launch {
            request().onSuccess { loadPostDetail(postId) }
                .onFailure { error ->
                    _postDetailState.update { it.copy(error = error.message ?: "操作失败") }
                }
        }
    }

    /**
     * 删除评论
     */
    fun deleteComment(postId: Int, commentId: Int) {
        viewModelScope.launch {
            removeComment(commentId)
                .onSuccess {
                    loadCommentList(postId)
                }
                .onFailure { error ->
                    _commentListState.value = _commentListState.value.copy(
                        error = error.message ?: "删除评论失败"
                    )
                }
        }
    }
    
    /**
     * 删除文章
     */
    fun deletePost(postId: Int, onSuccess: () -> Unit) {
        viewModelScope.launch {
            removePost(postId).fold(
                onSuccess = {
                    onSuccess()
                },
                onFailure = { error ->
                    _postDetailState.value = _postDetailState.value.copy(
                        error = error.message ?: "删除文章失败"
                    )
                }
            )
        }
    }

    /**
     * 清除错误信息
     */
    fun clearError() {
        _postDetailState.update { it.copy(error = null) }
    }

    fun loadFollowingBoards() {
        if (_followingBoardListState.value.isLoading) return
        _followingBoardListState.update { it.copy(isLoading = true, error = null) }
        viewModelScope.launch {
            getBoardList(typ = 1, size = 1000, page = 1).fold(
                onSuccess = { response ->
                    _followingBoardListState.value = BoardListState(
                        boards = response.data.boards, total = response.data.total
                    )
                },
                onFailure = { error ->
                    _followingBoardListState.update {
                        it.copy(isLoading = false, error = error.message ?: "加载关注分区失败")
                    }
                }
            )
        }
    }

    fun movePost(
        postId: Int,
        targetBaId: Int,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        viewModelScope.launch {
            moveToBoard(postId, targetBaId).fold(
                onSuccess = {
                    loadPostDetail(postId, isRefresh = true)
                    onSuccess()
                },
                onFailure = { error -> onError(error.message ?: "移动文章失败") }
            )
        }
    }

    fun togglePostSticky(
        postId: Int,
        sticky: Boolean,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        viewModelScope.launch {
            setPostSticky(postId).fold(
                onSuccess = {
                    _postDetailState.update { state ->
                        state.copy(post = state.post?.copy(isSticky = if (sticky) 1 else 0))
                    }
                    loadPostDetail(postId, isRefresh = true)
                    onSuccess()
                },
                onFailure = { error ->
                    onError(error.message ?: if (sticky) "置顶文章失败" else "取消置顶失败")
                }
            )
        }
    }

    fun clearCommunityReportState() {
        _communityReportState.value = CommunityReportState()
    }

    fun submitCommunityReport(
        typ: Int,
        id: Int,
        content: String,
        reason: String,
        imageUri: Uri?
    ) {
        if (_communityReportState.value.isSubmitting) return
        _communityReportState.value = CommunityReportState(isSubmitting = true)
        viewModelScope.launch {
            try {
                val imageUrl = imageUri?.let { uri ->
                    val key = uploads.image(uri).getOrThrow().key
                    "https://chat-img.jwznb.com/$key"
                }
                report(typ = typ, id = id, content = content, reason = reason, url = imageUrl).getOrThrow()
                _communityReportState.value = CommunityReportState(success = true)
            } catch (cancelled: CancellationException) {
                _communityReportState.value = CommunityReportState()
                throw cancelled
            } catch (e: Exception) {
                _communityReportState.value = CommunityReportState(
                    error = e.message ?: "举报失败"
                )
            }
        }
    }
}

/**
 * 文章详情状态
 */
data class PostDetailState(
    val post: CommunityPost? = null,
    val board: CommunityBoard? = null,
    val isAdmin: Int = 0,
    val currentUserId: String? = null,
    val isLoading: Boolean = false,
    val isRefreshing: Boolean = false,
    val error: String? = null
)

/**
 * 评论列表状态
 */
data class CommentListState(
    val comments: List<CommunityComment> = emptyList(),
    val isAdmin: Int = 0,
    val total: Int = 0,
    val currentPage: Int = 1,
    val hasMore: Boolean = false,
    val isLoading: Boolean = false,
    val error: String? = null
)

data class CommentReplyListState(
    val replies: List<CommunityComment> = emptyList(),
    val total: Int = 0,
    /** 0表示尚未从回复列表接口成功加载。 */
    val currentPage: Int = 0,
    val hasMore: Boolean = false,
    val isLoading: Boolean = false,
    val error: String? = null,
    val retryPage: Int? = null
)

data class CommunityReportState(
    val isSubmitting: Boolean = false,
    val success: Boolean = false,
    val error: String? = null
)
