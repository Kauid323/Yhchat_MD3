package com.yhchat.canary.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yhchat.canary.data.model.UpdateInfo
import com.yhchat.canary.data.store.UpdateStore
import com.yhchat.canary.data.sync.UpdateSync
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 更新检查 ViewModel
 */
@HiltViewModel
class UpdateViewModel @Inject constructor(
    private val updates: UpdateSync,
    private val store: UpdateStore
) : ViewModel() {
    
    private val _updateState = MutableStateFlow(UpdateState())
    val updateState: StateFlow<UpdateState> = _updateState.asStateFlow()
    
    /**
     * 检查更新
     */
    fun checkForUpdate(isLatestBuildPreview: Boolean = false) {
        if (_updateState.value.isLoading) return
        viewModelScope.launch {
            _updateState.value = UpdateState(isLoading = true)
            updates.check(isLatestBuildPreview)
                .onSuccess { updateInfo ->
                    _updateState.value = _updateState.value.copy(
                        isLoading = false,
                        updateInfo = updateInfo,
                        error = null
                    )
                }
                .onFailure { error ->
                    _updateState.value = _updateState.value.copy(
                        isLoading = false,
                        error = error.message ?: "检查更新失败"
                    )
                }
        }
    }
    

    
    /**
     * 把当前应用版本写入本地，避免比较时总是落后
     */
    fun syncCurrentVersion(version: String) {
        store.currentVersion = version
    }
    
    /**
     * 清除错误
     */
    fun clearError() {
        _updateState.value = _updateState.value.copy(error = null)
    }
    
    /**
     * 清除更新信息
     */
    fun clearUpdateInfo() {
        _updateState.value = _updateState.value.copy(updateInfo = null)
    }
}

/**
 * 更新状态
 */
data class UpdateState(
    val isLoading: Boolean = false,
    val updateInfo: UpdateInfo? = null,
    val error: String? = null
)
