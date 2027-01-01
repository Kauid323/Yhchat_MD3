package com.yhchat.canary.ui.blocklist

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yhchat.canary.data.local.BlockedUser
import com.yhchat.canary.data.store.BlocklistStore
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

@HiltViewModel
class BlacklistViewModel @Inject constructor(private val blocklist: BlocklistStore) : ViewModel() {

    private val _uiState = MutableStateFlow(BlacklistUiState())
    val uiState: StateFlow<BlacklistUiState> = _uiState.asStateFlow()

    private val _importDialogState = MutableStateFlow<ImportDialogState?>(null)
    val importDialogState: StateFlow<ImportDialogState?> = _importDialogState.asStateFlow()

    init {
        viewModelScope.launch {
            blocklist.observe().catch { error ->
                _uiState.value = BlacklistUiState(isLoading = false, error = error.message)
            }.collect { state ->
                _uiState.value = _uiState.value.copy(
                    blockedUsers = state.users,
                    blocklistEnabled = state.enabled,
                    pendingCount = state.pendingCount,
                    isLoading = false
                )
            }
        }
    }

    fun setBlocklistEnabled(enabled: Boolean) {
        blocklist.setEnabled(enabled).onSuccess {
            _uiState.value = _uiState.value.copy(
                blocklistEnabled = enabled,
                message = if (enabled) "已启用本地过滤" else "已关闭本地过滤，服务器屏蔽不变"
            )
        }.onFailure { error ->
            _uiState.value = _uiState.value.copy(error = error.message)
        }
    }

    fun unblockUser(userId: String) {
        viewModelScope.launch {
            blocklist.unblock(userId).fold(
                onSuccess = {
                    _uiState.value = _uiState.value.copy(
                        message = "已从本地移除，将同步到服务器"
                    )
                },
                onFailure = { error ->
                    _uiState.value = _uiState.value.copy(
                        error = error.message
                    )
                }
            )
        }
    }

    fun updateBlockedUser(user: BlockedUser) {
        viewModelScope.launch {
            blocklist.update(user).fold(
                onSuccess = {
                    _uiState.value = _uiState.value.copy(
                        message = "已更新"
                    )
                },
                onFailure = { error ->
                    _uiState.value = _uiState.value.copy(
                        error = error.message
                    )
                }
            )
        }
    }

    fun clearError() {
        _uiState.value = _uiState.value.copy(error = null)
    }

    fun clearMessage() {
        _uiState.value = _uiState.value.copy(message = null)
    }

    fun exportBlocklist(uri: Uri) {
        viewModelScope.launch {
            blocklist.exportTo(uri).onSuccess {
                _uiState.value = _uiState.value.copy(message = "导出成功")
            }.onFailure { error ->
                _uiState.value = _uiState.value.copy(error = "导出失败: ${error.message}")
            }
        }
    }

    fun showImportModeDialog(uri: Uri) {
        _importDialogState.value = ImportDialogState(uri)
    }

    fun dismissImportDialog() {
        _importDialogState.value = null
    }

    fun importBlocklist(uri: Uri, mergeMode: Boolean) {
        viewModelScope.launch {
            blocklist.importFrom(uri, mergeMode).onSuccess { count ->
                _uiState.value = _uiState.value.copy(message = "导入成功：$count 个用户")
            }.onFailure { error ->
                _uiState.value = _uiState.value.copy(error = "导入失败: ${error.message}")
            }
            dismissImportDialog()
        }
    }
}

data class BlacklistUiState(
    val blockedUsers: List<BlockedUser> = emptyList(),
    val blocklistEnabled: Boolean = false,
    val pendingCount: Int = 0,
    val isLoading: Boolean = true,
    val error: String? = null,
    val message: String? = null
)

data class ImportDialogState(
    val uri: Uri
)
