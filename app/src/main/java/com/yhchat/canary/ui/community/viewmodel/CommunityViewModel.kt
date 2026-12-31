package com.yhchat.canary.ui.community

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yhchat.canary.data.model.CommunityBoard
import com.yhchat.canary.data.model.CommunityPost
import com.yhchat.canary.data.endpoint.community.ba.CreateBoard
import com.yhchat.canary.data.endpoint.community.ba.DeleteBoard
import com.yhchat.canary.data.endpoint.community.ba.EditBoard
import com.yhchat.canary.data.endpoint.community.ba.GetBaFollowerList
import com.yhchat.canary.data.endpoint.community.ba.GetBoardList
import com.yhchat.canary.data.endpoint.community.ba.ManageBoard
import com.yhchat.canary.data.endpoint.community.posts.DeletePost
import com.yhchat.canary.data.endpoint.community.posts.GetCollectPostList
import com.yhchat.canary.data.endpoint.community.posts.GetMyPostList
import com.yhchat.canary.data.endpoint.community.posts.GetPostList
import com.yhchat.canary.data.endpoint.community.posts.GetRecommendPostList
import com.yhchat.canary.utils.upload.AttachmentUploader
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 社区ViewModel
 */
@HiltViewModel
class CommunityViewModel @Inject constructor(
    private val uploads: AttachmentUploader,
    private val createBoardEndpoint: CreateBoard,
    private val deleteBoardEndpoint: DeleteBoard,
    private val deletePostEndpoint: DeletePost,
    private val editBoardEndpoint: EditBoard,
    private val getBaFollowerList: GetBaFollowerList,
    private val getBoardList: GetBoardList,
    private val getCollectPostList: GetCollectPostList,
    private val getMyPostList: GetMyPostList,
    private val getPostList: GetPostList,
    private val getRecommendPostList: GetRecommendPostList,
    private val manageBoardEndpoint: ManageBoard
) : ViewModel() {
    
    // 分区列表状态
    private val _boardListState = MutableStateFlow(BoardListState())
    val boardListState: StateFlow<BoardListState> = _boardListState.asStateFlow()
    
    // 关注分区列表状态
    private val _followingBoardListState = MutableStateFlow(BoardListState())
    val followingBoardListState: StateFlow<BoardListState> = _followingBoardListState.asStateFlow()
    
    // 全部分区列表状态
    private val _allBoardListState = MutableStateFlow(BoardListState())
    val allBoardListState: StateFlow<BoardListState> = _allBoardListState.asStateFlow()

    private val _createdBoardListState = MutableStateFlow(BoardListState())
    val createdBoardListState: StateFlow<BoardListState> = _createdBoardListState.asStateFlow()
    
    // 我的文章列表状态
    private val _myPostListState = MutableStateFlow(MyPostListState())
    val myPostListState: StateFlow<MyPostListState> = _myPostListState.asStateFlow()

    // 我的收藏文章列表状态
    private val _collectPostListState = MutableStateFlow(CollectPostListState())
    val collectPostListState: StateFlow<CollectPostListState> = _collectPostListState.asStateFlow()
    
    private val _recommendPostListState = MutableStateFlow(RecommendPostListState())
    val recommendPostListState: StateFlow<RecommendPostListState> = _recommendPostListState.asStateFlow()

    private val _latestPostListState = MutableStateFlow(CommunityPostListState())
    val latestPostListState: StateFlow<CommunityPostListState> = _latestPostListState.asStateFlow()
    
    private val _oldestPostListState = MutableStateFlow(CommunityPostListState())
    val oldestPostListState: StateFlow<CommunityPostListState> = _oldestPostListState.asStateFlow()
    private var oldestPostJob: Job? = null

    fun loadOldestPostList(page: Int = 1, isRefresh: Boolean = false) {
        val current = _oldestPostListState.value
        if (page > 1 && (current.isLoading || current.isRefreshing || !current.hasMore)) return
        oldestPostJob?.cancel()
        _oldestPostListState.value = current.copy(
            isLoading = !isRefresh, isRefreshing = isRefresh, error = null
        )
        oldestPostJob = viewModelScope.launch {
            val result = getPostList(baId = 1, typ = 3, size = 20, page = page)
            kotlinx.coroutines.currentCoroutineContext().ensureActive()
            result.onSuccess { response ->
                val posts = (if (page == 1) response.data.posts else current.posts + response.data.posts).distinctBy { it.id }
                _oldestPostListState.value = current.copy(
                    posts = posts, currentPage = page, total = response.data.total,
                    hasMore = posts.size < response.data.total && response.data.posts.isNotEmpty(),
                    isLoading = false, isRefreshing = false, error = null
                )
            }.onFailure { error ->
                _oldestPostListState.value = _oldestPostListState.value.copy(
                    isLoading = false, isRefreshing = false, error = error.message ?: "加载最旧文章失败"
                )
            }
        }
    }

    fun loadMoreOldestPosts() {
        loadOldestPostList(page = _oldestPostListState.value.currentPage + 1)
    }

    // One in-flight request per board tab; refreshing a tab replaces only its own request.
    private val boardJobs = mutableMapOf<Int, Job>()

    private fun loadBoards(typ: Int, state: MutableStateFlow<BoardListState>, refresh: Boolean = false) {
        boardJobs[typ]?.cancel()
        state.value = state.value.copy(isLoading = !refresh, isRefreshing = refresh, error = null)
        boardJobs[typ] = viewModelScope.launch {
            val result = getBoardList(typ = typ, size = 1000, page = 1)
            coroutineContext.ensureActive()
            state.value = result.fold(
                onSuccess = { BoardListState(boards = it.data.boards, total = it.data.total, hasMore = false) },
                onFailure = { state.value.copy(isLoading = false, isRefreshing = false, error = it.message ?: "加载分区列表失败") }
            )
        }
    }

    fun loadBoardList() = loadBoards(2, _boardListState)
    fun refreshBoardList() = loadBoards(2, _boardListState, refresh = true)
    fun loadFollowingBoardList() = loadBoards(1, _followingBoardListState)
    fun refreshFollowingBoardList() = loadBoards(1, _followingBoardListState, refresh = true)
    fun loadCreatedBoardList() = loadBoards(3, _createdBoardListState)
    fun refreshCreatedBoardList() = loadBoards(3, _createdBoardListState, refresh = true)
    fun loadAllBoardList() = loadBoards(4, _allBoardListState)
    fun refreshAllBoardList() = loadBoards(4, _allBoardListState, refresh = true)

    private var recommendPostJob: Job? = null

    fun loadRecommendPostList(page: Int = 1, isRefresh: Boolean = false) {
        if (page > 1 && recommendPostJob?.isActive == true) return
        recommendPostJob?.cancel()
        recommendPostJob = viewModelScope.launch {
            if (isRefresh) {
                _recommendPostListState.value = _recommendPostListState.value.copy(isRefreshing = true, isLoading = false, error = null)
            } else {
                _recommendPostListState.value = _recommendPostListState.value.copy(isLoading = true, isRefreshing = false, error = null)
            }

            getRecommendPostList(
                size = 20,
                page = page
            ).fold(
                onSuccess = { response ->
                    val newPosts = if (page == 1) {
                        response.data.posts
                    } else {
                        _recommendPostListState.value.posts + response.data.posts
                    }
                    _recommendPostListState.value = _recommendPostListState.value.copy(
                        isLoading = false,
                        isRefreshing = false,
                        posts = newPosts,
                        total = response.data.total,
                        currentPage = page,
                        hasMore = response.data.posts.isNotEmpty() && newPosts.size < response.data.total,
                        error = null
                    )
                },
                onFailure = { error ->
                    _recommendPostListState.value = _recommendPostListState.value.copy(
                        isLoading = false,
                        isRefreshing = false,
                        error = error.message ?: "加载推荐文章失败"
                    )
                }
            )
        }
    }

    fun loadMoreRecommendPosts() {
        val current = _recommendPostListState.value
        if (current.isLoading || current.isRefreshing || !current.hasMore) return
        loadRecommendPostList(page = current.currentPage + 1, isRefresh = false)
    }

    private var latestPostJob: Job? = null

    fun loadLatestPostList(page: Int = 1, isRefresh: Boolean = false) {
        if (page > 1 && latestPostJob?.isActive == true) return
        latestPostJob?.cancel()
        latestPostJob = viewModelScope.launch {
            if (isRefresh) {
                _latestPostListState.value = _latestPostListState.value.copy(
                    isRefreshing = true,
                    isLoading = false,
                    error = null
                )
            } else {
                _latestPostListState.value = _latestPostListState.value.copy(
                    isLoading = true,
                    isRefreshing = false,
                    error = null
                )
            }

            getPostList(
                baId = 0,
                typ = 4,
                size = 20,
                page = page
            ).fold(
                onSuccess = { response ->
                    val newPosts = if (page == 1) {
                        response.data.posts
                    } else {
                        _latestPostListState.value.posts + response.data.posts
                    }
                    _latestPostListState.value = _latestPostListState.value.copy(
                        isLoading = false,
                        isRefreshing = false,
                        posts = newPosts,
                        total = response.data.total,
                        currentPage = page,
                        hasMore = response.data.posts.isNotEmpty() && newPosts.size < response.data.total,
                        error = null
                    )
                },
                onFailure = { error ->
                    _latestPostListState.value = _latestPostListState.value.copy(
                        isLoading = false,
                        isRefreshing = false,
                        error = error.message ?: "加载最新文章失败"
                    )
                }
            )
        }
    }

    fun loadMoreLatestPosts() {
        val current = _latestPostListState.value
        if (current.isLoading || current.isRefreshing || !current.hasMore) return
        loadLatestPostList(page = current.currentPage + 1, isRefresh = false)
    }

    fun refreshLatestPostList() {
        loadLatestPostList(page = 1, isRefresh = true)
    }

    /**
     * 加载我的收藏文章列表
     */
    private var collectPostJob: Job? = null

    fun loadCollectPostList(page: Int = 1, isRefresh: Boolean = false) {
        if (page > 1 && collectPostJob?.isActive == true) return
        collectPostJob?.cancel()
        collectPostJob = viewModelScope.launch {
            if (isRefresh) {
                _collectPostListState.value = _collectPostListState.value.copy(isRefreshing = true, isLoading = false, error = null)
            } else {
                _collectPostListState.value = _collectPostListState.value.copy(isLoading = true, isRefreshing = false, error = null)
            }

            getCollectPostList(
                size = 20,
                page = page
            ).fold(
                onSuccess = { response ->
                    val newPosts = if (page == 1) {
                        response.data.posts
                    } else {
                        _collectPostListState.value.posts + response.data.posts
                    }

                    _collectPostListState.value = _collectPostListState.value.copy(
                        isLoading = false,
                        isRefreshing = false,
                        posts = newPosts,
                        total = response.data.total,
                        currentPage = page,
                        hasMore = response.data.posts.isNotEmpty() && newPosts.size < response.data.total
                    )
                },
                onFailure = { error ->
                    _collectPostListState.value = _collectPostListState.value.copy(
                        isLoading = false,
                        isRefreshing = false,
                        error = error.message ?: "加载我的收藏失败"
                    )
                }
            )
        }
    }

    fun loadMoreCollectPosts() {
        val current = _collectPostListState.value
        if (current.isLoading || current.isRefreshing || !current.hasMore) return
        loadCollectPostList(page = current.currentPage + 1, isRefresh = false)
    }

    fun refreshCollectPostList() {
        loadCollectPostList(page = 1, isRefresh = true)
    }

    fun loadBaFollowerTotal(
        baId: Int,
        onSuccess: (Int) -> Unit,
        onError: (String) -> Unit
    ) {
        viewModelScope.launch {
            getBaFollowerList(
                baId = baId,
                size = 1,
                page = 1,
                memberName = ""
            ).fold(
                onSuccess = { resp ->
                    onSuccess(resp.data.total)
                },
                onFailure = { e ->
                    onError(e.message ?: "获取关注者数量失败")
                }
            )
        }
    }

    fun editBoard(
        baId: Int,
        name: String,
        avatar: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        viewModelScope.launch {
            editBoardEndpoint(
                baId = baId,
                name = name,
                avatar = avatar
            ).fold(
                onSuccess = {
                    onSuccess()
                    refreshCreatedBoardList()
                },
                onFailure = { error ->
                    onError(error.message ?: "编辑分区失败")
                }
            )
        }
    }

    fun deleteBoard(
        baId: Int,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        viewModelScope.launch {
            deleteBoardEndpoint(
                baId = baId
            ).fold(
                onSuccess = {
                    onSuccess()
                    refreshCreatedBoardList()
                },
                onFailure = { error ->
                    onError(error.message ?: "删除分区失败")
                }
            )
        }
    }

    /**
     * 加载我的文章列表（一次性加载全部）
     */
    private var myPostJob: Job? = null

    fun loadMyPostList(page: Int = 1, isRefresh: Boolean = false) {
        if (page > 1 && myPostJob?.isActive == true) return
        myPostJob?.cancel()
        myPostJob = viewModelScope.launch {
            if (isRefresh) {
                _myPostListState.value = _myPostListState.value.copy(isRefreshing = true, isLoading = false, error = null)
            } else {
                _myPostListState.value = _myPostListState.value.copy(isLoading = true, isRefreshing = false, error = null)
            }
            
            getMyPostList(
                size = 9000,  // 一次性加载所有文章
                page = page
            ).fold(
                onSuccess = { response ->
                    _myPostListState.value = _myPostListState.value.copy(
                        isLoading = false,
                        isRefreshing = false,
                        posts = response.data.posts,
                        total = response.data.total,
                        currentPage = page
                    )
                },
                onFailure = { error ->
                    _myPostListState.value = _myPostListState.value.copy(
                        isLoading = false,
                        isRefreshing = false,
                        error = error.message ?: "加载我的文章列表失败"
                    )
                }
            )
        }
    }
    
    /**
     * 删除文章
     */
    fun deletePost(postId: Int) {
        viewModelScope.launch {
            deletePostEndpoint(postId).fold(
                onSuccess = {
                    // 删除成功，从列表中移除该文章
                    val currentPosts = _myPostListState.value.posts
                    val updatedPosts = currentPosts.filter { it.id != postId }
                    _myPostListState.value = _myPostListState.value.copy(
                        posts = updatedPosts,
                        total = _myPostListState.value.total - 1
                    )
                },
                onFailure = { error ->
                    _myPostListState.value = _myPostListState.value.copy(
                        error = error.message ?: "删除文章失败"
                    )
                }
            )
        }
    }
    
    /**
     * 刷新我的文章列表
     */
    fun refreshMyPostList() {
        loadMyPostList(page = 1, isRefresh = true)
    }

    /**
     * 创建分区
     */
    fun createBoard(name: String, avatar: String, onSuccess: (Int) -> Unit, onError: (String) -> Unit) {
        viewModelScope.launch {
            createBoardEndpoint(name, avatar).fold(
                onSuccess = { response ->
                    onSuccess(response.data.id)
                    loadBoardList()
                    loadAllBoardList()
                    loadCreatedBoardList()
                },
                onFailure = { onError(it.message ?: "创建分区失败") }
            )
        }
    }

    suspend fun uploadBoardAvatar(uri: android.net.Uri): Result<String> =
        uploads.image(uri).map { "https://chat-img.jwznb.com/${it.key}" }

    fun manageBoard(
        baId: Int,
        visibleRange: Int,
        publishAuthority: Int,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        viewModelScope.launch {
            manageBoardEndpoint(
                baId = baId,
                visibleRange = visibleRange,
                publishAuthority = publishAuthority
            ).fold(
                onSuccess = {
                    onSuccess()
                    refreshCreatedBoardList()
                },
                onFailure = { error ->
                    onError(error.message ?: "管理分区失败")
                }
            )
        }
    }
    
    fun clearError() {
        _boardListState.value = _boardListState.value.copy(error = null)
        _followingBoardListState.value = _followingBoardListState.value.copy(error = null)
        _allBoardListState.value = _allBoardListState.value.copy(error = null)
        _createdBoardListState.value = _createdBoardListState.value.copy(error = null)
        _myPostListState.value = _myPostListState.value.copy(error = null)
        _collectPostListState.value = _collectPostListState.value.copy(error = null)
        _recommendPostListState.value = _recommendPostListState.value.copy(error = null)
        _latestPostListState.value = _latestPostListState.value.copy(error = null)
    }
}

data class RecommendPostListState(
    val isLoading: Boolean = false,
    val isRefreshing: Boolean = false,
    val posts: List<CommunityPost> = emptyList(),
    val total: Int = 0,
    val currentPage: Int = 1,
    val hasMore: Boolean = false,
    val error: String? = null
)

data class CommunityPostListState(
    val isLoading: Boolean = false,
    val isRefreshing: Boolean = false,
    val posts: List<CommunityPost> = emptyList(),
    val total: Int = 0,
    val currentPage: Int = 1,
    val hasMore: Boolean = false,
    val boardId: Int? = null,
    val error: String? = null
)

/**
 * 分区列表状态
 */
data class BoardListState(
    val isLoading: Boolean = false,
    val isRefreshing: Boolean = false,
    val boards: List<CommunityBoard> = emptyList(),
    val total: Int = 0,
    val currentPage: Int = 1,
    val hasMore: Boolean = false,
    val error: String? = null
)

/**
 * 我的文章列表状态
 */
data class MyPostListState(
    val isLoading: Boolean = false,
    val isRefreshing: Boolean = false,
    val posts: List<CommunityPost> = emptyList(),
    val total: Int = 0,
    val currentPage: Int = 1,
    val error: String? = null
)

data class CollectPostListState(
    val isLoading: Boolean = false,
    val isRefreshing: Boolean = false,
    val posts: List<CommunityPost> = emptyList(),
    val total: Int = 0,
    val currentPage: Int = 1,
    val hasMore: Boolean = false,
    val error: String? = null
)
