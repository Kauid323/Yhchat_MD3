package com.yhchat.canary.ui.bot

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yhchat.canary.data.endpoint.bot.GetBotInfo
import com.yhchat.canary.data.endpoint.bot.SetBotStopped
import com.yhchat.canary.data.sync.ContactSync
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@HiltViewModel
class BotManagementViewModel @Inject constructor(
    private val getBotInfo: GetBotInfo,
    private val contacts: ContactSync,
    private val setBotStopped: SetBotStopped
) : ViewModel() {
    private val _uiState = MutableStateFlow(BotManagementUiState())
    val uiState: StateFlow<BotManagementUiState> = _uiState.asStateFlow()

    fun load(botId: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            getBotInfo(botId).fold(
                onSuccess = { bot -> _uiState.update { it.copy(isLoading = false, botIsStop = bot.stopped) } },
                onFailure = { error -> _uiState.update { it.copy(isLoading = false, error = error.message) } }
            )
        }
    }

    fun toggleBotStop(botId: String) {
        if (_uiState.value.isStoppingBot) return
        val stopped = !_uiState.value.botIsStop
        _uiState.update { it.copy(isStoppingBot = true, error = null, actionMessage = null) }
        viewModelScope.launch {
            try {
                setBotStopped(botId, stopped).getOrThrow()
                // 接口已经确认成功，直接应用目标状态，避免紧接着读取到旧缓存又把开关改回去。
                _uiState.update {
                    it.copy(
                        botIsStop = stopped,
                        error = null,
                        actionMessage = if (stopped) "机器人停用成功" else "机器人启用成功"
                    )
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _uiState.update {
                    it.copy(error = error.message?.takeIf(String::isNotBlank) ?: "机器人操作失败，请稍后重试")
                }
            } finally {
                _uiState.update { it.copy(isStoppingBot = false) }
            }
        }
    }

    fun deleteBot(botId: String) {
        if (_uiState.value.isDeletingBot) return
        _uiState.update { it.copy(isDeletingBot = true, error = null) }
        viewModelScope.launch {
            contacts.delete(botId, 3).fold(
                onSuccess = {
                    _uiState.update {
                        it.copy(
                            isDeletingBot = false,
                            actionMessage = "机器人删除成功",
                            deleteSuccess = true
                        )
                    }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(isDeletingBot = false, error = error.message ?: "删除失败")
                    }
                }
            )
        }
    }

    fun consumeActionMessage() {
        _uiState.update { it.copy(actionMessage = null) }
    }

    fun consumeDeleteSuccess() {
        _uiState.update { it.copy(deleteSuccess = false) }
    }
}

data class BotManagementUiState(
    val isLoading: Boolean = true,
    val isStoppingBot: Boolean = false,
    val isDeletingBot: Boolean = false,
    val botIsStop: Boolean = false,
    val error: String? = null,
    val actionMessage: String? = null,
    val deleteSuccess: Boolean = false
)
