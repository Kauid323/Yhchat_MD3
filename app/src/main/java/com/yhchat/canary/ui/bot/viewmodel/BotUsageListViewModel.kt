package com.yhchat.canary.ui.bot.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yhchat.canary.data.endpoint.bot.ListBotFollowers
import com.yhchat.canary.data.endpoint.bot.ListBotJoinedGroups
import com.yhchat.canary.data.endpoint.bot.RemoveBotFollower
import com.yhchat.canary.data.endpoint.bot.RemoveBotGroup
import com.yhchat.canary.data.model.BotUsageUser
import com.yhchat.canary.data.model.BotUsageGroup
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class PendingRemoval(
    val type: Int,
    val id: String,
    val displayName: String
)

data class BotUsageListUiState(
    val loadingTabs: Set<Int> = emptySet(),
    val errors: Map<Int, String> = emptyMap(),
    val selectedTab: Int = 0,
    val botName: String = "",
    val userCount: Int = 0,
    val groupCount: Int = 0,
    val users: List<BotUsageUser> = emptyList(),
    val groups: List<BotUsageGroup> = emptyList(),
    val loadingMoreUsers: Boolean = false,
    val loadingMoreGroups: Boolean = false,
    val hasMoreUsers: Boolean = true,
    val hasMoreGroups: Boolean = true,
    val userPage: Int = 1,
    val groupPage: Int = 1,
    val keywordByTab: Map<Int, String> = emptyMap(),
    val pendingRemoval: PendingRemoval? = null,
    val toastMessage: String? = null
) {
    val isLoading: Boolean get() = selectedTab in loadingTabs
    val error: String? get() = errors[selectedTab]
}

@HiltViewModel
class BotUsageListViewModel @Inject constructor(
    private val listFollowers: ListBotFollowers,
    private val listGroups: ListBotJoinedGroups,
    private val removeFollower: RemoveBotFollower,
    private val removeGroup: RemoveBotGroup
) : ViewModel() {
    private var botId: String = ""
    private val requests = mutableMapOf<Int, Job>()
    private var removing = false

    private val _uiState = MutableStateFlow(BotUsageListUiState())
    val uiState: StateFlow<BotUsageListUiState> = _uiState.asStateFlow()

    fun start(botId: String, botName: String) {
        if (this.botId == botId) return
        this.botId = botId
        _uiState.value = BotUsageListUiState(botName = botName)
        refresh(0)
        refresh(1)
    }

    fun selectTab(tab: Int) {
        _uiState.update { it.copy(selectedTab = tab) }
    }

    fun updateKeyword(botId: String, keyword: String) {
        if (botId != this.botId) return
        val tab = _uiState.value.selectedTab
        if (_uiState.value.keywordByTab[tab].orEmpty() == keyword) return
        _uiState.update { it.copy(keywordByTab = it.keywordByTab + (tab to keyword)) }
        refresh(tab, debounce = true)
    }

    // Each tab owns its request. A search cancels its pending debounce or page, not the other tab.
    private fun refresh(tab: Int, debounce: Boolean = false) {
        requests[tab]?.cancel()
        _uiState.update { state ->
            val next = state.copy(loadingTabs = state.loadingTabs + tab, errors = state.errors - tab)
            if (tab == 0) next.copy(users = emptyList(), userPage = 0, loadingMoreUsers = false, hasMoreUsers = false)
            else next.copy(groups = emptyList(), groupPage = 0, loadingMoreGroups = false, hasMoreGroups = false)
        }
        requests[tab] = viewModelScope.launch {
            if (debounce) delay(250)
            if (tab == 0) loadUsers(botId, refresh = true) else loadGroups(botId, refresh = true)
            _uiState.update { it.copy(loadingTabs = it.loadingTabs - tab) }
        }
    }

    fun loadMore(botId: String) {
        val tab = _uiState.value.selectedTab
        if (botId != this.botId || requests[tab]?.isActive == true) return
        requests[tab] = viewModelScope.launch {
            if (tab == 0) loadUsers(botId, refresh = false) else loadGroups(botId, refresh = false)
        }
    }

    fun requestRemoveUser(userId: String, displayName: String) {
        _uiState.update {
            it.copy(pendingRemoval = PendingRemoval(type = 0, id = userId, displayName = displayName))
        }
    }

    fun requestRemoveGroup(groupId: String, displayName: String) {
        _uiState.update {
            it.copy(pendingRemoval = PendingRemoval(type = 1, id = groupId, displayName = displayName))
        }
    }

    fun dismissRemoval() {
        _uiState.update { it.copy(pendingRemoval = null) }
    }

    fun confirmRemoval(botId: String) {
        val pending = _uiState.value.pendingRemoval ?: return
        if (removing || botId != this.botId) return
        removing = true
        viewModelScope.launch {
            try {
                val result = if (pending.type == 0) removeFollower(botId, pending.id)
                    else removeGroup(botId, pending.id)
                if (botId != this@BotUsageListViewModel.botId) return@launch
                _uiState.update {
                    it.copy(
                        pendingRemoval = it.pendingRemoval?.takeUnless { item -> item == pending },
                        toastMessage = if (result.isSuccess) "已踢出" else result.exceptionOrNull()?.message ?: "操作失败"
                    )
                }
                if (result.isSuccess) refresh(pending.type)
            } finally {
                removing = false
            }
        }
    }

    fun consumeToast() {
        _uiState.update { it.copy(toastMessage = null) }
    }

    private suspend fun loadUsers(botId: String, refresh: Boolean) {
        val current = _uiState.value
        if (!refresh && !current.hasMoreUsers) return
        if (!refresh) _uiState.update { it.copy(loadingMoreUsers = true) }
        val nextPage = if (refresh) 1 else current.userPage + 1
        val keyword = current.keywordByTab[0].orEmpty()
        listFollowers(botId, page = nextPage, size = 20, keywords = keyword).fold(
            onSuccess = { page ->
                _uiState.update { state ->
                    state.copy(
                        users = (state.users + page.items).distinctBy { it.userId },
                        userCount = page.total,
                        userPage = nextPage,
                        hasMoreUsers = page.items.size >= 20,
                        loadingMoreUsers = false,
                        errors = state.errors - 0
                    )
                }
            },
            onFailure = { error ->
                _uiState.update { it.copy(
                    loadingMoreUsers = false,
                    errors = it.errors + (0 to (error.message ?: "获取用户列表失败"))
                ) }
            }
        )
    }

    private suspend fun loadGroups(botId: String, refresh: Boolean) {
        val current = _uiState.value
        if (!refresh && !current.hasMoreGroups) return
        if (!refresh) _uiState.update { it.copy(loadingMoreGroups = true) }
        val nextPage = if (refresh) 1 else current.groupPage + 1
        val keyword = current.keywordByTab[1].orEmpty()
        listGroups(botId, page = nextPage, size = 20, keywords = keyword).fold(
            onSuccess = { page ->
                _uiState.update { state ->
                    state.copy(
                        groups = (state.groups + page.items).distinctBy { it.groupId },
                        groupCount = page.total,
                        groupPage = nextPage,
                        hasMoreGroups = page.items.size >= 20,
                        loadingMoreGroups = false,
                        errors = state.errors - 1
                    )
                }
            },
            onFailure = { error ->
                _uiState.update { it.copy(
                    loadingMoreGroups = false,
                    errors = it.errors + (1 to (error.message ?: "获取群聊列表失败"))
                ) }
            }
        )
    }
}
