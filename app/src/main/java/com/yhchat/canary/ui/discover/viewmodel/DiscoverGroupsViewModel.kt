package com.yhchat.canary.ui.discover

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yhchat.canary.data.endpoint.group.recommend.SearchRecommendedGroups
import com.yhchat.canary.data.endpoint.user.ListRecommendCategories
import com.yhchat.canary.data.endpoint.user.ListRecommendedGroups
import com.yhchat.canary.data.model.RecommendGroup
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class GroupDirectoryState(
    val categories: List<String> = listOf("最新"),
    val loading: Boolean = true,
    val error: String? = null,
    val searchLoading: Boolean = false,
    val results: List<RecommendGroup> = emptyList(),
    val searchError: String? = null
)

@HiltViewModel
class DiscoverGroupsViewModel @Inject constructor(
    categories: ListRecommendCategories,
    private val searchGroups: SearchRecommendedGroups
) : ViewModel() {
    private val state = MutableStateFlow(GroupDirectoryState())
    val uiState = state.asStateFlow()
    private var searchJob: Job? = null

    init {
        viewModelScope.launch {
            val result = categories()
            state.update {
                it.copy(
                    categories = listOf("最新") + result.getOrNull().orEmpty(),
                    loading = false,
                    error = result.exceptionOrNull()?.message
                )
            }
        }
    }

    fun search(keyword: String) {
        searchJob?.cancel()
        state.update { it.copy(searchLoading = keyword.isNotBlank(), results = emptyList(), searchError = null) }
        if (keyword.isBlank()) return
        searchJob = viewModelScope.launch {
            val result = searchGroups(keyword)
            state.update {
                it.copy(
                    searchLoading = false,
                    results = result.getOrNull().orEmpty(),
                    searchError = result.exceptionOrNull()?.let { failure -> failure.message ?: "搜索失败" }
                )
            }
        }
    }
}

data class RecommendedPage(
    val groups: List<RecommendGroup> = emptyList(),
    val page: Int = 0,
    val loading: Boolean = false,
    val hasMore: Boolean = true,
    val error: String? = null
)

@HiltViewModel
class GroupCategoryViewModel @Inject constructor(private val listGroups: ListRecommendedGroups) : ViewModel() {
    private val state = MutableStateFlow(RecommendedPage())
    val uiState = state.asStateFlow()

    fun load(category: String, firstPage: Boolean = false) {
        val previous = state.value
        if (previous.loading || !previous.hasMore || (firstPage && previous.page > 0)) return
        state.value = previous.copy(loading = true, error = null)
        viewModelScope.launch {
            val page = previous.page + 1
            state.value = listGroups(category = category, size = 20, page = page).fold(
                onSuccess = { groups ->
                    val merged = (previous.groups + groups).distinctBy { it.chatId }
                    RecommendedPage(merged, page, hasMore = groups.size >= 20 && merged.size > previous.groups.size)
                },
                onFailure = { previous.copy(error = it.message ?: "加载失败") }
            )
        }
    }
}
