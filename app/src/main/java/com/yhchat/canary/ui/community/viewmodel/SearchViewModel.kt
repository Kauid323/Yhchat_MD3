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
    val keyword: String = ""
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
        _searchState.value = SearchState()
    }
}
