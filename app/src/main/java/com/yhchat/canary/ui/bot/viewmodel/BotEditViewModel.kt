package com.yhchat.canary.ui.bot

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yhchat.canary.data.endpoint.bot.EditBot
import com.yhchat.canary.data.endpoint.bot.GetBotInfo
import com.yhchat.canary.utils.upload.AttachmentUploader
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@HiltViewModel
class BotEditViewModel @Inject constructor(
    private val getBotInfo: GetBotInfo,
    private val editBot: EditBot,
    private val uploads: AttachmentUploader
) : ViewModel() {
    private val _uiState = MutableStateFlow(BotEditUiState())
    val uiState: StateFlow<BotEditUiState> = _uiState.asStateFlow()

    fun loadBotInfo(botId: String) {
        // A recreated activity must not overwrite the retained form or an in-flight upload.
        val current = _uiState.value
        if (current.isLoading || current.loaded) return
        _uiState.value = BotEditUiState(botId = botId, isLoading = true)
        viewModelScope.launch {
            getBotInfo(botId).fold(
                onSuccess = { bot ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            loaded = true,
                            avatarUrl = bot.avatarUrl,
                            nickname = bot.name,
                            introduction = bot.introduction,
                            isPrivate = bot.isPrivate
                        )
                    }
                },
                onFailure = { error ->
                    _uiState.update { it.copy(isLoading = false, error = error.message ?: "加载失败") }
                }
            )
        }
    }

    fun uploadAvatar(imageUri: Uri) {
        val current = _uiState.value
        if (!current.loaded || current.isUploading || current.isSaving) return
        _uiState.update { it.copy(isUploading = true, error = null) }
        viewModelScope.launch {
            uploads.image(imageUri).fold(
                onSuccess = { image ->
                    _uiState.update {
                        it.copy(isUploading = false, avatarUrl = "https://chat-img.jwznb.com/${image.key}")
                    }
                },
                onFailure = { error ->
                    _uiState.update { it.copy(isUploading = false, error = error.message ?: "上传失败") }
                }
            )
        }
    }

    fun saveBotInfo() {
        val form = _uiState.value
        if (!form.loaded || form.isSaving || form.isUploading) return
        _uiState.update { it.copy(isSaving = true, error = null) }
        viewModelScope.launch {
            editBot(form.botId, form.nickname, form.introduction, form.avatarUrl, form.isPrivate).fold(
                onSuccess = { _uiState.update { it.copy(isSaving = false, saveSuccess = true) } },
                onFailure = { error ->
                    _uiState.update { it.copy(isSaving = false, error = error.message ?: "保存失败") }
                }
            )
        }
    }

    /**
     * 更新头像URL
     */
    fun updateAvatarUrl(url: String) {
        _uiState.value = _uiState.value.copy(avatarUrl = url)
    }

    /**
     * 更新机器人名称
     */
    fun updateNickname(nickname: String) {
        _uiState.value = _uiState.value.copy(nickname = nickname)
    }

    /**
     * 更新机器人简介
     */
    fun updateIntroduction(introduction: String) {
        _uiState.value = _uiState.value.copy(introduction = introduction)
    }

    /**
     * 更新隐私设置
     */
    fun updatePrivate(isPrivate: Boolean) {
        _uiState.value = _uiState.value.copy(isPrivate = isPrivate)
    }
}

data class BotEditUiState(
    val loaded: Boolean = false,
    val isLoading: Boolean = false,
    val isUploading: Boolean = false,
    val isSaving: Boolean = false,
    val saveSuccess: Boolean = false,
    val error: String? = null,
    val botId: String = "",
    val avatarUrl: String = "",
    val nickname: String = "",
    val introduction: String = "",
    val isPrivate: Boolean = false
)

