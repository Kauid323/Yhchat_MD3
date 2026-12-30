package com.yhchat.canary.ui.profile

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yhchat.canary.data.endpoint.beta.GetBetaInfo
import com.yhchat.canary.data.endpoint.user.ChangeInviteCode
import com.yhchat.canary.data.endpoint.user.EditNickname
import com.yhchat.canary.data.endpoint.user.GetUserData
import com.yhchat.canary.data.endpoint.user.SaveUserData
import com.yhchat.canary.data.model.SaveUserDataRequest
import com.yhchat.canary.data.model.UserData
import com.yhchat.canary.data.model.UserProfile
import com.yhchat.canary.data.sync.ProfileSync
import com.yhchat.canary.utils.upload.uploadAvatar
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * 个人资料界面的ViewModel
 */
@dagger.hilt.android.lifecycle.HiltViewModel
class ProfileViewModel @javax.inject.Inject constructor(
    private val profileSync: ProfileSync,
    private val updateInviteCode: ChangeInviteCode,
    private val editNickname: EditNickname,
    private val getBetaInfo: GetBetaInfo,
    private val getUserData: GetUserData,
    private val saveData: SaveUserData
) : ViewModel() {

    private val _uiState = MutableStateFlow(ProfileUiState())
    val uiState: StateFlow<ProfileUiState> = _uiState.asStateFlow()
    
    // 修改邀请码状态
    private val _changeInviteCodeState = MutableStateFlow(ChangeInviteCodeState())
    val changeInviteCodeState: StateFlow<ChangeInviteCodeState> = _changeInviteCodeState.asStateFlow()
    
    // 修改用户名称状态
    private val _changeNicknameState = MutableStateFlow(ChangeNicknameState())
    val changeNicknameState: StateFlow<ChangeNicknameState> = _changeNicknameState.asStateFlow()
    
    // 修改头像状态
    private val _changeAvatarState = MutableStateFlow(ChangeAvatarState())
    val changeAvatarState: StateFlow<ChangeAvatarState> = _changeAvatarState.asStateFlow()
    
    // 内测状态
    private val _betaState = MutableStateFlow(BetaState())
    val betaState: StateFlow<BetaState> = _betaState.asStateFlow()

    private val _userDataState = MutableStateFlow(UserDataState())
    val userDataState: StateFlow<UserDataState> = _userDataState.asStateFlow()

    private val _saveUserDataState = MutableStateFlow(SaveUserDataState())
    val saveUserDataState: StateFlow<SaveUserDataState> = _saveUserDataState.asStateFlow()

    private var profileJob: Job? = null

    fun loadUserProfile(forceRefresh: Boolean = false) =
        loadProfile(useCache = !forceRefresh, refreshing = false)

    fun refreshProfile() = loadProfile(useCache = false, refreshing = true)

    private fun loadProfile(useCache: Boolean, refreshing: Boolean) {
        profileJob?.cancel()
        profileJob = viewModelScope.launch {
            val cached = if (useCache) profileSync.cached() else null
            if (cached != null) {
                _uiState.value = ProfileUiState(userProfile = cached)
                loadBetaInfo()
            } else {
                _uiState.value = _uiState.value.copy(
                    isLoading = !refreshing,
                    isRefreshing = refreshing,
                    error = null
                )
            }
            profileSync.refresh().fold(
                onSuccess = { profile ->
                    _uiState.value = ProfileUiState(userProfile = profile)
                    if (cached == null) loadBetaInfo()
                },
                onFailure = { failure ->
                    // A failed background refresh must not obscure an available profile.
                    val previous = _uiState.value.userProfile
                    _uiState.value = ProfileUiState(
                        userProfile = previous,
                        error = if (previous == null) failure.message ?: "加载用户资料失败" else null
                    )
                }
            )
        }
    }

    fun loadUserData() {
        viewModelScope.launch {
            _userDataState.value = _userDataState.value.copy(isLoading = true, error = null)
            getUserData().fold(
                onSuccess = { data ->
                    _userDataState.value = _userDataState.value.copy(
                        isLoading = false,
                        userData = data,
                        error = null
                    )
                },
                onFailure = { e ->
                    _userDataState.value = _userDataState.value.copy(
                        isLoading = false,
                        error = e.message ?: "获取个人信息失败"
                    )
                }
            )
        }
    }

    fun saveUserData(request: SaveUserDataRequest) {
        viewModelScope.launch {
            _saveUserDataState.value = _saveUserDataState.value.copy(isLoading = true, error = null, isSuccess = false)
            saveData(request).fold(
                onSuccess = {
                    _saveUserDataState.value = _saveUserDataState.value.copy(isLoading = false, error = null, isSuccess = true)
                    loadUserData()
                },
                onFailure = { e ->
                    _saveUserDataState.value = _saveUserDataState.value.copy(
                        isLoading = false,
                        error = e.message ?: "保存个人信息失败",
                        isSuccess = false
                    )
                }
            )
        }
    }

    fun resetSaveUserDataState() {
        _saveUserDataState.value = SaveUserDataState()
    }
    
    /**
     * 加载内测状态
     */
    fun loadBetaInfo() {
        viewModelScope.launch {
            _betaState.value = _betaState.value.copy(isLoading = true, error = null)
            getBetaInfo().fold(
                onSuccess = { info -> _betaState.value = BetaState(betaInfo = info) },
                onFailure = { error ->
                    _betaState.value = _betaState.value.copy(
                        isLoading = false,
                        error = error.message ?: "获取内测状态失败"
                    )
                }
            )
        }
    }

    /**
     * 清除错误信息
     */
    fun clearError() {
        _uiState.value = _uiState.value.copy(error = null)
    }
    
    /**
     * 修改邀请码
     */
    fun changeInviteCode(code: String) {
        viewModelScope.launch {
            _changeInviteCodeState.value = _changeInviteCodeState.value.copy(
                isLoading = true, 
                error = null,
                isSuccess = false
            )
            
            updateInviteCode(code).fold(
                onSuccess = {
                    _changeInviteCodeState.value = _changeInviteCodeState.value.copy(
                        isLoading = false,
                        isSuccess = true,
                        error = null
                    )
                    // 修改成功后重新加载用户资料
                    loadUserProfile(forceRefresh = true)
                },
                onFailure = { exception ->
                    Log.e("ProfileViewModel", "修改邀请码失败", exception)
                    _changeInviteCodeState.value = _changeInviteCodeState.value.copy(
                        isLoading = false,
                        error = exception.message ?: "修改邀请码失败"
                    )
                }
            )
        }
    }
    
    /**
     * 重置修改邀请码状态
     */
    fun resetChangeInviteCodeState() {
        _changeInviteCodeState.value = ChangeInviteCodeState()
    }
    
    /**
     * 修改用户名称
     */
    fun changeNickname(nickname: String) {
        viewModelScope.launch {
            _changeNicknameState.value = _changeNicknameState.value.copy(
                isLoading = true, 
                error = null,
                isSuccess = false
            )
            
            editNickname(nickname).fold(
                onSuccess = {
                    _changeNicknameState.value = _changeNicknameState.value.copy(
                        isLoading = false,
                        isSuccess = true,
                        error = null
                    )
                    // 修改成功后重新加载用户资料
                    loadUserProfile(forceRefresh = true)
                },
                onFailure = { exception ->
                    Log.e("ProfileViewModel", "修改用户名称失败", exception)
                    _changeNicknameState.value = _changeNicknameState.value.copy(
                        isLoading = false,
                        error = exception.message ?: "修改用户名称失败"
                    )
                }
            )
        }
    }
    
    /**
     * 重置修改用户名称状态
     */
    fun resetChangeNicknameState() {
        _changeNicknameState.value = ChangeNicknameState()
    }
    
    /**
     * 修改用户头像
     */
    fun changeAvatar(context: android.content.Context, imageUri: android.net.Uri) {
        if (_changeAvatarState.value.isLoading) return
        viewModelScope.launch {
            _changeAvatarState.value = ChangeAvatarState(isLoading = true)
            profileSync.uploadAvatar(context, imageUri).fold(
                onSuccess = {
                    _changeAvatarState.value = ChangeAvatarState(isSuccess = true)
                    loadUserProfile(forceRefresh = true)
                },
                onFailure = { failure ->
                    _changeAvatarState.value = ChangeAvatarState(error = failure.message ?: "修改头像失败")
                }
            )
        }
    }

    /**
     * 重置修改头像状态
     */
    fun resetChangeAvatarState() {
        _changeAvatarState.value = ChangeAvatarState()
    }
}

/**
 * 个人资料界面UI状态
 */
data class ProfileUiState(
    val isLoading: Boolean = false,
    val isRefreshing: Boolean = false,
    val userProfile: UserProfile? = null,
    val error: String? = null
)

/**
 * 修改邀请码状态
 */
data class ChangeInviteCodeState(
    val isLoading: Boolean = false,
    val isSuccess: Boolean = false,
    val error: String? = null
)

/**
 * 修改用户名称状态
 */
data class ChangeNicknameState(
    val isLoading: Boolean = false,
    val isSuccess: Boolean = false,
    val error: String? = null
)

/**
 * 修改头像状态
 */
data class ChangeAvatarState(
    val isLoading: Boolean = false,
    val isSuccess: Boolean = false,
    val error: String? = null
)

/**
 * 内测状态
 */
data class BetaState(
    val isLoading: Boolean = false,
    val betaInfo: com.yhchat.canary.data.model.BetaInfo? = null,
    val error: String? = null
)

data class UserDataState(
    val isLoading: Boolean = false,
    val userData: UserData? = null,
    val error: String? = null
)

data class SaveUserDataState(
    val isLoading: Boolean = false,
    val isSuccess: Boolean = false,
    val error: String? = null
)
