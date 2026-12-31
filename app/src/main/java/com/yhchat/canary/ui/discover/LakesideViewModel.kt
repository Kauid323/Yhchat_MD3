package com.yhchat.canary.ui.discover

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yhchat.canary.data.endpoint.lakeside.GetLakesideDetail
import com.yhchat.canary.data.endpoint.lakeside.ListLakesideCards
import com.yhchat.canary.data.model.LakesideCard
import com.yhchat.canary.data.model.LakesideListRequest
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.ensureActive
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
    val loadMoreFailed: Boolean = false
)

/** Owns the feed and paging independently of the detail activity. */
@HiltViewModel
class LakesideViewModel @Inject constructor(
    private val listCards: ListLakesideCards
) : ViewModel() {
    private val _uiState = MutableStateFlow(LakesideUiState())
    val uiState: StateFlow<LakesideUiState> = _uiState.asStateFlow()

    // A page exists even after a successful empty response. Returning to it is not a refresh.
    private class Page(tab: Int) {
        var state = LakesideUiState(selectedTab = tab)
        var job: Job? = null
        var generation = 0L
        var stale = false
    }

    private val pages = arrayOfNulls<Page>(4)

    init {
        selectTab(0)
    }

    fun selectTab(tab: Int) {
        if (tab !in pages.indices) return
        val cached = pages[tab]
        val page = cached ?: Page(tab).also { pages[tab] = it }
        _uiState.value = page.state
        if (cached == null || page.stale) request(page, append = false)
    }

    fun refresh() {
        val page = pages[_uiState.value.selectedTab] ?: return
        if (!page.state.isRefreshing) request(page, append = false)
    }

    fun onPublished() {
        // A request started before publishing cannot satisfy this refresh. Other visited pages
        // refresh lazily, keeping their last successful content available in case of failure.
        pages.filterNotNull().forEach { it.stale = true }
        selectTab(_uiState.value.selectedTab)
    }

    fun loadMore(tab: Int, cursor: String, retry: Boolean = false) {
        if (tab != _uiState.value.selectedTab) return
        val page = pages[tab] ?: return
        val state = page.state
        if (state.isRefreshing || state.isLoadingMore || !state.hasMore ||
            cursor.isBlank() || cursor != state.cursor ||
            (state.error != null && !(retry && state.loadMoreFailed))) return
        request(page, append = true)
    }

    private fun Page.show(value: LakesideUiState) {
        state = value
        if (_uiState.value.selectedTab == value.selectedTab) _uiState.value = value
    }

    private fun request(page: Page, append: Boolean) {
        val previous = page.state
        val tab = previous.selectedTab
        val cursor = if (append) previous.cursor else ""
        val generation = ++page.generation
        page.job?.cancel()
        page.stale = false
        // Do not discard cards or the old pagination cursor until a refresh succeeds.
        page.show(previous.copy(
            isLoading = !append && previous.cards.isEmpty(), isRefreshing = !append,
            isLoadingMore = append, error = null, loadMoreFailed = false
        ))
        page.job = viewModelScope.launch {
            try {
                val result = listCards(LakesideListRequest(tab = tab, cursor = cursor, size = 20)).getOrThrow()
                ensureActive()
                if (generation != page.generation) return@launch
                val cards = if (append) previous.cards + result.list else result.list
                page.show(LakesideUiState(
                    selectedTab = tab, cards = cards.distinctBy(LakesideCard::id),
                    cursor = result.nextCursor, isLoading = false,
                    hasMore = result.hasMore && result.nextCursor.isNotBlank() && result.nextCursor != cursor
                ))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (exception: Exception) {
                ensureActive()
                if (generation != page.generation) return@launch
                page.show(previous.copy(
                    isLoading = false, isRefreshing = false, isLoadingMore = false,
                    error = exception.message ?: if (append) "加载更多失败" else "湖畔内容加载失败",
                    loadMoreFailed = append
                ))
            }
        }
    }
}

internal sealed interface LakesideDetailState {
    data object Loading : LakesideDetailState
    data class Ready(val card: LakesideCard) : LakesideDetailState
    data class Error(val message: String) : LakesideDetailState
}

@HiltViewModel
internal class LakesideDetailViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val getDetail: GetLakesideDetail
) : ViewModel() {
    private val cardId = savedState.get<String>(LakesideDetailActivity.EXTRA_CARD_ID).orEmpty()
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
                require(cardId.isNotBlank()) { "找不到这条湖畔内容" }
                LakesideDetailState.Ready(getDetail(cardId).getOrThrow())
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (exception: Exception) {
                LakesideDetailState.Error(exception.message ?: "湖畔详情加载失败")
            }
        }
    }
}
