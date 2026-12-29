package com.yhchat.canary.ui.contacts

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yhchat.canary.data.sync.ContactSync
import kotlinx.coroutines.CancellationException
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

typealias Contact = com.yhchat.canary.data.model.Contact

/**
 * 联系人分组
 */
data class ContactGroup(
    val title: String,
    val contacts: List<Contact>
)

typealias FriendRequestItem = com.yhchat.canary.data.model.FriendRequestRecord

val FriendRequestItem.typeLabel: String
    get() = when {
        sourceType == 2 || targetType == 2 || groupName.isNotBlank() -> "群聊申请/邀请"
        sourceType == 3 || targetType == 3 || botName.isNotBlank() -> "机器人申请/邀请"
        else -> "好友申请"
    }

val FriendRequestItem.displayName: String
    get() = name.ifBlank {
        botName.ifBlank {
            groupName.ifBlank {
                receiverName.ifBlank { "未知联系人" }
            }
        }
    }

val FriendRequestItem.displayAvatarUrl: String
    get() = avatar.ifBlank {
        botAvatar.ifBlank {
            groupAvatar.ifBlank { receiverAvatar }
        }
    }

/**
 * 通讯录UI状态
 */
data class ContactsUiState(
    val isLoading: Boolean = false,
    val error: String? = null,
    val friends: List<Contact> = emptyList(),
    val groups: List<Contact> = emptyList(),
    val bots: List<Contact> = emptyList(),
    val myBots: List<Contact> = emptyList(),  // 我创建的机器人
    val friendRequests: List<FriendRequestItem> = emptyList(),
    val friendRequestTotal: Int = 0,
    val friendRequestPending: Int = 0,
    val friendRequestsLoading: Boolean = false,
    val friendRequestsExpanded: Boolean = false,
    val selectedFriendRequest: FriendRequestItem? = null,
    val friendRequestProcessing: Boolean = false,
    val friendsExpanded: Boolean = false,  // 默认不展开
    val groupsExpanded: Boolean = false,  // 默认不展开
    val botsExpanded: Boolean = false,  // 默认不展开
    val myBotsExpanded: Boolean = false  // 默认不展开
)

@HiltViewModel
class ContactsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val contacts: ContactSync,
    private val botRepository: com.yhchat.canary.data.repository.BotRepository
) : ViewModel() {
    
    private val tag = "ContactsViewModel"
    private val blocklistRepository by lazy { com.yhchat.canary.data.repository.BlocklistRepository(context) }
    
    private val _uiState = MutableStateFlow(ContactsUiState())
    val uiState: StateFlow<ContactsUiState> = _uiState.asStateFlow()

    // 刚同意/拒绝过的申请（requestId -> result）：服务端 request-list 同步有延迟时，
    // 先用本地结果，等服务端返回非 0 再丢弃，避免 UI 闪回「待处理」
    private val localProcessedResults = mutableMapOf<Long, Int>()
    
    init {
        loadContacts()
    }
    
    /**
     * 加载所有联系人
     */
    fun loadContacts() {
        if (_uiState.value.isLoading) return
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, error = null)
            try {
                val data = contacts.directory().getOrThrow()
                val blocked = blocklistRepository.getBlockedUserIdsSet()
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    friends = data.friends.filterNot { it.chatId in blocked },
                    groups = data.groups,
                    bots = data.bots
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(isLoading = false, error = e.message ?: "加载失败")
            }
        }
    }

    /**
     * 切换好友列表展开/收起
     */
    fun toggleFriendsExpanded() {
        _uiState.value = _uiState.value.copy(
            friendsExpanded = !_uiState.value.friendsExpanded
        )
    }

    fun toggleFriendRequestsExpanded() {
        val newExpanded = !_uiState.value.friendRequestsExpanded
        _uiState.value = _uiState.value.copy(friendRequestsExpanded = newExpanded)
        if (newExpanded && !_uiState.value.friendRequestsLoading && _uiState.value.friendRequests.isEmpty()) {
            loadFriendRequestList()
        }
    }

    fun loadFriendRequestList() {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(friendRequestsLoading = true)
            contacts.requests().fold(
                onSuccess = { resp ->
                    val blockedSet = blocklistRepository.getBlockedUserIdsSet()
                    val list = resp.requests.filterNot {
                        it.inviterId in blockedSet || it.receiverId in blockedSet
                    }.map { it.copy(result = resolveResult(it.requestId, it.result)) }
                    // 详情弹窗里的那条可能是点开时的旧快照，用新列表里的同一条刷新它，
                    // 否则同意/拒绝后弹窗不会变成「已通过/已拒绝」
                    val previousSelected = _uiState.value.selectedFriendRequest
                    val refreshedSelected = previousSelected?.let { selected ->
                        val fresh = list.firstOrNull { it.requestId == selected.requestId }
                        when {
                            // 服务端不再返回这条（已被清理）→ 保留本地状态
                            fresh == null -> selected
                            // 本地已经处理过，服务端还没同步回来 → 别退回「待处理」
                            selected.result != 0 && fresh.result == 0 -> selected
                            else -> fresh
                        }
                    }
                    _uiState.value = _uiState.value.copy(
                        friendRequestsLoading = false,
                        friendRequests = list,
                        friendRequestTotal = resp.total,
                        friendRequestPending = resp.pending,
                        selectedFriendRequest = refreshedSelected
                    )
                },
                onFailure = { e ->
                    Log.e(tag, "❌ 申请/邀请列表加载失败: ${e.message}", e)
                    _uiState.value = _uiState.value.copy(friendRequestsLoading = false)
                }
            )
        }
    }

    fun selectFriendRequest(item: FriendRequestItem?) {
        _uiState.value = _uiState.value.copy(selectedFriendRequest = item)
    }

    /**
     * 列表里的 result：服务端还没同步回来（仍是 0）而本地刚处理过的，先用本地结果，
     * 等服务端返回非 0 后丢弃本地记录
     */
    private fun resolveResult(requestId: Long, serverResult: Int): Int {
        val localResult = localProcessedResults[requestId] ?: return serverResult
        if (serverResult != 0) {
            localProcessedResults.remove(requestId)
            return serverResult
        }
        return localResult
    }

    /**
     * 同意/拒绝成功后先在本地打上结果，弹窗和列表立刻显示「已通过/已拒绝」，
     * 不用等服务端 request-list 回来（服务端没同步回来时也不会被退回「待处理」）
     */
    private fun applyProcessedResult(requestId: Long, agree: Int) {
        val state = _uiState.value
        val hit = state.friendRequests.any { it.requestId == requestId } ||
            state.selectedFriendRequest?.requestId == requestId
        if (!hit) return

        localProcessedResults[requestId] = agree
        _uiState.value = state.copy(
            friendRequests = state.friendRequests.map {
                if (it.requestId == requestId) it.copy(result = agree) else it
            },
            selectedFriendRequest = state.selectedFriendRequest?.let {
                if (it.requestId == requestId) it.copy(result = agree) else it
            }
        )
    }

    fun agreeSelectedFriendRequest() = respond(1)

    fun rejectSelectedFriendRequest() = respond(2)

    private fun respond(agree: Int) {
        val item = _uiState.value.selectedFriendRequest ?: return
        if (_uiState.value.friendRequestProcessing || item.result != 0) return
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(friendRequestProcessing = true, error = null)
            contacts.respond(item, agree).fold(
                onSuccess = {
                    applyProcessedResult(item.requestId, agree)
                    _uiState.value = _uiState.value.copy(friendRequestProcessing = false)
                    loadFriendRequestList()
                    if (agree == 1) loadContacts()
                },
                onFailure = { error ->
                    _uiState.value = _uiState.value.copy(
                        friendRequestProcessing = false, error = error.message ?: "处理申请失败"
                    )
                }
            )
        }
    }

    /**
     * 切换群聊列表展开/收起
     */
    fun toggleGroupsExpanded() {
        _uiState.value = _uiState.value.copy(
            groupsExpanded = !_uiState.value.groupsExpanded
        )
    }
    
    /**
     * 切换机器人列表展开/收起
     */
    fun toggleBotsExpanded() {
        _uiState.value = _uiState.value.copy(
            botsExpanded = !_uiState.value.botsExpanded
        )
    }
    
    /**
     * 切换"我创建的机器人"展开状态
     */
    fun toggleMyBotsExpanded() {
        val newExpanded = !_uiState.value.myBotsExpanded
        _uiState.value = _uiState.value.copy(
            myBotsExpanded = newExpanded
        )
        
        // 如果展开且还没有加载数据，则加载
        if (newExpanded && _uiState.value.myBots.isEmpty()) {
            loadMyBots()
        }
    }
    
    /**
     * 加载我创建的机器人列表
     */
    private fun loadMyBots() {
        viewModelScope.launch {
            try {
                
                val result = botRepository.getMyBotList()
                
                result.fold(
                    onSuccess = { botList ->
                        
                        val myBots = botList.map { bot ->
                            Contact(
                                chatId = bot.botId,
                                name = bot.nickname,
                                avatarUrl = bot.avatarUrl,
                                chatType = 3
                            )
                        }
                        
                        _uiState.value = _uiState.value.copy(myBots = myBots)
                    },
                    onFailure = { error ->
                        Log.e(tag, "❌ 加载我创建的机器人列表失败", error)
                    }
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                Log.e(tag, "加载我创建的机器人列表异常", e)
            }
        }
    }
    
    /**
     * 清除错误
     */
    fun clearError() {
        _uiState.value = _uiState.value.copy(error = null)
    }
}
