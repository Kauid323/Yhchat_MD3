package com.yhchat.canary.ui.discover

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yhchat.canary.data.api.LakesideCard
import com.yhchat.canary.data.api.LakesideListRequest
import com.yhchat.canary.data.repository.LakesideRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class LakesideUiState(
    val selectedTab: Int = 0,
    val cards: List<LakesideCard> = emptyList(),
    val cursor: String = "",
    val hasMore: Boolean = false,
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val isLoadingMore: Boolean = false,
    val error: String? = null
)

/** Owns the feed and paging independently of the detail activity. */
class LakesideViewModel(
    private val repository: LakesideRepository
) : ViewModel() {
    private val _uiState = MutableStateFlow(LakesideUiState())
    val uiState: StateFlow<LakesideUiState> = _uiState.asStateFlow()

    private var feedJob: Job? = null
    private var moreJob: Job? = null
    private var feedRequestId = 0L
    private var moreRequestId = 0L

    init {
        refresh()
    }

    fun selectTab(tab: Int) {
        if (tab !in 0..3 || _uiState.value.selectedTab == tab) return
        _uiState.value = LakesideUiState(selectedTab = tab)
        refresh()
    }

    fun refresh() {
        val tab = _uiState.value.selectedTab
        val requestId = ++feedRequestId
        feedJob?.cancel()
        moreJob?.cancel()
        moreRequestId++
        _uiState.update {
            it.copy(
                isLoading = it.cards.isEmpty(),
                isRefreshing = true,
                isLoadingMore = false,
                cursor = "",
                hasMore = false,
                error = null
            )
        }
        feedJob = viewModelScope.launch {
            try {
                val page = repository.list(LakesideListRequest(tab = tab, size = 20))
                if (requestId != feedRequestId) return@launch
                _uiState.update {
                    it.copy(
                        cards = page.list.distinctBy(LakesideCard::id),
                        cursor = page.nextCursor,
                        hasMore = page.hasMore && page.nextCursor.isNotBlank()
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (exception: Exception) {
                if (requestId == feedRequestId) {
                    _uiState.update { it.copy(error = exception.message ?: "湖畔内容加载失败") }
                }
            } finally {
                if (requestId == feedRequestId) {
                    _uiState.update { it.copy(isLoading = false, isRefreshing = false) }
                }
            }
        }
    }

    fun loadMore() {
        val current = _uiState.value
        if (current.isLoading || current.isLoadingMore || !current.hasMore || current.cursor.isBlank()) return
        val tab = current.selectedTab
        val cursor = current.cursor
        val requestId = ++moreRequestId
        _uiState.update { it.copy(isLoadingMore = true, error = null) }
        moreJob = viewModelScope.launch {
            try {
                val page = repository.list(LakesideListRequest(tab = tab, cursor = cursor, size = 20))
                val latest = _uiState.value
                if (latest.selectedTab != tab || latest.cursor != cursor) return@launch
                val knownIds = latest.cards.mapTo(mutableSetOf(), LakesideCard::id)
                val merged = latest.cards + page.list.filter { knownIds.add(it.id) }
                _uiState.update {
                    it.copy(
                        cards = merged,
                        cursor = page.nextCursor,
                        hasMore = page.hasMore && page.nextCursor.isNotBlank() && page.nextCursor != cursor
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (exception: Exception) {
                if (_uiState.value.selectedTab == tab) {
                    _uiState.update { it.copy(error = exception.message ?: "加载更多失败") }
                }
            } finally {
                if (requestId == moreRequestId && _uiState.value.selectedTab == tab) {
                    _uiState.update { it.copy(isLoadingMore = false) }
                }
            }
        }
    }
}

internal sealed interface LakesideDetailState {
    data object Loading : LakesideDetailState
    data class Ready(val card: LakesideCard) : LakesideDetailState
    data class Error(val message: String) : LakesideDetailState
}

internal class LakesideDetailViewModel(
    private val cardId: String,
    private val repository: LakesideRepository
) : ViewModel() {
    private val _uiState = MutableStateFlow<LakesideDetailState>(LakesideDetailState.Loading)
    val uiState = _uiState.asStateFlow()

    init {
        load()
    }

    fun retry() {
        if (_uiState.value is LakesideDetailState.Error) load()
    }

    private fun load() {
        _uiState.value = LakesideDetailState.Loading
        viewModelScope.launch {
            _uiState.value = try {
                LakesideDetailState.Ready(repository.detail(cardId))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (exception: Exception) {
                LakesideDetailState.Error(exception.message ?: "湖畔详情加载失败")
            }
        }
    }
}
