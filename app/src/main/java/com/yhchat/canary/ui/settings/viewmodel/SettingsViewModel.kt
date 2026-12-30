package com.yhchat.canary.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yhchat.canary.data.sync.LogoutSync
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.launch

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val logoutSync: LogoutSync
) : ViewModel() {

    fun logout(onComplete: () -> Unit) {
        viewModelScope.launch {
            try {
                logoutSync()
            } catch (_: Exception) {
            } finally {
                onComplete()
            }
        }
    }
}
