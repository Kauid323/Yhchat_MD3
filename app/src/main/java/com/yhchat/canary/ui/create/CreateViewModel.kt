package com.yhchat.canary.ui.create

import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yhchat.canary.data.endpoint.bot.CreateBot
import com.yhchat.canary.data.endpoint.group.CreateGroup
import com.yhchat.canary.utils.upload.AvatarUploader
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

@dagger.hilt.android.lifecycle.HiltViewModel
class CreateViewModel @javax.inject.Inject constructor(
    private val createGroupEndpoint: CreateGroup,
    private val createBotEndpoint: CreateBot,
    private val avatarUploader: AvatarUploader
) : ViewModel() {

    private val _groupUiState = MutableStateFlow(CreateUiState())
    val groupUiState: StateFlow<CreateUiState> = _groupUiState.asStateFlow()

    private val _botUiState = MutableStateFlow(CreateUiState())
    val botUiState: StateFlow<CreateUiState> = _botUiState.asStateFlow()

    companion object {
        private const val TAG = "CreateViewModel"
    }

    fun uploadGroupAvatar(uri: Uri, onSuccess: (String) -> Unit) =
        uploadAvatar(uri, _groupUiState, onSuccess)

    fun uploadBotAvatar(uri: Uri, onSuccess: (String) -> Unit) =
        uploadAvatar(uri, _botUiState, onSuccess)

    private fun uploadAvatar(uri: Uri, state: MutableStateFlow<CreateUiState>, onSuccess: (String) -> Unit) {
        if (state.value.isLoading) return
        viewModelScope.launch {
            state.value = CreateUiState(isLoading = true)
            avatarUploader.upload(uri).fold(
                onSuccess = { url ->
                    state.value = CreateUiState()
                    onSuccess(url)
                },
                onFailure = { state.value = CreateUiState(error = "头像上传失败: ${it.message}") }
            )
        }
    }

    fun createGroup(
        name: String,
        introduction: String,
        avatarUrl: String,
        category: String,
        categoryId: Int,
        onSuccess: (String) -> Unit
    ) {
        if (_groupUiState.value.isLoading) return
        viewModelScope.launch {
            _groupUiState.value = _groupUiState.value.copy(isLoading = true, error = null)

            createGroupEndpoint(
                name = name,
                introduction = introduction,
                avatarUrl = avatarUrl,
                category = category,
                categoryId = categoryId
            ).fold(
                onSuccess = { groupId ->
                    _groupUiState.value = _groupUiState.value.copy(isLoading = false)
                    onSuccess(groupId)
                },
                onFailure = { error ->
                    Log.e(TAG, "❌ 群聊创建失败", error)
                    _groupUiState.value = _groupUiState.value.copy(
                        isLoading = false,
                        error = error.message ?: "创建失败"
                    )
                }
            )
        }
    }

    fun createBot(
        name: String,
        introduction: String,
        avatarUrl: String,
        isPrivate: Boolean,
        onSuccess: (String) -> Unit
    ) {
        if (_botUiState.value.isLoading) return
        viewModelScope.launch {
            _botUiState.value = _botUiState.value.copy(isLoading = true, error = null)

            createBotEndpoint(
                name = name,
                introduction = introduction,
                avatarUrl = avatarUrl,
                isPrivate = isPrivate
            ).fold(
                onSuccess = { botId ->
                    _botUiState.value = _botUiState.value.copy(isLoading = false)
                    onSuccess(botId)
                },
                onFailure = { error ->
                    Log.e(TAG, "❌ 机器人创建失败", error)
                    _botUiState.value = _botUiState.value.copy(
                        isLoading = false,
                        error = error.message ?: "创建失败"
                    )
                }
            )
        }
    }
}

data class CreateUiState(
    val isLoading: Boolean = false,
    val error: String? = null,
)
