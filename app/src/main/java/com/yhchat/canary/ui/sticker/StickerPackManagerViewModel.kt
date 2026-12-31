package com.yhchat.canary.ui.sticker

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yhchat.canary.data.model.StickerPack
import com.yhchat.canary.data.endpoint.sticker.CreateStickerPack
import com.yhchat.canary.data.endpoint.sticker.ListStickerPacks
import com.yhchat.canary.data.endpoint.sticker.RemoveStickerPack
import com.yhchat.canary.data.endpoint.sticker.SortStickerPacks
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class StickerPackManagerUiState(
    val isLoading: Boolean = true,
    val isSavingOrder: Boolean = false,
    val stickerPacks: List<StickerPack> = emptyList(),
    val error: String? = null
)

@HiltViewModel
class StickerPackManagerViewModel @Inject constructor(
    private val listPacks: ListStickerPacks,
    private val removePack: RemoveStickerPack,
    private val sortPacks: SortStickerPacks,
    private val createPack: CreateStickerPack
) : ViewModel() {

    private val _uiState = MutableStateFlow(StickerPackManagerUiState())
    val uiState: StateFlow<StickerPackManagerUiState> = _uiState.asStateFlow()

    private val writes = Mutex()
    private var loading: Job? = null

    init {
        loadStickerPacks()
    }

    fun loadStickerPacks() {
        loading?.cancel()
        loading = viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            listPacks().fold(
                onSuccess = { packs ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            stickerPacks = packs.sortedByDescending { pack -> pack.sort },
                            error = null
                        )
                    }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            error = error.message ?: "加载失败"
                        )
                    }
                }
            )
        }
    }

    fun removeStickerPack(packId: Long, onSuccess: () -> Unit, onFailure: (String) -> Unit) {
        viewModelScope.launch {
            writes.withLock {
                removePack(packId).fold(
                    onSuccess = {
                        _uiState.update { state ->
                            state.copy(stickerPacks = state.stickerPacks.filterNot { it.id == packId })
                        }
                        saveOrder(onSuccess, onFailure)
                    },
                    onFailure = { onFailure(it.message ?: "移除失败") }
                )
            }
        }
    }

    fun moveStickerPack(fromIndex: Int, toIndex: Int) {
        _uiState.update { state ->
            val list = state.stickerPacks.toMutableList()
            if (fromIndex !in list.indices || toIndex !in list.indices) {
                return@update state
            }
            val item = list.removeAt(fromIndex)
            list.add(toIndex, item)
            state.copy(stickerPacks = list)
        }
    }

    fun syncSortOrder(onSuccess: (() -> Unit)? = null, onFailure: ((String) -> Unit)? = null) {
        viewModelScope.launch {
            writes.withLock { saveOrder(onSuccess, onFailure) }
        }
    }

    private suspend fun saveOrder(onSuccess: (() -> Unit)?, onFailure: ((String) -> Unit)?) {
        val ids = uiState.value.stickerPacks.map { it.id }
        if (ids.isEmpty()) {
            onSuccess?.invoke()
            return
        }
        _uiState.update { it.copy(isSavingOrder = true, error = null) }
        sortPacks(ids).fold(
            onSuccess = {
                _uiState.update { it.copy(isSavingOrder = false) }
                onSuccess?.invoke()
            },
            onFailure = { error ->
                val message = error.message ?: "排序失败"
                _uiState.update { it.copy(isSavingOrder = false, error = message) }
                onFailure?.invoke(message)
                if (ids == uiState.value.stickerPacks.map { it.id }) loadStickerPacks()
            }
        )
    }

    fun createStickerPack(name: String, onSuccess: (Long) -> Unit, onFailure: (String) -> Unit) {
        viewModelScope.launch {
            writes.withLock { createPack(name) }.fold(
                onSuccess = { packId ->
                    loadStickerPacks()
                    onSuccess(packId)
                },
                onFailure = { error ->
                    onFailure(error.message ?: "创建失败")
                }
            )
        }
    }
}
