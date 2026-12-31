package com.yhchat.canary.ui.background

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yhchat.canary.data.endpoint.chatbackground.EditChatBackground
import com.yhchat.canary.data.endpoint.chatbackground.ListChatBackgrounds
import com.yhchat.canary.data.model.ChatBackground
import com.yhchat.canary.utils.upload.AttachmentUploader
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@HiltViewModel
class ChatBackgroundViewModel @Inject constructor(
    private val listBackgrounds: ListChatBackgrounds,
    private val editBackground: EditChatBackground,
    private val uploads: AttachmentUploader
) : ViewModel() {
    private val _uiState = MutableStateFlow(ChatBackgroundUiState())
    val uiState = _uiState.asStateFlow()

    init {
        loadBackgrounds()
    }

    fun loadBackgrounds() {
        if (uiState.value.isLoading || uiState.value.isUploading) return
        _uiState.update { it.copy(isLoading = true, error = null) }
        viewModelScope.launch {
            listBackgrounds().fold(
                onSuccess = { rows -> _uiState.update { it.copy(isLoading = false, backgrounds = rows) } },
                onFailure = { error -> _uiState.update {
                    it.copy(isLoading = false, error = error.message ?: "获取背景列表失败")
                } }
            )
        }
    }

    fun uploadAndSetBackground(imageUri: Uri, chatId: String) = write(uploading = true) {
        uploads.image(imageUri).fold(
            onSuccess = { editBackground.set(chatId, it.key) },
            onFailure = { Result.failure(it) }
        )
    }

    fun deleteBackground(chatId: String) = write(uploading = false) { editBackground.clear(chatId) }

    private fun write(uploading: Boolean, action: suspend () -> Result<Unit>) {
        if (uiState.value.isLoading || uiState.value.isUploading) return
        _uiState.update { it.copy(isLoading = !uploading, isUploading = uploading, error = null) }
        viewModelScope.launch {
            val result = action()
            _uiState.update {
                it.copy(
                    isLoading = false,
                    isUploading = false,
                    setSuccess = result.isSuccess,
                    error = result.exceptionOrNull()?.let { e -> e.message ?: "设置背景失败" }
                )
            }
            if (result.isSuccess) loadBackgrounds()
        }
    }

    fun resetSetSuccess() {
        _uiState.update { it.copy(setSuccess = false) }
    }
}

data class ChatBackgroundUiState(
    val isLoading: Boolean = false,
    val isUploading: Boolean = false,
    val backgrounds: List<ChatBackground> = emptyList(),
    val setSuccess: Boolean = false,
    val error: String? = null
)
