package com.yhchat.canary.ui.community

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yhchat.canary.data.model.CommunityGroup
import com.yhchat.canary.data.endpoint.community.ba.ListBoardGroups
import com.yhchat.canary.data.sync.ContactSync
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * 群聊列表状态
 */
data class GroupListState(
    val groups: List<CommunityGroup> = emptyList(),
    val isLoading: Boolean = false,
    val error: String? = null,
    val hasMore: Boolean = true,
    val currentPage: Int = 1
)

/**
 * 申请入群状态
 */
data class JoinRequestState(
    val isLoading: Boolean = false,
    val isSuccess: Boolean = false,
    val error: String? = null,
    val isChecking: Boolean = false,
    val isInConversations: Boolean = false
)

/**
 * 群聊列表ViewModel
 */
@HiltViewModel
class GroupListViewModel @Inject constructor(
    private val listBoardGroups: ListBoardGroups,
    private val contacts: ContactSync
) : ViewModel() {
    
    private val _groupListState = MutableStateFlow(GroupListState())
    val groupListState: StateFlow<GroupListState> = _groupListState.asStateFlow()
    
    private val _joinRequestState = MutableStateFlow(JoinRequestState())
    val joinRequestState: StateFlow<JoinRequestState> = _joinRequestState.asStateFlow()
    
    private var joinJob: Job? = null
    private val pageSize = 20

    fun loadGroupList(boardId: Int) = loadPage(boardId, 1)

    fun loadMoreGroups(boardId: Int) {
        val state = _groupListState.value
        if (state.hasMore) loadPage(boardId, state.currentPage + 1)
    }

    private fun loadPage(boardId: Int, page: Int) {
        val previous = _groupListState.value
        if (previous.isLoading) return
        _groupListState.value = previous.copy(isLoading = true, error = null)
        viewModelScope.launch {
            _groupListState.value = listBoardGroups(boardId, page, pageSize).fold(
                onSuccess = { groups ->
                    GroupListState(
                        groups = if (page == 1) groups else previous.groups + groups,
                        hasMore = groups.size >= pageSize,
                        currentPage = page
                    )
                },
                onFailure = { previous.copy(error = it.message ?: "加载群聊列表失败") }
            )
        }
    }

    fun resetJoinRequestState() {
        joinJob?.cancel()
        _joinRequestState.value = JoinRequestState()
    }

    fun handleGroupJoin(groupId: String) {
        if (joinJob?.isActive == true) return
        joinJob = viewModelScope.launch {
            _joinRequestState.value = JoinRequestState(isChecking = true)
            val result = contacts.applyIfMissing(groupId, 2, "申请加入群聊") {
                _joinRequestState.value = JoinRequestState(isLoading = true)
            }
            _joinRequestState.value = result.fold(
                onSuccess = { outcome ->
                    JoinRequestState(
                        isInConversations = outcome == ContactSync.Outcome.ALREADY_ADDED,
                        isSuccess = outcome == ContactSync.Outcome.SENT
                    )
                },
                onFailure = { JoinRequestState(error = it.message ?: "申请入群失败") }
            )
        }
    }
}
