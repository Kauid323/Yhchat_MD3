package com.yhchat.canary.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yhchat.canary.data.sync.LogoutSync
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val logoutSync: LogoutSync
) : ViewModel() {
    private val state = MutableStateFlow(LogoutState.Idle)
    val logoutState = state.asStateFlow()

    fun logout() {
        if (!state.compareAndSet(LogoutState.Idle, LogoutState.Running)) return
        viewModelScope.launch {
            try {
                logoutSync()
                state.value = LogoutState.Done
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                state.value = LogoutState.Failed
            }
        }
    }

    fun acknowledgeFailure() {
        state.compareAndSet(LogoutState.Failed, LogoutState.Idle)
    }
}

enum class LogoutState { Idle, Running, Done, Failed }
