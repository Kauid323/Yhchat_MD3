package com.yhchat.canary.ui.community

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yhchat.canary.data.model.CommunityBoard
import com.yhchat.canary.data.model.CommunityPost
import com.yhchat.canary.data.repository.CommunityRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * 搜索状态
 */
data class SearchState(
    val boards: List<CommunityBoard> = emptyList(),
    val posts: List<CommunityPost> = emptyList(),
    val isLoading: Boolean = false,
    val error: String? = null,
    val keyword: String = "",
    val boardSearchBoards: List<CommunityBoard> = emptyList(),
    val boardSearchKeyword: String = "",
    val boardSearchPage: Int = 0,
    val boardSearchIsLoading: Boolean = false,
    val boardSearchIsLoadingMore: Boolean = false,
    val boardSearchHasMore: Boolean = false,
    val boardSearchError: String? = null
)

/**
 * 搜索ViewModel
 */
class SearchViewModel(
    private val communityRepository: CommunityRepository
) : ViewModel() {
    
    private val _searchState = MutableStateFlow(SearchState())
    val searchState: StateFlow<SearchState> = _searchState.asStateFlow()
    
    private var searchJob: Job? = null
    private var activeSearch: Pair<String, String>? = null
    private var boardSearchJob: Job? = null
    private var activeBoardSearch: Pair<String, String>? = null

    fun search(token: String, keyword: String) {
        val query = keyword.trim()
        if (query.isEmpty()) return
        val request = token to query
        if (activeSearch == request && searchJob?.isActive == true) return

        searchJob?.cancel()
        activeSearch = request
        _searchState.value = SearchState(isLoading = true, keyword = query)
        searchJob = viewModelScope.launch {
            try {
                val response = communityRepository.searchCommunity(
                    token = token,
                    keyword = query,
                    typ = 3,
                    page = 1,
                    size = 100
                )
                coroutineContext.ensureActive()
                _searchState.value = if (response.code == 1) {
                    SearchState(
                        keyword = query,
                        boards = response.data.boards.orEmpty(),
                        posts = response.data.posts.orEmpty()
                    )
                } else {
                    SearchState(keyword = query, error = response.msg.ifBlank { "搜索失败" })
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                coroutineContext.ensureActive()
                _searchState.value = SearchState(keyword = query, error = "搜索失败: ${e.message}")
            }
        }
    }

    fun clearResults() {
        searchJob?.cancel()
        searchJob = null
        activeSearch = null
        boardSearchJob?.cancel()
        boardSearchJob = null
        activeBoardSearch = null
        _searchState.value = SearchState()
    }

    fun searchBoards(token: String, keyword: String) {
        val query = keyword.trim()
        if (query.isEmpty()) return
        val request = token to query
        if (activeBoardSearch == request && boardSearchJob?.isActive == true) return

        boardSearchJob?.cancel()
        activeBoardSearch = request
        _searchState.value = _searchState.value.copy(
            boardSearchBoards = emptyList(),
            boardSearchKeyword = query,
            boardSearchPage = 0,
            boardSearchIsLoading = true,
            boardSearchIsLoadingMore = false,
            boardSearchHasMore = false,
            boardSearchError = null
        )
        boardSearchJob = viewModelScope.launch {
            try {
                val response = communityRepository.searchCommunity(
                    token = token,
                    keyword = query,
                    typ = 4,
                    size = 20,
                    page = 1
                )
                coroutineContext.ensureActive()
                if (response.code == 1) {
                    _searchState.value = _searchState.value.copy(
                        boardSearchBoards = response.data.boards.orEmpty(),
                        boardSearchPage = 1,
                        boardSearchIsLoading = false,
                        boardSearchHasMore = response.data.hasMore,
                        boardSearchError = null
                    )
                } else {
                    _searchState.value = _searchState.value.copy(
                        boardSearchIsLoading = false,
                        boardSearchError = response.msg.ifBlank { "板块搜索失败" }
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                coroutineContext.ensureActive()
                _searchState.value = _searchState.value.copy(
                    boardSearchIsLoading = false,
                    boardSearchError = "板块搜索失败: ${e.message}"
                )
            }
        }
    }

    fun loadMoreBoards(token: String) {
        val state = _searchState.value
        val query = state.boardSearchKeyword
        if (query.isBlank() || state.boardSearchIsLoading || state.boardSearchIsLoadingMore || !state.boardSearchHasMore) return
        if (activeBoardSearch != (token to query)) return

        val nextPage = state.boardSearchPage + 1
        boardSearchJob?.cancel()
        _searchState.value = state.copy(boardSearchIsLoadingMore = true, boardSearchError = null)
        boardSearchJob = viewModelScope.launch {
            try {
                val response = communityRepository.searchCommunity(
                    token = token,
                    keyword = query,
                    typ = 4,
                    size = 20,
                    page = nextPage
                )
                coroutineContext.ensureActive()
                if (response.code == 1) {
                    val current = _searchState.value
                    val knownIds = current.boardSearchBoards.mapTo(mutableSetOf()) { it.id }
                    val appended = response.data.boards.orEmpty().filter { knownIds.add(it.id) }
                    _searchState.value = current.copy(
                        boardSearchBoards = current.boardSearchBoards + appended,
                        boardSearchPage = nextPage,
                        boardSearchIsLoadingMore = false,
                        boardSearchHasMore = response.data.hasMore
                    )
                } else {
                    _searchState.value = _searchState.value.copy(
                        boardSearchIsLoadingMore = false,
                        boardSearchError = response.msg.ifBlank { "加载更多失败" }
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                coroutineContext.ensureActive()
                _searchState.value = _searchState.value.copy(
                    boardSearchIsLoadingMore = false,
                    boardSearchError = "加载更多失败: ${e.message}"
                )
            }
        }
    }
}
