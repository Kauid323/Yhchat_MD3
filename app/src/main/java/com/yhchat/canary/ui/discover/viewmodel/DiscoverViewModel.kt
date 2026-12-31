package com.yhchat.canary.ui.discover

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yhchat.canary.data.model.RecommendBot
import com.yhchat.canary.data.model.RecommendGroup
import com.yhchat.canary.data.endpoint.user.ListRecommendedGroups
import com.yhchat.canary.data.sync.DiscoverSync
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class DiscoverUiState(
    val groups: List<RecommendGroup> = emptyList(),
    val bots: List<RecommendBot> = emptyList(),
    val isLoadingGroups: Boolean = true,
    val isLoadingBots: Boolean = true,
    val isRefreshing: Boolean = false,
    val isLoadingMoreGroups: Boolean = false,
    val currentGroupPage: Int = 1,
    val hasMoreGroups: Boolean = true,
    val groupsError: String? = null,
    val botsError: String? = null
)

@HiltViewModel
class DiscoverViewModel @Inject constructor(
    private val sync: DiscoverSync,
    private val listGroups: ListRecommendedGroups
) : ViewModel() {
    private val _uiState = MutableStateFlow(DiscoverUiState())
    val uiState: StateFlow<DiscoverUiState> = _uiState.asStateFlow()
    private var pageJob: Job? = null
    private var refreshJob: Job? = null

    init {
        refresh(initial = true)
    }

    fun refreshAll() = refresh(initial = false)

    private fun refresh(initial: Boolean) {
        refreshJob?.cancel()
        pageJob?.cancel()
        refreshJob = viewModelScope.launch {
            if (initial) {
                sync.cached()?.let { snapshot ->
                    _uiState.value = DiscoverUiState(
                        groups = snapshot.groups.distinctBy { it.chatId },
                        bots = snapshot.bots.distinctBy { it.chatId },
                        isLoadingGroups = false,
                        isLoadingBots = false
                    )
                }
            }
            _uiState.value = _uiState.value.copy(
                isRefreshing = !initial,
                isLoadingMoreGroups = false,
                hasMoreGroups = false,
                groupsError = null,
                botsError = null
            )
            sync.refresh(
                onGroups = { result ->
                    val groups = result.getOrNull()
                    _uiState.value = _uiState.value.copy(
                        groups = groups?.distinctBy { it.chatId } ?: _uiState.value.groups,
                        currentGroupPage = 1,
                        hasMoreGroups = groups != null && groups.size >= DiscoverSync.PAGE_SIZE,
                        isLoadingGroups = false,
                        groupsError = result.exceptionOrNull()?.message
                    )
                },
                onBots = { result ->
                    _uiState.value = _uiState.value.copy(
                        bots = result.getOrNull()?.distinctBy { it.chatId } ?: _uiState.value.bots,
                        isLoadingBots = false,
                        botsError = result.exceptionOrNull()?.message
                    )
                }
            )
            _uiState.value = _uiState.value.copy(isRefreshing = false)
        }
    }

    fun loadMoreGroups() {
        val state = _uiState.value
        if (state.isRefreshing || state.isLoadingGroups || state.isLoadingMoreGroups || !state.hasMoreGroups) return
        val page = state.currentGroupPage + 1
        pageJob = viewModelScope.launch {
            _uiState.value = state.copy(isLoadingMoreGroups = true, groupsError = null)
            val result = listGroups(size = DiscoverSync.PAGE_SIZE, page = page)
            val next = result.getOrNull().orEmpty()
            val merged = (state.groups + next).distinctBy { it.chatId }
            _uiState.value = _uiState.value.copy(
                groups = merged,
                isLoadingMoreGroups = false,
                currentGroupPage = if (next.isEmpty()) state.currentGroupPage else page,
                hasMoreGroups = next.size >= DiscoverSync.PAGE_SIZE && merged.size > state.groups.size,
                groupsError = result.exceptionOrNull()?.message
            )
        }
    }
}
