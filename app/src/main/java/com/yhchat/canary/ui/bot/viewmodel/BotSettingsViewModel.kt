package com.yhchat.canary.ui.bot

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yhchat.canary.data.endpoint.bot.EditBotSubscribedLink
import com.yhchat.canary.data.endpoint.bot.ResetBotLink
import com.yhchat.canary.data.endpoint.event.BotEvent
import com.yhchat.canary.data.endpoint.event.EditBotEventSettings
import com.yhchat.canary.data.endpoint.event.GetBotEventSettings
import com.yhchat.canary.data.endpoint.instruction.GetInstructionList
import com.yhchat.canary.data.model.BotInstruction
import com.yhchat.canary.data.sync.BotConnection
import com.yhchat.canary.data.sync.BotSettingsSync
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@HiltViewModel
class BotSettingsViewModel @Inject constructor(
    private val getInstructionList: GetInstructionList,
    private val settings: BotSettingsSync,
    private val getEvents: GetBotEventSettings,
    private val editEvent: EditBotEventSettings,
    private val editLink: EditBotSubscribedLink,
    private val restoreLink: ResetBotLink
) : ViewModel() {
    private val _uiState = MutableStateFlow(BotSettingsUiState())
    val uiState: StateFlow<BotSettingsUiState> = _uiState.asStateFlow()
    private val pendingEvents = mutableSetOf<BotEvent>()
    private var started = false

    fun loadInitial(botId: String) {
        if (started) return
        started = true
        _uiState.update { it.copy(isLoading = true, error = null, isLoadingInstructions = true) }
        viewModelScope.launch {
            settings.load(botId).fold(
                onSuccess = { data ->
                    _uiState.update { it.copy(connection = data.connection, webhookUrl = data.link) }
                },
                onFailure = { error -> _uiState.update { it.copy(error = error.message) } }
            )
            getEvents(botId).fold(
                onSuccess = { events ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            messageReceiveNormal = events?.messageReceiveNormal == 1,
                            messageReceiveInstruction = events?.messageReceiveInstruction == 1,
                            botFollowed = events?.botFollowed == 1,
                            botUnfollowed = events?.botUnfollowed == 1,
                            groupJoin = events?.groupJoin == 1,
                            groupLeave = events?.groupLeave == 1,
                            botSetting = events?.botSetting == 1
                        )
                    }
                },
                onFailure = { error -> _uiState.update { it.copy(isLoading = false, error = error.message) } }
            )

            getInstructionList(botId).fold(
                onSuccess = { instructions ->
                    _uiState.update { it.copy(instructions = instructions, isLoadingInstructions = false) }
                },
                onFailure = { _uiState.update { it.copy(isLoadingInstructions = false) } }
            )
        }
    }

    fun rotateConnection(botId: String) {
        if (_uiState.value.isLoading) return
        _uiState.update { it.copy(isLoading = true, error = null) }
        viewModelScope.launch {
            settings.rotate(botId).fold(
                onSuccess = { updated -> _uiState.update { it.copy(isLoading = false, connection = updated) } },
                onFailure = { error -> _uiState.update { it.copy(isLoading = false, error = error.message) } }
            )
        }
    }

    fun saveWebhook(botId: String) {
        val state = _uiState.value
        if (state.isSavingWebhook || state.isResettingLink || state.isLoading) return
        _uiState.update { it.copy(isSavingWebhook = true, error = null) }
        viewModelScope.launch {
            editLink(botId, state.webhookUrl, websocket = state.callbackMode == 1).fold(
                onSuccess = { _uiState.update { it.copy(isSavingWebhook = false, actionMessage = "订阅地址保存成功") } },
                onFailure = { error -> _uiState.update { it.copy(isSavingWebhook = false, error = error.message) } }
            )
        }
    }

    fun resetBotLink(botId: String) {
        val state = _uiState.value
        if (state.isSavingWebhook || state.isResettingLink || state.isLoading) return
        _uiState.update { it.copy(isResettingLink = true, error = null) }
        viewModelScope.launch {
            restoreLink(botId).fold(
                onSuccess = { _uiState.update { it.copy(isResettingLink = false, actionMessage = "订阅链接已恢复") } },
                onFailure = { error -> _uiState.update { it.copy(isResettingLink = false, error = error.message) } }
            )
        }
    }

    fun updateCallbackMode(mode: Int) {
        _uiState.update { it.copy(callbackMode = mode) }
    }

    fun updateWebhookUrl(url: String) {
        _uiState.update { it.copy(webhookUrl = url) }
    }

    fun toggleEvent(botId: String, event: BotEvent, enabled: Boolean) {
        if (_uiState.value.isLoading || !pendingEvents.add(event)) return
        val previous = _uiState.value
        _uiState.update { it.withEvent(event, enabled).copy(error = null) }
        viewModelScope.launch {
            try {
                editEvent(botId, event, enabled).onFailure { error ->
                    _uiState.update { it.withEvent(event, previous.enabled(event)).copy(error = error.message) }
                }
            } finally {
                pendingEvents.remove(event)
            }
        }
    }

    private fun BotSettingsUiState.enabled(event: BotEvent): Boolean = when (event) {
        BotEvent.MessageReceiveNormal -> messageReceiveNormal
        BotEvent.MessageReceiveInstruction -> messageReceiveInstruction
        BotEvent.BotFollowed -> botFollowed
        BotEvent.BotUnfollowed -> botUnfollowed
        BotEvent.GroupJoin -> groupJoin
        BotEvent.GroupLeave -> groupLeave
        BotEvent.BotSetting -> botSetting
    }

    private fun BotSettingsUiState.withEvent(event: BotEvent, value: Boolean) = when (event) {
        BotEvent.MessageReceiveNormal -> copy(messageReceiveNormal = value)
        BotEvent.MessageReceiveInstruction -> copy(messageReceiveInstruction = value)
        BotEvent.BotFollowed -> copy(botFollowed = value)
        BotEvent.BotUnfollowed -> copy(botUnfollowed = value)
        BotEvent.GroupJoin -> copy(groupJoin = value)
        BotEvent.GroupLeave -> copy(groupLeave = value)
        BotEvent.BotSetting -> copy(botSetting = value)
    }

    fun consumeActionMessage() {
        _uiState.update { it.copy(actionMessage = null) }
    }
}

data class BotSettingsUiState(
    val connection: BotConnection? = null,
    val webhookUrl: String = "",
    val isLoading: Boolean = false,
    val isResettingLink: Boolean = false,
    val isSavingWebhook: Boolean = false,
    val error: String? = null,
    val instructions: List<BotInstruction> = emptyList(),
    val isLoadingInstructions: Boolean = true,
    val messageReceiveNormal: Boolean = false,
    val messageReceiveInstruction: Boolean = false,
    val botFollowed: Boolean = false,
    val botUnfollowed: Boolean = false,
    val groupJoin: Boolean = false,
    val groupLeave: Boolean = false,
    val botSetting: Boolean = false,
    val callbackMode: Int = 0,
    val actionMessage: String? = null
)
