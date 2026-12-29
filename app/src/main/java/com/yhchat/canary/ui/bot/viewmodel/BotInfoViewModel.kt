package com.yhchat.canary.ui.bot

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.yhchat.canary.data.di.EndpointAccess
import com.yhchat.canary.data.di.RepositoryFactory
import com.yhchat.canary.data.model.BotInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class BotInfoViewModel(application: Application) : AndroidViewModel(application) {
    
    private val botRepository = RepositoryFactory.getBotRepository(application)
    private val applyFriend = EndpointAccess.from(application).applyFriend()
    
    private val _uiState = MutableStateFlow(BotInfoUiState())
    val uiState: StateFlow<BotInfoUiState> = _uiState.asStateFlow()
    
    fun loadBotInfo(botId: String) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, error = null)
            
            val result = botRepository.getBotInfoSimple(botId)
            
            result.fold(
                onSuccess = { botInfo ->
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        botInfo = botInfo,
                        error = null
                    )
                },
                onFailure = { error ->
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        error = error.message ?: "获取机器人信息失败"
                    )
                }
            )
        }
    }
    
    fun addBot(botId: String) {
        viewModelScope.launch {
            if (_uiState.value.isAdding) return@launch
            _uiState.value = _uiState.value.copy(isAdding = true, addResult = null)
            val result = applyFriend(botId, 3, "添加机器人")
            _uiState.value = _uiState.value.copy(isAdding = false, addResult = result)
        }
    }
    
    fun clearAddResult() {
        _uiState.value = _uiState.value.copy(addResult = null)
    }
}

data class BotInfoUiState(
    val isLoading: Boolean = false,
    val botInfo: BotInfo? = null,
    val error: String? = null,
    val isAdding: Boolean = false,
    val addResult: Result<Unit>? = null
)
