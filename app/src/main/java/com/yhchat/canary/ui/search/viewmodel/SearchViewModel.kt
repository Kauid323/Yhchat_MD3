package com.yhchat.canary.ui.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yhchat.canary.data.endpoint.group.FindGroupByKeyword
import com.yhchat.canary.data.endpoint.search.HomeSearch
import com.yhchat.canary.data.model.SearchCategory
import com.yhchat.canary.data.model.SearchData
import com.yhchat.canary.data.model.SearchItem
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

@HiltViewModel
class SearchViewModel @Inject constructor(
    private val homeSearch: HomeSearch,
    private val findGroup: FindGroupByKeyword
) : ViewModel() {
    private var searchJob: Job? = null

    // UI状态
    private val _uiState = MutableStateFlow(SearchUiState())
    val uiState: StateFlow<SearchUiState> = _uiState.asStateFlow()

    // 搜索结果
    private val _searchResult = MutableStateFlow<SearchData?>(null)
    val searchResult: StateFlow<SearchData?> = _searchResult.asStateFlow()
    
    /**
     * 执行搜索。
     *
     * 群聊不再走 home-search，而是先用「群口令」查 v1/group/info-add-friend；
     * 关键词对上群口令就直接把那个群作为结果返回。用户和机器人仍用 home-search。
     */
    fun search(word: String) {
        searchJob?.cancel()
        if (word.isBlank()) {
            _searchResult.value = null
            _uiState.value = _uiState.value.copy(isLoading = false, error = "请输入搜索关键词")
            return
        }

        searchJob = viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, error = null)

            val keyword = word.trim()

            // 两个接口并行：群口令查群 + home-search 查用户/机器人
            val (keywordGroup, homeSearchData) = coroutineScope {
                val groupDeferred = async { findGroup(keyword).getOrNull() }
                val homeDeferred = async { homeSearch(keyword).getOrNull() }
                groupDeferred.await() to homeDeferred.await()
            }

            if (keywordGroup == null && homeSearchData == null) {
                _searchResult.value = null
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    error = "没有找到「$keyword」对应的群聊、用户或机器人"
                )
                return@launch
            }

            // 3. 合并：群口令命中的群放最前面，其余类别原样保留
            val categories = mutableListOf<SearchCategory>()

            if (keywordGroup != null) {
                categories += SearchCategory(
                    title = "群口令匹配",
                    list = listOf(
                        SearchItem(
                            friendId = keywordGroup.groupId,
                            friendType = 2,
                            nickname = keywordGroup.name,
                            name = null,
                            avatarUrl = keywordGroup.avatarUrl,
                            hit = 0
                        )
                    )
                )
            }

            homeSearchData?.list?.forEach { category ->
                val filtered = category.list
                    ?.filterNot { item ->
                        // 群口令已经命中的群，别在下面重复一份
                        keywordGroup != null && item.friendType == 2 && item.friendId == keywordGroup.groupId
                    }
                    .orEmpty()
                if (filtered.isNotEmpty()) {
                    categories += category.copy(list = filtered)
                }
            }

            _searchResult.value = SearchData(list = categories)
            _uiState.value = _uiState.value.copy(isLoading = false)
        }
    }

    /**
     * 清除搜索结果
     */
    fun clearSearch() {
        searchJob?.cancel()
        _searchResult.value = null
        _uiState.value = SearchUiState()
    }

    /**
     * 清除错误信息
     */
    fun clearError() {
        _uiState.value = _uiState.value.copy(error = null)
    }
    
}

/**
 * 搜索UI状态
 */
data class SearchUiState(
    val isLoading: Boolean = false,
    val error: String? = null
)
