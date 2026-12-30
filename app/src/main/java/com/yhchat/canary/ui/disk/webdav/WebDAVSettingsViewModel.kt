package com.yhchat.canary.ui.disk.webdav

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yhchat.canary.data.model.MountSetting
import com.yhchat.canary.data.model.MountSettingCreateRequest
import com.yhchat.canary.data.sync.MountSync
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class MountFormState(
    val mountName: String,
    val webdavUrl: String,
    val webdavUserName: String,
    val webdavPassword: String,
    val webdavRootPath: String
)

data class WebDAVSettingsUiState(
    val isLoading: Boolean = false,
    val isSubmitting: Boolean = false,
    val mountSettings: List<MountSetting> = emptyList(),
    val error: String? = null,
    val successMessage: String? = null,
    val originalRemoved: Boolean = false
)

@HiltViewModel
class WebDAVSettingsViewModel @Inject constructor(private val mounts: MountSync) : ViewModel() {
    private val _uiState = MutableStateFlow(WebDAVSettingsUiState())
    val uiState: StateFlow<WebDAVSettingsUiState> = _uiState.asStateFlow()
    private var loadJob: Job? = null

    fun loadMountSettings(groupId: String) {
        if (_uiState.value.isSubmitting) return
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true)
            mounts.loadMounts(groupId, ownOnly = true).fold(
                onSuccess = { rows -> _uiState.value = _uiState.value.copy(isLoading = false, mountSettings = rows) },
                onFailure = { failure ->
                    _uiState.value = _uiState.value.copy(
                        isLoading = false, mountSettings = emptyList(),
                        error = _uiState.value.error ?: failure.message ?: "加载挂载点失败"
                    )
                }
            )
        }
    }

    fun saveMountSetting(groupId: String, form: MountFormState, editingId: Long?) {
        val original = editingId?.let { id -> _uiState.value.mountSettings.find { it.id == id } }
        if (editingId != null && original == null) {
            _uiState.value = _uiState.value.copy(error = "挂载点已变化，请刷新后重试")
            return
        }
        submit(groupId, if (original == null) "创建成功" else "已更新") {
            mounts.save(MountSettingCreateRequest(
                groupId, form.mountName, form.webdavUrl, form.webdavUserName,
                form.webdavPassword, form.webdavRootPath
            ), original)
        }
    }

    fun deleteMountSetting(groupId: String, mountId: Long) {
        val mount = _uiState.value.mountSettings.find { it.id == mountId } ?: return
        submit(groupId, "删除成功") { mounts.delete(groupId, mount) }
    }

    private fun submit(groupId: String, message: String, action: suspend () -> Result<Unit>) {
        if (_uiState.value.isSubmitting) return
        loadJob?.cancel()
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isSubmitting = true, isLoading = false, error = null, successMessage = null)
            action().fold(
                onSuccess = {
                    _uiState.value = WebDAVSettingsUiState(successMessage = message)
                    loadMountSettings(groupId)
                },
                onFailure = { failure ->
                    val partial = failure is MountSync.IncompleteEdit
                    _uiState.value = _uiState.value.copy(
                        isSubmitting = false, error = failure.message ?: "操作失败",
                        originalRemoved = partial,
                        mountSettings = if (partial || !mounts.isCurrent()) emptyList() else _uiState.value.mountSettings
                    )
                    if (partial) loadMountSettings(groupId)
                }
            )
        }
    }

    fun clearError() {
        _uiState.value = _uiState.value.copy(error = null, originalRemoved = false)
    }

    fun clearSuccessMessage() {
        _uiState.value = _uiState.value.copy(successMessage = null)
    }
}
