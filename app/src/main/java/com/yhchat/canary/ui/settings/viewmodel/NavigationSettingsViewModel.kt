package com.yhchat.canary.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yhchat.canary.data.model.NavigationItem
import com.yhchat.canary.data.store.NavigationStore
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class NavigationSettingsUiState(
    val items: List<NavigationItem> = emptyList(),
    val hasChanges: Boolean = false,
    val showRestartDialog: Boolean = false
) {
    fun canHide(id: String): Boolean = when (id) {
        "profile" -> items.any { it.id == "conversation" && it.isVisible }
        "conversation" -> items.any { it.id == "profile" && it.isVisible }
        else -> true
    }
}

@HiltViewModel
class NavigationSettingsViewModel @Inject constructor(
    private val navigation: NavigationStore
) : ViewModel() {
    private val _uiState = MutableStateFlow(NavigationSettingsUiState(items = savedItems()))
    val uiState: StateFlow<NavigationSettingsUiState> = _uiState.asStateFlow()

    private fun savedItems() = navigation.navigationConfig.value.items.sortedBy { it.order }

    init {
        viewModelScope.launch {
            navigation.navigationConfig.collect { config ->
                _uiState.update { current ->
                    if (current.hasChanges) current else current.copy(items = config.items.sortedBy { it.order })
                }
            }
        }
    }

    fun resetToDefault() {
        navigation.resetToDefault()
        // 当保存值已经是默认布局时 StateFlow 不会重复发射，也要丢弃未保存的草稿。
        _uiState.value = NavigationSettingsUiState(items = savedItems())
    }

    fun moveItem(fromIndex: Int, toIndex: Int) {
        val currentItems = _uiState.value.items
        if (fromIndex !in currentItems.indices || toIndex !in currentItems.indices) return

        val mutable = currentItems.toMutableList()
        mutable.add(toIndex, mutable.removeAt(fromIndex))

        _uiState.update {
            it.copy(
                items = mutable,
                hasChanges = true
            )
        }
    }

    fun updateVisibility(itemId: String, isVisible: Boolean) {
        _uiState.update { current ->
            if (!isVisible && !current.canHide(itemId)) return@update current
            current.copy(
                items = current.items.map { item ->
                    if (item.id == itemId) item.copy(isVisible = isVisible) else item
                },
                hasChanges = true
            )
        }
    }

    fun applyChanges() {
        navigation.applyLayout(_uiState.value.items)
        _uiState.value = NavigationSettingsUiState(items = savedItems(), showRestartDialog = true)
    }

    fun dismissRestartDialog() {
        _uiState.update { it.copy(showRestartDialog = false) }
    }
}
