package com.yhchat.canary.ui.bot

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yhchat.canary.data.endpoint.instruction.EditInstruction
import com.yhchat.canary.data.endpoint.instruction.GetInstructionList
import com.yhchat.canary.data.model.BotInstruction
import com.yhchat.canary.data.model.BotInstructionRequest
import com.yhchat.canary.data.model.EditInstructionRequest
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@HiltViewModel
class InstructionManagementViewModel @Inject constructor(
    private val getInstructionList: GetInstructionList,
    private val editInstruction: EditInstruction
) : ViewModel() {

    private val _uiState = MutableStateFlow(InstructionManagementUiState())
    val uiState: StateFlow<InstructionManagementUiState> = _uiState.asStateFlow()

    fun loadInstructions(botId: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }

            getInstructionList(botId).fold(
                onSuccess = { instructions ->
                    _uiState.update {
                        it.copy(instructions = instructions, isLoading = false, error = null)
                    }
                },
                onFailure = { error ->
                    _uiState.update { it.copy(isLoading = false, error = error.message ?: "加载失败") }
                }
            )
        }
    }

    fun deleteInstruction(botId: String, instruction: BotInstruction) {
        viewModelScope.launch {
            editInstruction(
                EditInstructionRequest(
                        id = instruction.id,
                        botId = botId,
                        name = instruction.name,
                        desc = instruction.desc,
                        type = instruction.instructionType,
                        hintText = instruction.hintText,
                        defaultText = instruction.defaultText,
                        customJson = instruction.customJson,
                        delFlag = 1
                    )
                )
            }.fold(
                onSuccess = {
                    _uiState.update { it.copy(actionMessage = "删除成功") }
                    loadInstructions(botId)
                },
                onFailure = { error -> _uiState.update { it.copy(actionMessage = error.message ?: "删除失败") } }
            )
        }
    }

    fun clearError() {
        _uiState.update { it.copy(error = null) }
    }

    fun consumeActionMessage() {
        _uiState.update { it.copy(actionMessage = null) }
    }
}

data class InstructionManagementUiState(
    val instructions: List<BotInstruction> = emptyList(),
    val isLoading: Boolean = true,
    val error: String? = null,
    val actionMessage: String? = null
)
