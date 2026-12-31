package com.yhchat.canary.ui.sticker

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.endpoint.sticker.AddStickerPack
import com.yhchat.canary.data.endpoint.sticker.GetStickerPackDetail
import com.yhchat.canary.data.endpoint.sticker.DeleteStickerPack
import com.yhchat.canary.data.endpoint.sticker.RemoveSticker
import com.yhchat.canary.data.endpoint.sticker.RenameSticker
import com.yhchat.canary.data.endpoint.sticker.RenameStickerPack
import com.yhchat.canary.data.model.StickerItem
import com.yhchat.canary.data.model.StickerPackDetailData
import com.yhchat.canary.data.repository.StickerRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import javax.inject.Inject

data class StickerPackDetailUiState(
    val isLoading: Boolean = false,
    val isUploading: Boolean = false,
    val error: String? = null,
    val stickerPack: StickerPackDetailData? = null,
    val currentUserId: String? = null,
    val isOwner: Boolean = false,
    val isManaging: Boolean = false,
    val showImageViewer: Boolean = false,
    val currentImageIndex: Int = 0,
    val selectedStickerForAction: StickerItem? = null,
    val showStickerActionSheet: Boolean = false
)

@HiltViewModel
class StickerPackDetailViewModel @Inject constructor(
    private val stickerRepository: StickerRepository,
    private val getPackDetail: GetStickerPackDetail,
    private val addPack: AddStickerPack,
    private val renameStickerPackEndpoint: RenameStickerPack,
    private val deleteStickerPackEndpoint: DeleteStickerPack,
    private val renameStickerEndpoint: RenameSticker,
    private val removeStickerEndpoint: RemoveSticker,
    private val owner: SessionOwner
) : ViewModel() {

    private val tag = "StickerPackDetailVM"
    private var loading: Job? = null

    private val _uiState = MutableStateFlow(StickerPackDetailUiState())
    val uiState: StateFlow<StickerPackDetailUiState> = _uiState.asStateFlow()

    /**
     * 加载表情包详情并判断是否为当前用户创建
     */
    fun loadStickerPackDetail(stickerPackId: String) {
        loading?.cancel()
        loading = viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, error = null)
            
            try {
                val currentUid = owner.currentUserId() ?: run {
                    _uiState.value = StickerPackDetailUiState(error = "登录已失效，请重新打开页面")
                    return@launch
                }
                val result = getPackDetail(stickerPackId.toLong())
                if (owner.currentUserId() != currentUid) {
                    _uiState.value = StickerPackDetailUiState(error = "账号已切换，请重新打开页面")
                    return@launch
                }
                result.fold(
                    onSuccess = { stickerPackData ->
                        val creatorId = stickerPackData.user?.userId ?: stickerPackData.stickerPack.createBy
                        val isOwner = currentUid == creatorId
                        _uiState.value = _uiState.value.copy(
                            isLoading = false,
                            stickerPack = stickerPackData,
                            currentUserId = currentUid,
                            isOwner = isOwner,
                            isManaging = isOwner && _uiState.value.isManaging,
                            error = null
                        )
                    },
                    onFailure = { error ->
                        Log.e(tag, "Failed to load sticker pack", error)
                        _uiState.value = _uiState.value.copy(
                            isLoading = false,
                            error = error.message ?: "加载失败"
                        )
                    }
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                Log.e(tag, "Exception loading sticker pack", e)
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    error = e.message ?: "加载失败"
                )
            }
        }
    }

    /**
     * 添加表情包到收藏
     */
    fun addStickerPackToFavorites(
        stickerPackId: String,
        onSuccess: (() -> Unit)? = null,
        onFailure: ((String) -> Unit)? = null
    ) {
        viewModelScope.launch {
            try {
                if (owner.currentUserId() == null) {
                    onFailure?.invoke("登录已失效，请重新打开页面")
                    return@launch
                }
                val result = addPack(stickerPackId.toLong())
                result.fold(
                    onSuccess = {
                        onSuccess?.invoke()
                    },
                    onFailure = { error ->
                        Log.e(tag, "Failed to add sticker pack", error)
                        val msg = error.message ?: "添加失败"
                        _uiState.value = _uiState.value.copy(error = msg)
                        onFailure?.invoke(msg)
                    }
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                Log.e(tag, "Exception adding sticker pack", e)
                val msg = e.message ?: "添加异常"
                _uiState.value = _uiState.value.copy(error = msg)
                onFailure?.invoke(msg)
            }
        }
    }

    /**
     * 切换管理模式
     */
    fun toggleManageMode(managing: Boolean? = null) {
        _uiState.value = _uiState.value.copy(
            isManaging = _uiState.value.isOwner && owner.currentUserId() != null &&
                (managing ?: !_uiState.value.isManaging),
            showStickerActionSheet = false,
            selectedStickerForAction = null
        )
    }

    /**
     * 重命名表情包
     */
    fun renameStickerPack(
        packId: Long,
        newName: String,
        onSuccess: () -> Unit,
        onFailure: (String) -> Unit
    ) {
        viewModelScope.launch {
            renameStickerPackEndpoint(packId, newName).fold(
                onSuccess = {
                    loadStickerPackDetail(packId.toString())
                    onSuccess()
                },
                onFailure = { error ->
                    onFailure(error.message ?: "重命名失败")
                }
            )
        }
    }

    /**
     * 删除表情包
     */
    fun deleteStickerPack(
        packId: Long,
        onSuccess: () -> Unit,
        onFailure: (String) -> Unit
    ) {
        viewModelScope.launch {
            deleteStickerPackEndpoint(packId).fold(
                onSuccess = {
                    onSuccess()
                },
                onFailure = { error ->
                    onFailure(error.message ?: "删除失败")
                }
            )
        }
    }

    /**
     * 上传并添加表情
     */
    fun uploadAndAddSticker(
        context: Context,
        imageUri: Uri,
        stickerPackId: String,
        stickerName: String? = null,
        onSuccess: () -> Unit,
        onFailure: (String) -> Unit
    ) {
        viewModelScope.launch {
            if (owner.currentUserId() == null) {
                onFailure("登录已失效，请重新打开页面")
                return@launch
            }
            _uiState.value = _uiState.value.copy(isUploading = true)
            stickerRepository.uploadAndAddSticker(
                context = context,
                imageUri = imageUri,
                packId = stickerPackId.toLong(),
                stickerName = stickerName
            ).fold(
                onSuccess = {
                    _uiState.value = _uiState.value.copy(isUploading = false)
                    loadStickerPackDetail(stickerPackId)
                    onSuccess()
                },
                onFailure = { error ->
                    _uiState.value = _uiState.value.copy(isUploading = false)
                    onFailure(error.message ?: "添加表情失败")
                }
            )
        }
    }

    /**
     * 选择单个表情触发操作菜单
     */
    fun selectStickerForAction(sticker: StickerItem) {
        _uiState.value = _uiState.value.copy(
            selectedStickerForAction = sticker,
            showStickerActionSheet = true
        )
    }

    /**
     * 关闭表情操作菜单
     */
    fun dismissStickerActionSheet() {
        _uiState.value = _uiState.value.copy(
            showStickerActionSheet = false,
            selectedStickerForAction = null
        )
    }

    /**
     * 重命名单个表情
     */
    fun renameSticker(
        stickerId: Long,
        newName: String,
        stickerPackId: String,
        onSuccess: () -> Unit,
        onFailure: (String) -> Unit
    ) {
        viewModelScope.launch {
            renameStickerEndpoint(stickerId, newName).fold(
                onSuccess = {
                    dismissStickerActionSheet()
                    loadStickerPackDetail(stickerPackId)
                    onSuccess()
                },
                onFailure = { error ->
                    onFailure(error.message ?: "重命名表情失败")
                }
            )
        }
    }

    /**
     * 删除单个表情
     */
    fun removeSticker(
        stickerId: Long,
        stickerPackId: String,
        onSuccess: () -> Unit,
        onFailure: (String) -> Unit
    ) {
        viewModelScope.launch {
            removeStickerEndpoint(stickerId).fold(
                onSuccess = {
                    dismissStickerActionSheet()
                    loadStickerPackDetail(stickerPackId)
                    onSuccess()
                },
                onFailure = { error ->
                    onFailure(error.message ?: "删除表情失败")
                }
            )
        }
    }

    fun openImageViewer(index: Int) {
        _uiState.value = _uiState.value.copy(
            showImageViewer = true,
            currentImageIndex = index
        )
    }

    fun dismissImageViewer() {
        _uiState.value = _uiState.value.copy(
            showImageViewer = false,
            currentImageIndex = 0
        )
    }
}
