package com.yhchat.canary.ui.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yhchat.canary.data.endpoint.bot.GetPublicBotInfo
import com.yhchat.canary.data.endpoint.friend.ApplyFriend
import com.yhchat.canary.data.endpoint.group.FindGroupByKeyword
import com.yhchat.canary.data.endpoint.user.GetUserHomepage
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import com.yhchat.canary.data.model.BotInfo
import com.yhchat.canary.data.model.GroupDetail
import com.yhchat.canary.data.model.UserInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

@HiltViewModel
class ComprehensiveSearchViewModel @Inject constructor(
    private val findGroup: FindGroupByKeyword,
    private val getUserHomepage: GetUserHomepage,
    private val getPublicBotInfo: GetPublicBotInfo,
    private val applyFriend: ApplyFriend
) : ViewModel() {
    
    private val _uiState = MutableStateFlow(ComprehensiveSearchUiState())
    val uiState: StateFlow<ComprehensiveSearchUiState> = _uiState.asStateFlow()
    
    // 群口令搜索需要完整群信息，不能用公开分享页的群 ID 查询替代。
    fun searchGroup(keyword: String) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, error = null)

            findGroup(keyword).fold(
                onSuccess = { group ->
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        groupResult = group,
                        error = null
                    )
                },
                onFailure = { error ->
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        groupResult = null,
                        // 群口令查不到时服务端返回的是「无此群」之类的文案，直接透给用户；
                        // 空消息就退回到通用提示，避免 Toast 上什么都看不到
                        error = error.message?.takeIf { it.isNotBlank() } ?: "未找到对应的群聊"
                    )
                }
            )
        }
    }
    
    fun searchUser(userId: String) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, error = null)
            getUserHomepage(userId).fold(
                onSuccess = { userProfile ->
                    val userInfo = UserInfo(
                        userId = userProfile.userId,
                        nickname = userProfile.nickname,
                        avatarUrl = userProfile.avatarUrl,
                        registerTime = userProfile.registerTime,
                        registerTimeText = userProfile.registerTimeText,
                        onLineDay = userProfile.onLineDay,
                        continuousOnLineDay = userProfile.continuousOnLineDay,
                        isVip = userProfile.isVip
                    )
                    
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        userResult = userInfo,
                        error = null
                    )
                },
                onFailure = {
                    _uiState.value = _uiState.value.copy(
                        isLoading = false, userResult = null, error = it.message ?: "获取用户信息失败"
                    )
                }
            )
        }
    }
    
    fun searchBot(botId: String) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, error = null)
            getPublicBotInfo(botId).fold(
                onSuccess = { bot ->
                    _uiState.value = _uiState.value.copy(
                        isLoading = false, botResult = bot.copy(isPrivate = bot.isPrivate ?: 0)
                    )
                },
                onFailure = {
                    _uiState.value = _uiState.value.copy(
                        isLoading = false, botResult = null, error = it.message ?: "获取机器人信息失败"
                    )
                }
            )
        }
    }

    fun addGroup(groupId: String) = submit(groupId, 2, "申请加入群聊", ::hideGroupDialog)

    fun addUser(userId: String) = submit(userId, 1, "申请添加好友", ::hideUserDialog)

    fun addBot(botId: String) = submit(botId, 3, "添加机器人", ::hideBotDialog)

    private fun submit(chatId: String, chatType: Int, remark: String, closeDialog: () -> Unit) {
        if (_uiState.value.isAdding) return
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isAdding = true, error = null)
            val result = applyFriend(chatId, chatType, remark)
            _uiState.value = _uiState.value.copy(
                isAdding = false,
                error = result.exceptionOrNull()?.let { it.message ?: "申请失败" }
            )
            if (result.isSuccess) closeDialog()
        }
    }
    
    fun showGroupDialog(group: GroupDetail) {
        _uiState.value = _uiState.value.copy(showGroupDialog = true)
    }
    
    fun hideGroupDialog() {
        _uiState.value = _uiState.value.copy(showGroupDialog = false)
    }
    
    fun showUserDialog(user: UserInfo) {
        _uiState.value = _uiState.value.copy(showUserDialog = true)
    }
    
    fun hideUserDialog() {
        _uiState.value = _uiState.value.copy(showUserDialog = false)
    }
    
    fun showBotDialog(bot: BotInfo) {
        _uiState.value = _uiState.value.copy(showBotDialog = true)
    }
    
    fun hideBotDialog() {
        _uiState.value = _uiState.value.copy(showBotDialog = false)
    }
    
    fun clearResults() {
        _uiState.value = _uiState.value.copy(
            groupResult = null,
            userResult = null,
            botResult = null,
            error = null
        )
    }
}

data class ComprehensiveSearchUiState(
    val isLoading: Boolean = false,
    val isAdding: Boolean = false,
    val error: String? = null,
    val groupResult: GroupDetail? = null,
    val userResult: UserInfo? = null,
    val botResult: BotInfo? = null,
    val showGroupDialog: Boolean = false,
    val showUserDialog: Boolean = false,
    val showBotDialog: Boolean = false
)
