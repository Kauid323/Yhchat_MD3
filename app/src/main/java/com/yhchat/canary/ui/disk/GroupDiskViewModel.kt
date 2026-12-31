package com.yhchat.canary.ui.disk

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yhchat.canary.data.endpoint.disk.CreateDiskFolder
import com.yhchat.canary.data.endpoint.disk.ListDiskFiles
import com.yhchat.canary.data.endpoint.disk.RemoveDiskFile
import com.yhchat.canary.data.endpoint.disk.RenameDiskFile
import com.yhchat.canary.data.model.DiskFile
import com.yhchat.canary.utils.upload.DiskUploadSync
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@HiltViewModel
class GroupDiskViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val listFiles: ListDiskFiles,
    private val create: CreateDiskFolder,
    private val rename: RenameDiskFile,
    private val remove: RemoveDiskFile,
    private val uploads: DiskUploadSync
) : ViewModel() {
    private val groupId = checkNotNull(savedState.get<String>(GroupDiskActivity.EXTRA_GROUP_ID))
    private val _uiState = MutableStateFlow(GroupDiskUiState())
    val uiState = _uiState.asStateFlow()
    private var listing: Job? = null

    init {
        loadFiles()
    }

    fun loadFiles() {
        listing?.cancel()
        val folderId = uiState.value.currentFolderId
        _uiState.update { it.copy(isLoading = true, error = null) }
        listing = viewModelScope.launch {
            listFiles(groupId, chatType = 2, folderId = folderId).fold(
                onSuccess = { files -> _uiState.update { it.copy(isLoading = false, files = files) } },
                onFailure = { error -> _uiState.update {
                    it.copy(isLoading = false, error = error.message ?: "获取文件列表失败")
                } }
            )
        }
    }

    fun createFolder(folderName: String) = write { folderId ->
        create(groupId, chatType = 2, folderName = folderName, parentFolderId = folderId)
    }

    fun uploadFile(fileUri: Uri) = write(uploading = true) { folderId ->
        uploads.upload(groupId, folderId, fileUri)
    }

    fun renameFile(fileId: Long, objectType: Int, newName: String) = write {
        rename(fileId, objectType, newName)
    }

    fun deleteFile(fileId: Long, objectType: Int) = write { remove(fileId, objectType) }

    private fun write(uploading: Boolean = false, action: suspend (Long) -> Result<Unit>) {
        if (uploading && uiState.value.isUploading) return
        val folderId = uiState.value.currentFolderId
        if (uploading) _uiState.update { it.copy(isUploading = true, error = null) }
        viewModelScope.launch {
            val result = action(folderId)
            if (uploading) _uiState.update { it.copy(isUploading = false) }
            result.fold(
                onSuccess = {
                    _uiState.update { it.copy(operationSuccess = true) }
                    if (uiState.value.currentFolderId == folderId) loadFiles()
                },
                onFailure = { error -> _uiState.update { it.copy(error = error.message ?: "操作失败") } }
            )
        }
    }

    fun resetOperationSuccess() {
        _uiState.update { it.copy(operationSuccess = false) }
    }

    fun enterFolder(folderId: Long, folderName: String) {
        open(uiState.value.breadcrumbs + Breadcrumb(folderId, folderName))
    }

    fun navigateToFolder(folderId: Long) {
        val path = uiState.value.breadcrumbs
        val index = path.indexOfFirst { it.id == folderId }
        if (folderId == 0L) open(emptyList()) else if (index >= 0) open(path.take(index + 1))
    }

    private fun open(path: List<Breadcrumb>) {
        _uiState.update {
            it.copy(currentFolderId = path.lastOrNull()?.id ?: 0L, breadcrumbs = path, files = emptyList())
        }
        loadFiles()
    }
}

data class Breadcrumb(
    val id: Long,
    val name: String
)

data class GroupDiskUiState(
    val isLoading: Boolean = false,
    val isUploading: Boolean = false,
    val files: List<DiskFile> = emptyList(),
    val currentFolderId: Long = 0,
    val breadcrumbs: List<Breadcrumb> = emptyList(),
    val operationSuccess: Boolean = false,
    val error: String? = null
)
