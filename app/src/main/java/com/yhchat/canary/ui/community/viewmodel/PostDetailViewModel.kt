package com.yhchat.canary.ui.community

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yhchat.canary.data.model.CommunityBoard
import com.yhchat.canary.data.model.CommunityComment
import com.yhchat.canary.data.model.CommunityPost
import com.yhchat.canary.data.repository.CommunityRepository
import com.yhchat.canary.data.repository.FriendRepository
import com.yhchat.canary.data.repository.TokenRepository
import com.yhchat.canary.data.repository.UserRepository
import com.yhchat.canary.proto.user.address_book_list
import com.yhchat.canary.utils.ImageUploadUtil
import dagger.hilt.android.lifecycle.HiltViewModel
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
    private val communityRepository: CommunityRepository,
    private val tokenRepository: TokenRepository,
    private val userRepository: UserRepository,
    private val friendRepository: com.yhchat.canary.data.repository.FriendRepository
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
    
    private var postDetailJob: kotlinx.coroutines.Job? = null

    /** 编辑保存后只刷新正文详情，不重置评论、滚动位置或显示加载占位。 */
    fun refreshPostAfterEdit(postId: Int) {
        postDetailJob?.cancel()
        postDetailJob = viewModelScope.launch {
            try {
                val token = tokenRepository.getTokenSync()
                check(!token.isNullOrBlank() && postId > 0) { "无法刷新文章，请重新登录后重试" }
                _postDetailState.update { it.copy(isLoading = false, isRefreshing = false, error = null) }
                val response = communityRepository.getPostDetail(token, postId).getOrThrow()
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

    /**
     * 使用TokenRepository获取token并加载文章详情
     */
    fun loadPostDetailWithToken(postId: Int, isRefresh: Boolean = false) {
        viewModelScope.launch {
            try {
                val token = tokenRepository.getTokenSync()
                if (token != null && postId > 0) {
                    loadPostDetail(token, postId, isRefresh)
                } else {
                    _postDetailState.value = _postDetailState.value.copy(
                        isLoading = false,
                        isRefreshing = false,
                        error = if (token == null) "未登录" else "无效的文章ID"
                    )
                }
            } catch (e: Exception) {
                _postDetailState.value = _postDetailState.value.copy(
                    isLoading = false,
                    isRefreshing = false,
                    error = "获取登录信息失败: ${e.message}"
                )
            }
        }
    }

    /**
     * 加载文章详情
     */
    fun loadPostDetail(token: String, postId: Int, isRefresh: Boolean = false) {
        postDetailJob?.cancel()
        postDetailJob = viewModelScope.launch {
            if (isRefresh) {
                _postDetailState.value = _postDetailState.value.copy(isRefreshing = true, error = null)
            } else {
                _postDetailState.value = _postDetailState.value.copy(isLoading = true, error = null)
            }
            
            communityRepository.getPostDetail(token, postId)
                .onSuccess { response ->
                    kotlinx.coroutines.currentCoroutineContext().ensureActive()
                    // 获取用户信息以确认当前用户ID
                    userRepository.getUserProfile().fold(
                        onSuccess = { userProfile ->
                            kotlinx.coroutines.currentCoroutineContext().ensureActive()
                            _postDetailState.value = PostDetailState(
                                post = response.data.post,
                                board = response.data.board,
                                isAdmin = response.data.isAdmin,
                                currentUserId = userProfile.userId,
                                isLoading = false,
                                isRefreshing = false,
                                error = null
                            )
                        },
                        onFailure = {
                            kotlinx.coroutines.currentCoroutineContext().ensureActive()
                            // 如果获取用户信息失败，回退到本地存储的ID
                            _postDetailState.value = PostDetailState(
                                post = response.data.post,
                                board = response.data.board,
                                isAdmin = response.data.isAdmin,
                                currentUserId = tokenRepository.getUserIdSync(),
                                isLoading = false,
                                isRefreshing = false,
                                error = null
                            )
                        }
                    )
                    
                    // 同时加载评论列表(仅在初次加载或非刷新时)
                    if (!isRefresh || _commentListState.value.comments.isEmpty()) {
                        loadCommentListWithToken(postId)
                    }
                }
                .onFailure { error ->
                    kotlinx.coroutines.currentCoroutineContext().ensureActive()
                    _postDetailState.value = _postDetailState.value.copy(
                        isLoading = false,
                        isRefreshing = false,
                        error = error.message
                    )
                }
        }
    }
    
    /**
     * 使用TokenRepository加载评论列表
     */
    fun loadCommentListWithToken(postId: Int, page: Int = 1) {
        if (page == 1 && replyStatePostId != postId) {
            replyStatePostId = postId
            replyRequestVersion += 1
            pendingReplyRefreshes.clear()
            _commentReplyStates.value = emptyMap()
        }
        viewModelScope.launch {
            try {
                val token = tokenRepository.getTokenSync()
                if (token != null) {
                    loadCommentList(token, postId, page)
                } else {
                    _commentListState.value = _commentListState.value.copy(error = "未登录")
                }
            } catch (e: Exception) {
                _commentListState.value = _commentListState.value.copy(error = "获取登录信息失败: ${e.message}")
            }
        }
    }

    /**
     * 加载评论列表
     */
    fun loadCommentList(token: String, postId: Int, page: Int = 1) {
        viewModelScope.launch {
            if (page == 1) {
                _commentListState.value = _commentListState.value.copy(isLoading = true, error = null)
            }
            
            val likeVersion = commentLikeVersion
            val pendingLikes = pendingCommentLikes.toSet()
            communityRepository.getCommentList(token, postId, page = page)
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
    fun loadCommentRepliesWithToken(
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
                val token = tokenRepository.getTokenSync()
                check(!token.isNullOrBlank()) { "未登录" }
                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                if (requestVersion != replyRequestVersion || replyStatePostId != postId) return@launch

                val likeVersion = commentLikeVersion
                val pendingLikes = pendingCommentLikes.toSet()
                val response = communityRepository.getCommentReplyList(token, parentCommentId, page = page)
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
                        loadCommentRepliesWithToken(postId, parentCommentId, refresh = true)
                    }
                }
            }
        }
    }

    /**
     * 使用TokenRepository点赞文章
     */
    fun likePostWithToken(postId: Int) {
        viewModelScope.launch {
            try {
                val token = tokenRepository.getTokenSync()
                if (token != null) {
                    likePost(token, postId)
                } else {
                    _postDetailState.value = _postDetailState.value.copy(error = "未登录")
                }
            } catch (e: Exception) {
                _postDetailState.value = _postDetailState.value.copy(error = "获取登录信息失败: ${e.message}")
            }
        }
    }

    /**
     * 使用TokenRepository收藏文章
     */
    fun collectPostWithToken(postId: Int) {
        viewModelScope.launch {
            try {
                val token = tokenRepository.getTokenSync()
                if (token != null) {
                    collectPost(token, postId)
                } else {
                    _postDetailState.value = _postDetailState.value.copy(error = "未登录")
                }
            } catch (e: Exception) {
                _postDetailState.value = _postDetailState.value.copy(error = "获取登录信息失败: ${e.message}")
            }
        }
    }

    /**
     * 使用TokenRepository打赏文章
     */
    fun rewardPostWithToken(postId: Int, amount: Double) {
        viewModelScope.launch {
            try {
                val token = tokenRepository.getTokenSync()
                if (token != null) {
                    rewardPost(token, postId, amount)
                } else {
                    _postDetailState.value = _postDetailState.value.copy(error = "未登录")
                }
            } catch (e: Exception) {
                _postDetailState.value = _postDetailState.value.copy(error = "获取登录信息失败: ${e.message}")
            }
        }
    }

    /**
     * 使用TokenRepository评论文章
     */
    fun commentPostWithToken(
        postId: Int,
        content: String,
        commentId: Int = 0,
        onSuccess: () -> Unit = {}
    ) {
        if (_commentSending.value) return
        _commentSending.value = true
        _commentListState.update { it.copy(error = null) }
        viewModelScope.launch {
            // 整个「取 token → 发请求 → 重载列表」算一次发送，所以状态包在最外层。
            // 之前放在内层 commentPost 里，token 为 null 那条路不会把它置 true，
            // 面板上的发送键就会一直不转、看起来像没反应。
            try {
                val token = tokenRepository.getTokenSync()
                if (token != null) {
                    communityRepository.commentPost(token, postId, content, commentId)
                        .onSuccess {
                            // 刷新顶层评论计数，并按所属楼层刷新回复列表。
                            loadCommentList(token, postId, 1)
                            if (commentId > 0) {
                                loadCommentRepliesWithToken(postId, commentId, refresh = true)
                            }
                            onSuccess()
                        }
                        .onFailure { error ->
                            _commentListState.value =
                                _commentListState.value.copy(error = error.message)
                        }
                } else {
                    _commentListState.value = _commentListState.value.copy(error = "未登录")
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                _commentListState.value =
                    _commentListState.value.copy(error = "获取登录信息失败: ${e.message}")
            } finally {
                // 放 finally：异常或取消也要把发送键放开
                _commentSending.value = false
            }
        }
    }

    /**
     * 使用TokenRepository加载更多评论
     */
    fun loadMoreCommentsWithToken(postId: Int) {
        val currentPage = _commentListState.value.currentPage
        if (_commentListState.value.hasMore && !_commentListState.value.isLoading) {
            loadCommentListWithToken(postId, currentPage + 1)
        }
    }

    /**
     * 使用TokenRepository点赞评论
     */
    fun likeCommentWithToken(postId: Int, commentId: Int) {
        toggleCommentLike(commentId) { tokenRepository.getTokenSync() }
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

    private fun toggleCommentLike(commentId: Int, tokenProvider: suspend () -> String?) {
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
                val token = tokenProvider()
                check(!token.isNullOrBlank()) { "未登录" }
                communityRepository.likeComment(token, commentId).getOrThrow()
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


    /**
     * 使用TokenRepository删除评论
     */
    fun deleteCommentWithToken(postId: Int, commentId: Int) {
        viewModelScope.launch {
            try {
                val token = tokenRepository.getTokenSync()
                if (token != null) {
                    deleteComment(token, postId, commentId)
                } else {
                    _commentListState.value = _commentListState.value.copy(error = "未登录")
                }
            } catch (e: Exception) {
                _commentListState.value = _commentListState.value.copy(error = "获取登录信息失败: ${e.message}")
            }
        }
    }

    /**
     * 点赞文章
     */
    fun likePost(token: String, postId: Int) {
        viewModelScope.launch {
            communityRepository.likePost(token, postId)
                .onSuccess {
                    // 重新加载文章详情以获取最新状态
                    loadPostDetail(token, postId)
                }
                .onFailure { error ->
                    _postDetailState.value = _postDetailState.value.copy(error = error.message)
                }
        }
    }
    
    /**
     * 收藏文章
     */
    fun collectPost(token: String, postId: Int) {
        viewModelScope.launch {
            communityRepository.collectPost(token, postId)
                .onSuccess {
                    // 重新加载文章详情以获取最新状态
                    loadPostDetail(token, postId)
                }
                .onFailure { error ->
                    _postDetailState.value = _postDetailState.value.copy(error = error.message)
                }
        }
    }
    
    /**
     * 打赏文章
     */
    fun rewardPost(token: String, postId: Int, amount: Double) {
        viewModelScope.launch {
            communityRepository.rewardPost(token, postId, amount)
                .onSuccess {
                    // 重新加载文章详情以获取最新状态
                    loadPostDetail(token, postId)
                }
                .onFailure { error ->
                    _postDetailState.value = _postDetailState.value.copy(error = error.message)
                }
        }
    }
    
    /**
     * 评论文章
     */
    fun commentPost(token: String, postId: Int, content: String, commentId: Int = 0) {
        viewModelScope.launch {
            _commentSending.value = true
            try {
                communityRepository.commentPost(token, postId, content, commentId)
                    .onSuccess {
                        // 重新加载评论列表
                        loadCommentList(token, postId, 1)
                    }
                    .onFailure { error ->
                        _commentListState.value = _commentListState.value.copy(error = error.message)
                    }
            } finally {
                // 放在 finally：取消或异常也要把按钮放开，否则面板会一直卡在转圈
                _commentSending.value = false
            }
        }
    }
    
    /**
     * 加载更多评论
     */
    fun loadMoreComments(token: String, postId: Int) {
        val currentPage = _commentListState.value.currentPage
        if (_commentListState.value.hasMore && !_commentListState.value.isLoading) {
            loadCommentList(token, postId, currentPage + 1)
        }
    }
    
    /**
     * 点赞评论
     */
    fun likeComment(token: String, postId: Int, commentId: Int) {
        toggleCommentLike(commentId) { token }
    }

    /**
     * 删除评论
     */
    fun deleteComment(token: String, postId: Int, commentId: Int) {
        viewModelScope.launch {
            communityRepository.deleteComment(token, commentId)
                .onSuccess {
                    loadCommentList(token, postId, 1)
                }
                .onFailure { error ->
                    _commentListState.value = _commentListState.value.copy(
                        error = error.message ?: "删除评论失败"
                    )
                }
        }
    }
    
    /**
     * 使用TokenRepository刷新文章详情
     */
    fun refreshPostDetailWithToken(postId: Int) {
        loadPostDetailWithToken(postId, isRefresh = true)
    }

    /**
     * 删除文章
     */
    fun deletePost(token: String, postId: Int, onSuccess: () -> Unit) {
        viewModelScope.launch {
            communityRepository.deletePost(token, postId).fold(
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
     * 刷新文章详情
     */
    fun refreshPostDetail(token: String, postId: Int) {
        loadPostDetail(token, postId, isRefresh = true)
    }
    
    /**
     * 清除错误信息
     */
    fun clearError() {
        _postDetailState.value = _postDetailState.value.copy(error = null)
        _commentListState.value = _commentListState.value.copy(error = null)
        _followingBoardListState.value = _followingBoardListState.value.copy(error = null)
    }

    fun loadFollowingBoardsWithToken() {
        viewModelScope.launch {
            _followingBoardListState.value = _followingBoardListState.value.copy(isLoading = true, error = null)
            try {
                val token = tokenRepository.getTokenSync()
                if (token.isNullOrBlank()) {
                    _followingBoardListState.value = _followingBoardListState.value.copy(
                        isLoading = false,
                        error = "未登录"
                    )
                    return@launch
                }

                communityRepository.getFollowingBoardList(
                    token = token,
                    typ = 1,
                    size = 1000,
                    page = 1
                ).fold(
                    onSuccess = { response ->
                        _followingBoardListState.value = _followingBoardListState.value.copy(
                            isLoading = false,
                            boards = response.data.boards,
                            total = response.data.total,
                            currentPage = 1,
                            hasMore = false,
                            error = null
                        )
                    },
                    onFailure = { error ->
                        _followingBoardListState.value = _followingBoardListState.value.copy(
                            isLoading = false,
                            error = error.message ?: "加载关注分区失败"
                        )
                    }
                )
            } catch (e: Exception) {
                _followingBoardListState.value = _followingBoardListState.value.copy(
                    isLoading = false,
                    error = "获取登录信息失败: ${e.message}"
                )
            }
        }
    }

    fun movePostWithToken(
        postId: Int,
        targetBaId: Int,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        viewModelScope.launch {
            try {
                val token = tokenRepository.getTokenSync()
                if (token.isNullOrBlank()) {
                    onError("未登录")
                    return@launch
                }

                communityRepository.movePost(token, postId, targetBaId).fold(
                    onSuccess = {
                        loadPostDetail(token, postId, isRefresh = true)
                        onSuccess()
                    },
                    onFailure = { error ->
                        val msg = error.message ?: "移动文章失败"
                        _postDetailState.value = _postDetailState.value.copy(error = msg)
                        onError(msg)
                    }
                )
            } catch (e: Exception) {
                onError("移动文章失败: ${e.message}")
            }
        }
    }

    fun togglePostStickyWithToken(
        postId: Int,
        sticky: Boolean,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        viewModelScope.launch {
            try {
                val token = tokenRepository.getTokenSync()
                if (token.isNullOrBlank()) {
                    onError("未登录")
                    return@launch
                }

                communityRepository.setPostSticky(token, postId).fold(
                    onSuccess = {
                        _postDetailState.value = _postDetailState.value.copy(
                            post = _postDetailState.value.post?.copy(
                                isSticky = if (sticky) 1 else 0
                            )
                        )
                        loadPostDetail(token, postId, isRefresh = true)
                        onSuccess()
                    },
                    onFailure = { error ->
                        val msg = error.message ?: if (sticky) "置顶文章失败" else "取消置顶失败"
                        _postDetailState.value = _postDetailState.value.copy(error = msg)
                        onError(msg)
                    }
                )
            } catch (e: Exception) {
                onError((if (sticky) "置顶文章失败" else "取消置顶失败") + ": ${e.message}")
            }
        }
    }

    fun clearCommunityReportState() {
        _communityReportState.value = CommunityReportState()
    }

    fun submitCommunityReport(
        context: Context,
        typ: Int,
        id: Int,
        content: String,
        reason: String,
        imageUri: Uri?
    ) {
        viewModelScope.launch {
            _communityReportState.value = CommunityReportState(isSubmitting = true)
            try {
                val token = tokenRepository.getTokenSync()
                    ?: throw IllegalStateException("未登录")

                var imageUrl: String? = null
                if (imageUri != null) {
                    val uploadToken = communityRepository.getQiniuImageToken(token).getOrElse { throw it }
                    val uploadResult = ImageUploadUtil.uploadImage(
                        context = context,
                        imageUri = imageUri,
                        uploadToken = uploadToken
                    ).getOrElse { throw it }
                    imageUrl = "https://chat-img.jwznb.com/${uploadResult.key}"
                }

                communityRepository.submitCommunityReport(
                    token = token,
                    typ = typ,
                    id = id,
                    content = content,
                    reason = reason,
                    url = imageUrl
                ).fold(
                    onSuccess = {
                        _communityReportState.value = CommunityReportState(success = true)
                    },
                    onFailure = { error ->
                        _communityReportState.value = CommunityReportState(
                            error = error.message ?: "举报失败"
                        )
                    }
                )
            } catch (e: Exception) {
                _communityReportState.value = CommunityReportState(
                    error = e.message ?: "举报失败"
                )
            }
        }
    }
    
    /**
     * 异步获取当前token
     */
    suspend fun getTokenAsync(): String {
        return tokenRepository.getTokenSync() ?: ""
    }
    
    /**
     * 获取通讯录列表
     */
    suspend fun getAddressBookList(): Result<address_book_list> {
        return friendRepository.getAddressBookList()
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
