package com.yhchat.canary.ui.community

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yhchat.canary.data.endpoint.community.draft.DeleteDraft
import com.yhchat.canary.data.endpoint.community.draft.SaveDraft
import com.yhchat.canary.data.endpoint.community.draft.UpdateDraft
import com.yhchat.canary.data.model.Draft
import com.yhchat.canary.data.sync.CommunityDraftSync
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class CommunityDraftViewModel @Inject constructor(
    private val drafts: CommunityDraftSync,
    private val save: SaveDraft,
    private val update: UpdateDraft,
    private val delete: DeleteDraft
) : ViewModel() {

    private val _draftBoxState = MutableStateFlow(DraftBoxState())
    val draftBoxState: StateFlow<DraftBoxState> = _draftBoxState.asStateFlow()

    private val _draftSaveState = MutableStateFlow(DraftSaveState())
    val draftSaveState: StateFlow<DraftSaveState> = _draftSaveState.asStateFlow()

    private var loadJob: Job? = null

    fun loadDrafts() {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _draftBoxState.value = _draftBoxState.value.copy(
                isLoading = true,
                error = null
            )

            drafts.getDraftList()
                .onSuccess { drafts ->
                    _draftBoxState.value = _draftBoxState.value.copy(
                        isLoading = false,
                        drafts = drafts,
                        error = null
                    )
                }
                .onFailure { error ->
                    _draftBoxState.value = _draftBoxState.value.copy(
                        isLoading = false,
                        error = error.message ?: "获取草稿失败"
                    )
                }
        }
    }

    fun saveDraft(
        boardId: Int,
        boardName: String,
        title: String,
        content: String,
        contentType: Int,
        draftId: String? = null
    ) {
        if (_draftSaveState.value.isSaving) return
        viewModelScope.launch {
            _draftSaveState.value = DraftSaveState(isSaving = true)

            val result = if (draftId.isNullOrBlank()) {
                save(
                    boardId = boardId,
                    boardName = boardName,
                    title = title,
                    content = content,
                    contentType = contentType
                )
            } else {
                update(
                    draftId = draftId,
                    boardId = boardId,
                    boardName = boardName,
                    title = title,
                    content = content,
                    contentType = contentType
                )
            }

            result
                .onSuccess { draft ->
                    _draftSaveState.value = DraftSaveState(
                        isSaving = false,
                        savedDraft = draft,
                        error = null
                    )
                    refreshDraftListIfLoaded()
                }
                .onFailure { error ->
                    _draftSaveState.value = DraftSaveState(
                        isSaving = false,
                        error = error.message ?: "保存草稿失败"
                    )
                }
        }
    }

    fun deleteDraft(draftId: String) {
        if (_draftBoxState.value.isDeleting) return
        viewModelScope.launch {
            _draftBoxState.value = _draftBoxState.value.copy(
                isDeleting = true,
                deletingDraftId = draftId,
                error = null
            )

            delete(draftId)
                .onSuccess {
                    // An older refresh must not restore the row we just deleted.
                    val refresh = loadJob?.isActive == true
                    loadJob?.cancel()
                    _draftBoxState.value = _draftBoxState.value.copy(
                        isLoading = false,
                        isDeleting = false,
                        deletingDraftId = null,
                        drafts = _draftBoxState.value.drafts.filterNot { it.id == draftId },
                        error = null
                    )
                    if (refresh) loadDrafts()
                }
                .onFailure { error ->
                    _draftBoxState.value = _draftBoxState.value.copy(
                        isDeleting = false,
                        deletingDraftId = null,
                        error = error.message ?: "删除草稿失败"
                    )
                }
        }
    }

    fun clearDraftSaveState() {
        _draftSaveState.value = DraftSaveState()
    }

    fun clearDraftBoxError() {
        _draftBoxState.value = _draftBoxState.value.copy(error = null)
    }

    private fun refreshDraftListIfLoaded() {
        if (_draftBoxState.value.drafts.isNotEmpty() || _draftBoxState.value.isLoading) {
            loadDrafts()
        }
    }
}

data class DraftBoxState(
    val isLoading: Boolean = false,
    val drafts: List<Draft> = emptyList(),
    val error: String? = null,
    val isDeleting: Boolean = false,
    val deletingDraftId: String? = null
)

data class DraftSaveState(
    val isSaving: Boolean = false,
    val savedDraft: Draft? = null,
    val error: String? = null
)
