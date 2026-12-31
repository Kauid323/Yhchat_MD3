package com.yhchat.canary.ui.bot

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.yhchat.canary.data.di.EndpointAccess
import com.yhchat.canary.data.di.RepositoryFactory
import com.yhchat.canary.data.repository.BotRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import com.yhchat.canary.proto.bot.board
import com.yhchat.canary.proto.bot.bot_info

/**
 * 机器人详细信息 ViewModel
 */
class BotDetailViewModel(application: Application) : AndroidViewModel(application) {
    
    companion object {
        private const val TAG = "BotDetailViewModel"
    }
    
    private val botRepository: BotRepository by lazy {
        RepositoryFactory.getBotRepository(application)
    }
    private val contacts = EndpointAccess.from(application).contactSync()
    private val cleanBotContext = EndpointAccess.from(application).cleanBotContext()
    
    private val _uiState = MutableStateFlow(BotDetailUiState())
    val uiState: StateFlow<BotDetailUiState> = _uiState.asStateFlow()
    
    /**
     * 加载机器人详细信息
     */
    fun loadBotDetail(botId: String) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isLoading = true,
                error = null
            )
            
            
            val result = botRepository.getBotInfo(botId)
            
            result.fold(
                onSuccess = { botInfo ->
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        botInfo = botInfo,
                        error = null
                    )
                },
                onFailure = { error ->
                    Log.e(TAG, "❌ 机器人信息加载失败", error)
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        error = error.message ?: "加载失败"
                    )
                }
            )
        }
    }
    
    /**
     * 加载看板信息
     */
    fun loadBoardInfo(chatId: String, chatType: Int) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isBoardLoading = true,
                boardError = null
            )
            
            
            val result = botRepository.getBotBoard(chatId, chatType)
            
            result.fold(
                onSuccess = { board ->
                    _uiState.value = _uiState.value.copy(
                        isBoardLoading = false,
                        boardInfo = board,
                        boardError = null
                    )
                },
                onFailure = { error ->
                    Log.e(TAG, "❌ 看板信息加载失败", error)
                    _uiState.value = _uiState.value.copy(
                        isBoardLoading = false,
                        boardError = error.message ?: "加载失败"
                    )
                }
            )
        }
    }

    fun loadInteractionState(botId: String) {
        viewModelScope.launch {
            val muted = contacts.cachedNoNotify(botId, 3)

            _uiState.update {
                it.copy(
                    isNoNotify = muted,
                    isCheckingAddressBook = true
                )
            }

            contacts.directory().fold(
                onSuccess = { addressBook ->
                    val bot = addressBook.bots.firstOrNull { it.chatId == botId }
                    _uiState.update {
                        it.copy(
                            isInAddressBook = bot != null,
                            isNoNotify = if (it.isSettingNoNotify || it.isNoNotify != muted) it.isNoNotify
                                else bot?.noDisturb ?: muted,
                            isCheckingAddressBook = false
                        )
                    }
                },
                onFailure = {
                    _uiState.update {
                        it.copy(
                            isInAddressBook = false,
                            isCheckingAddressBook = false
                        )
                    }
                }
            )
        }
    }

    fun addBot(botId: String) {
        viewModelScope.launch {
            if (_uiState.value.isAddingBot) return@launch
            _uiState.update { it.copy(isAddingBot = true) }

            val result = contacts.add(botId, 3, "添加机器人")
            if (result.isSuccess) {
                _uiState.update {
                    it.copy(
                        isAddingBot = false,
                        isInAddressBook = true,
                        actionMessage = "已添加机器人"
                    )
                }
            } else {
                _uiState.update {
                    it.copy(
                        isAddingBot = false,
                        actionMessage = result.exceptionOrNull()?.message ?: "添加机器人失败"
                    )
                }
            }
        }
    }

    fun setNoNotify(botId: String, checked: Boolean) {
        viewModelScope.launch {
            if (_uiState.value.isSettingNoNotify) return@launch
            _uiState.update { it.copy(isNoNotify = checked, isSettingNoNotify = true) }

            contacts.setNoNotify(botId, checked).fold(
                onSuccess = {
                    _uiState.update {
                        it.copy(
                            isSettingNoNotify = false,
                            actionMessage = "设置成功"
                        )
                    }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            isNoNotify = !checked,
                            isSettingNoNotify = false,
                            actionMessage = "设置失败：${error.message}"
                        )
                    }
                }
            )
        }
    }

    fun deleteBot(botId: String) {
        viewModelScope.launch {
            contacts.delete(botId, 3).fold(
                onSuccess = {
                    _uiState.update {
                        it.copy(
                            actionMessage = "已删除机器人",
                            deleteSuccess = true
                        )
                    }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(actionMessage = "删除机器人失败: ${error.message}")
                    }
                }
            )
        }
    }

    fun clearBotContext(botId: String) {
        viewModelScope.launch {
            if (_uiState.value.isClearingContext) return@launch
            _uiState.update { it.copy(isClearingContext = true) }

            cleanBotContext(botId).fold(
                onSuccess = {
                    _uiState.update {
                        it.copy(
                            isClearingContext = false,
                            actionMessage = "已清空机器人上下文"
                        )
                    }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            isClearingContext = false,
                            actionMessage = "清空上下文失败：${error.message ?: "未知错误"}"
                        )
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

/**
 * 机器人详细信息 UI 状态
 */
data class BotDetailUiState(
    val isLoading: Boolean = false,
    val botInfo: bot_info? = null,
    val error: String? = null,
    val isBoardLoading: Boolean = false,
    val boardInfo: board? = null,
    val boardError: String? = null,
    val isInAddressBook: Boolean = false,
    val isCheckingAddressBook: Boolean = true,
    val isAddingBot: Boolean = false,
    val isNoNotify: Boolean = false,
    val isSettingNoNotify: Boolean = false,
    val actionMessage: String? = null,
    val deleteSuccess: Boolean = false,
    val isClearingContext: Boolean = false
)
