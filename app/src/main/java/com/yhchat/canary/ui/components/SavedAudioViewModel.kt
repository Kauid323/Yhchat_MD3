package com.yhchat.canary.ui.components

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yhchat.canary.data.model.SavedAudioItem
import com.yhchat.canary.data.store.SavedAudioStore
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

@HiltViewModel
class SavedAudioViewModel @Inject constructor(private val audio: SavedAudioStore) : ViewModel() {
    private val _items = MutableStateFlow<List<SavedAudioItem>?>(null)
    val items = _items.asStateFlow()
    private var query: Job? = null

    fun refresh() {
        if (query?.isActive == true) return
        _items.value = null
        query = viewModelScope.launch { _items.value = audio.list() }
    }
}
