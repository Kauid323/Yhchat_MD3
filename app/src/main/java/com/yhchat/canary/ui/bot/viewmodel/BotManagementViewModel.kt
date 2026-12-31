package com.yhchat.canary.ui.bot

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yhchat.canary.data.di.EndpointAccess
import com.yhchat.canary.data.di.RepositoryFactory
import com.yhchat.canary.data.endpoint.bot.GetBotInfo
import com.yhchat.canary.data.endpoint.bot.SetBotStopped
import com.yhchat.canary.data.model.CreatedBot
import com.yhchat.canary.data.repository.BotRepository
import com.yhchat.canary.data.sync.ContactSync
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class BotManagementViewModel : ViewModel() {
    private lateinit var getBotInfo: GetBotInfo
    private lateinit var contacts: ContactSync
    private lateinit var setBotStopped: SetBotStopped
    private lateinit var botRepository: BotRepository

    private val _uiState = MutableStateFlow(BotManagementUiState())
    val uiState: StateFlow<BotManagementUiState> = _uiState.asStateFlow()

    fun init(context: Context) {
        if (::contacts.isInitialized) return
        val appContext = context.applicationContext
        val endpoints = EndpointAccess.from(appContext)
        getBotInfo = endpoints.getBotInfo()
        contacts = endpoints.contactSync()
        setBotStopped = endpoints.setBotStopped()
        botRepository = RepositoryFactory.getBotRepository(appContext)
    }

    fun load(botId: String, initialToken: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null, currentBotToken = initialToken) }

            try {
                botRepository.getMyBotList().fold(
                    onSuccess = { bots ->
                        val currentToken = bots.firstOrNull { it.botId == botId }?.token ?: initialToken
                        _uiState.update { it.copy(botList = bots, currentBotToken = currentToken) }
                    },
                    onFailure = {
                    }
                )

                getBotInfo(botId).fold(
                    onSuccess = { botInfo ->
                        _uiState.update {
                            it.copy(
                                isLoading = false,
                                botIsStop = botInfo.stopped
                            )
                        }
                    },
                    onFailure = {
                        _uiState.update { state -> state.copy(isLoading = false) }
                    }
                )
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                _uiState.update { it.copy(isLoading = false, error = e.message) }
            }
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
    val botList: List<CreatedBot> = emptyList(),
    val isLoading: Boolean = true,
    val isStoppingBot: Boolean = false,
    val isDeletingBot: Boolean = false,
    val botIsStop: Boolean = false,
    val currentBotToken: String = "",
    val error: String? = null,
    val actionMessage: String? = null,
    val deleteSuccess: Boolean = false
)
