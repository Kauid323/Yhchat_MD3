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
    val error: String? = null,
    val selectedCard: LakesideCard? = null,
    val isDetailLoading: Boolean = false,
    val detailError: String? = null
)

/** Keeps list/detail requests and paging outside of the Compose screen. */
class LakesideViewModel(
    private val repository: LakesideRepository
) : ViewModel() {
    private val _uiState = MutableStateFlow(LakesideUiState())
    val uiState: StateFlow<LakesideUiState> = _uiState.asStateFlow()

    private var feedJob: Job? = null
    private var moreJob: Job? = null
    private var detailJob: Job? = null
    private var feedRequestId = 0L
    private var moreRequestId = 0L
    private var detailRequestId = 0L

    init {
        refresh()
    }

    fun selectTab(tab: Int) {
        if (tab !in 0..3 || _uiState.value.selectedTab == tab) return
        moreJob?.cancel()
        moreRequestId++
        detailJob?.cancel()
        _uiState.update {
            it.copy(
                selectedTab = tab,
                cards = emptyList(),
                cursor = "",
                hasMore = false,
                isLoading = true,
                isLoadingMore = false,
                error = null,
                selectedCard = null,
                isDetailLoading = false,
                detailError = null
            )
        }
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

    fun openDetail(card: LakesideCard) {
        detailJob?.cancel()
        val requestId = ++detailRequestId
        _uiState.update { it.copy(selectedCard = card, isDetailLoading = true, detailError = null) }
        detailJob = viewModelScope.launch {
            try {
                val detail = repository.detail(card.id)
                if (requestId == detailRequestId) {
                    _uiState.update { it.copy(selectedCard = detail, isDetailLoading = false, detailError = null) }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (exception: Exception) {
                if (requestId == detailRequestId) {
                    _uiState.update {
                        it.copy(isDetailLoading = false, detailError = exception.message ?: "详情加载失败")
                    }
                }
            }
        }
    }

    fun retryDetail() {
        _uiState.value.selectedCard?.let(::openDetail)
    }

    fun closeDetail() {
        detailRequestId++
        detailJob?.cancel()
        _uiState.update { it.copy(selectedCard = null, isDetailLoading = false, detailError = null) }
    }
}
