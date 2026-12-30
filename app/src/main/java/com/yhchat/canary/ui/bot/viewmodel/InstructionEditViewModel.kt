package com.yhchat.canary.ui.bot

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yhchat.canary.data.endpoint.instruction.CreateInstruction
import com.yhchat.canary.data.endpoint.instruction.EditInstruction
import com.yhchat.canary.data.endpoint.instruction.GetInstructionList
import com.yhchat.canary.data.model.CreateInstructionRequest
import com.yhchat.canary.data.model.EditInstructionRequest
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@HiltViewModel
class InstructionEditViewModel @Inject constructor(
    private val getInstructionList: GetInstructionList,
    private val createInstruction: CreateInstruction,
    private val editInstruction: EditInstruction
) : ViewModel() {
    private var botId: String? = null
    private var instructionId: Int? = null
    private val state = MutableStateFlow(InstructionEditUiState(isLoading = true))
    val uiState = state.asStateFlow()

    fun load(botId: String, instructionId: Int?) {
        // One activity owns one target. Recomposition must not overwrite an empty draft.
        if (this.botId != null) return
        this.botId = botId
        this.instructionId = instructionId
        if (instructionId == null) {
            state.value = InstructionEditUiState()
            return
        }
        viewModelScope.launch {
            state.value = InstructionEditUiState(isLoading = true)
            getInstructionList(botId).fold(
                onSuccess = { instructions ->
                    val item = instructions.firstOrNull { it.id == instructionId }
                    state.value = if (item == null) {
                        InstructionEditUiState(error = "指令不存在")
                    } else {
                        InstructionEditUiState(draft = InstructionDraft(
                            name = item.name,
                            desc = item.desc.orEmpty(),
                            instructionType = item.instructionType,
                            hintText = item.hintText.orEmpty(),
                            defaultText = item.defaultText.orEmpty(),
                            customFields = parseCustomFields(item.customJson)
                        ))
                    }
                },
                onFailure = { failure -> state.value = InstructionEditUiState(error = failure.message ?: "加载失败") }
            )
        }
    }

    fun updateDraft(transform: InstructionDraft.() -> InstructionDraft) {
        state.update { if (it.canSave) it.copy(draft = it.draft.transform()) else it }
    }

    fun save() {
        val current = state.value
        val currentBotId = botId ?: return
        val targetId = instructionId
        if (!current.canSave) return
        val draft = current.draft
        val validation = when {
            draft.name.isBlank() -> "请输入指令名称"
            draft.instructionType == 5 && draft.customFields.isEmpty() -> "请至少添加一个自定义字段"
            else -> null
        }
        if (validation != null) {
            state.update { it.copy(message = validation) }
            return
        }
        state.update { it.copy(isSaving = true, message = null) }
        viewModelScope.launch {
            val customJson = if (draft.instructionType == 5) buildCustomJson(draft.customFields) else null
            val hint = draft.hintText.takeIf { it.isNotBlank() }
            val default = draft.defaultText.takeIf { it.isNotBlank() }
            val result = if (targetId == null) {
                createInstruction(CreateInstructionRequest(
                    botId = currentBotId, name = draft.name, desc = draft.desc, type = draft.instructionType,
                    hintText = hint, defaultText = default, customJson = customJson
                ))
            } else {
                editInstruction(EditInstructionRequest(
                    id = targetId, botId = currentBotId, name = draft.name,
                    desc = draft.desc.takeIf { it.isNotBlank() }, type = draft.instructionType,
                    hintText = hint, defaultText = default, customJson = customJson
                ))
            }
            state.update {
                it.copy(isSaving = false, saved = result.isSuccess,
                    message = result.exceptionOrNull()?.let { failure -> failure.message ?: "保存失败" })
            }
        }
    }

    fun consumeMessage() = state.update { it.copy(message = null) }
}

data class InstructionDraft(
    val name: String = "",
    val desc: String = "",
    val instructionType: Int = 1,
    val hintText: String = "",
    val defaultText: String = "",
    val customFields: List<InstructionFormField> = emptyList()
)

data class InstructionEditUiState(
    val draft: InstructionDraft = InstructionDraft(),
    val isLoading: Boolean = false,
    val isSaving: Boolean = false,
    val error: String? = null,
    val message: String? = null,
    val saved: Boolean = false
) {
    val canSave: Boolean get() = !isLoading && !isSaving && !saved && error == null
}
