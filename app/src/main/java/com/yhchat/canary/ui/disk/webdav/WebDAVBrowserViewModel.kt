package com.yhchat.canary.ui.disk.webdav

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yhchat.canary.data.model.MountSetting
import com.yhchat.canary.data.model.WebDAVFile
import com.yhchat.canary.utils.SardineWebDAVClient
import com.yhchat.canary.data.sync.MountSync
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

@HiltViewModel
class WebDAVBrowserViewModel @Inject constructor(private val mounts: MountSync) : ViewModel() {
    private val _uiState = MutableStateFlow(WebDAVBrowserUiState())
    val uiState: StateFlow<WebDAVBrowserUiState> = _uiState.asStateFlow()
    private var loadJob: Job? = null
    private val fileJobs = mutableMapOf<Int, Job>()

    fun loadMountSettings(groupId: String) {
        loadJob?.cancel()
        fileJobs.values.forEach { it.cancel() }
        fileJobs.clear()
        loadJob = viewModelScope.launch {
            // Indices can refer to different mounts after editing or reordering.
            _uiState.value = WebDAVBrowserUiState(isLoading = true)
            mounts.loadMounts(groupId, ownOnly = false).fold(
                onSuccess = { rows ->
                    _uiState.value = WebDAVBrowserUiState(
                        mountSettings = rows, selectedMountIndex = if (rows.isEmpty()) -1 else 0
                    )
                    rows.firstOrNull()?.let { loadFiles(it) }
                },
                onFailure = { _uiState.value = WebDAVBrowserUiState(error = it.message ?: "加载挂载点失败") }
            )
        }
    }

    fun selectMount(index: Int) {
        if (index in _uiState.value.mountSettings.indices) {
            val selectedMount = _uiState.value.mountSettings[index]

            _uiState.value = _uiState.value.copy(
                selectedMountIndex = index
            )

            val mountState = _uiState.value.mountStates[index]
            if (mountState == null) {
                loadFiles(selectedMount, "")
            }
        }
    }

    fun loadFiles(mountSetting: MountSetting, path: String = "") {
        val mountIndex = _uiState.value.selectedMountIndex
        if (!mounts.isCurrent() || _uiState.value.mountSettings.getOrNull(mountIndex) != mountSetting) return
        fileJobs[mountIndex]?.cancel()
        fileJobs[mountIndex] = viewModelScope.launch {

            val currentMountStates = _uiState.value.mountStates.toMutableMap()
            currentMountStates[mountIndex] = currentMountStates[mountIndex]?.copy(
                isLoading = true,
                error = null
            ) ?: MountState(isLoading = true)

            _uiState.value = _uiState.value.copy(
                mountStates = currentMountStates,
                isLoadingFiles = true
            )

            val result = SardineWebDAVClient.listFiles(mountSetting, path)
            ensureActive()
            if (!mounts.isCurrent()) {
                _uiState.value = WebDAVBrowserUiState(error = "当前账号已切换")
                return@launch
            }
            result.onSuccess { files ->
                val updatedMountStates = _uiState.value.mountStates.toMutableMap()
                updatedMountStates[mountIndex] = MountState(
                    files = files,
                    currentPath = path,
                    isLoading = false,
                    error = null
                )

                _uiState.value = _uiState.value.copy(
                    mountStates = updatedMountStates,
                    isLoadingFiles = false,
                    files = files,
                    currentPath = path
                )
            }.onFailure { error ->
                val updatedMountStates = _uiState.value.mountStates.toMutableMap()
                updatedMountStates[mountIndex] = updatedMountStates[mountIndex]?.copy(
                    isLoading = false,
                    error = "加载文件失败: ${error.message}"
                ) ?: MountState(
                    isLoading = false,
                    error = "加载文件失败: ${error.message}"
                )

                _uiState.value = _uiState.value.copy(
                    mountStates = updatedMountStates,
                    isLoadingFiles = false
                )
            }
        }
    }

    fun enterFolder(relativePath: String) {
        val selectedMount = _uiState.value.mountSettings.getOrNull(_uiState.value.selectedMountIndex)
        if (selectedMount != null) {
            loadFiles(selectedMount, relativePath)
        }
    }

    fun navigateToPath(targetPath: String) {
        val selectedMount = _uiState.value.mountSettings.getOrNull(_uiState.value.selectedMountIndex)
        if (selectedMount != null) {
            loadFiles(selectedMount, targetPath)
        }
    }

    fun navigateUp(): Boolean {
        val selectedIndex = _uiState.value.selectedMountIndex
        val mountState = _uiState.value.mountStates[selectedIndex] ?: return false
        val currentPath = mountState.currentPath
        if (currentPath.isBlank()) return false
        val parentPath = currentPath.substringBeforeLast('/', "")
        val selectedMount = _uiState.value.mountSettings.getOrNull(selectedIndex) ?: return false
        loadFiles(selectedMount, parentPath)
        return true
    }
}

data class WebDAVBrowserUiState(
    val isLoading: Boolean = false,
    val isLoadingFiles: Boolean = false,
    val mountSettings: List<MountSetting> = emptyList(),
    val selectedMountIndex: Int = -1,
    val files: List<WebDAVFile> = emptyList(),
    val currentPath: String = "",
    val error: String? = null,
    val mountStates: Map<Int, MountState> = emptyMap()
)

data class MountState(
    val files: List<WebDAVFile> = emptyList(),
    val currentPath: String = "",
    val isLoading: Boolean = false,
    val error: String? = null
)
