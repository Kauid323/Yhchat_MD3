package com.yhchat.canary

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yhchat.canary.data.sync.BlocklistSync
import com.yhchat.canary.data.sync.DeviceStartupSync
import com.yhchat.canary.data.sync.LoginSync
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

@HiltViewModel
class MainViewModel @Inject constructor(
    private val login: LoginSync,
    private val devices: DeviceStartupSync,
    private val blocklist: BlocklistSync
) : ViewModel() {
    private val _isInitialized = MutableStateFlow(false)
    val isInitialized = _isInitialized.asStateFlow()

    private val _userId = MutableStateFlow<String?>(null)
    val userId = _userId.asStateFlow()

    init {
        viewModelScope.launch {
            try {
                login.restore()?.let(::onLoginSuccess)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Leave existing data intact and allow a new login if local recovery fails.
            } finally {
                _isInitialized.value = true
            }
        }
    }

    fun onLoginSuccess(userId: String) {
        _userId.value = userId
        blocklist.onLogin(userId)
        viewModelScope.launch { devices.refresh(userId) }
    }
}
