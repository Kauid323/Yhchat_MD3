package com.yhchat.canary.ui.live

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.google.gson.Gson
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

internal data class LiveRoomSessionConfig(
    val roomId: String,
    val chatId: String,
    val roomTitle: String,
    val joinToken: String,
    val roomInfoJson: String,
    val roomAvatarUrl: String,
    val hostNickname: String,
    val userToken: String,
    val currentUserId: String
)

internal data class LiveParticipantTile(
    val participantId: String,
    val displayName: String,
    val isLocal: Boolean,
    val isSpeaking: Boolean,
    val isMuted: Boolean
)

internal data class LiveRoomUiState(
    val roomTitle: String = "",
    val isConnecting: Boolean = false,
    val isConnected: Boolean = false,
    val isMicEnabled: Boolean = true,
    val isCameraEnabled: Boolean = false,
    val isPlaybackPaused: Boolean = false,
    val isLandscapeFullscreen: Boolean = false,
    val fullscreenParticipantId: String? = null,
    val joinedAtMillis: Long? = null,
    val roomAvatarUrl: String = "",
    val hostNickname: String = "",
    val participants: List<LiveParticipantTile> = emptyList(),
    val error: String? = null
)

internal class LiveRoomViewModel(
    application: Application,
    private val config: LiveRoomSessionConfig
) : AndroidViewModel(application) {

    companion object {
        private const val LIVE_API_BASE_URL = "https://chat-go.jwzhd.com/v1/live/hang_up"
    }

    private val _uiState = MutableStateFlow(
        LiveRoomUiState(
            roomTitle = config.roomTitle.ifBlank { "语音房间" },
            roomAvatarUrl = config.roomAvatarUrl,
            hostNickname = config.hostNickname
        )
    )
    val uiState: StateFlow<LiveRoomUiState> = _uiState.asStateFlow()

    private val okHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    private val gson = Gson()
    private var signalSocket: LiveSignalSocket? = null
    private var hasLeftRoom = false

    fun connectIfNeeded() {
        if (_uiState.value.isConnected || _uiState.value.isConnecting || hasLeftRoom) return

        viewModelScope.launch {
            try {
                _uiState.value = _uiState.value.copy(isConnecting = true, error = null)
                // LiveKit media transport is intentionally not linked. Keep the room
                // signaling and state lifecycle so the room UI remains functional.
                signalSocket = LiveSignalSocket(
                    userId = config.currentUserId,
                    token = config.userToken,
                    roomId = config.roomId,
                    chatId = config.chatId
                ).also { it.connect() }

                _uiState.value = _uiState.value.copy(
                    isConnecting = false,
                    isConnected = true,
                    isMicEnabled = true,
                    joinedAtMillis = System.currentTimeMillis()
                )
            } catch (t: Throwable) {
                Log.e("LiveRoomViewModel", "connect failed", t)
                _uiState.value = _uiState.value.copy(
                    isConnecting = false,
                    isConnected = false,
                    error = t.message ?: "连接直播房间失败"
                )
                releaseRoom()
            }
        }
    }

    fun toggleMicrophone() {
        if (!_uiState.value.isConnected) return
        _uiState.value = _uiState.value.copy(isMicEnabled = !_uiState.value.isMicEnabled)
    }

    fun toggleCamera() {
        if (!_uiState.value.isConnected) return
        _uiState.value = _uiState.value.copy(isCameraEnabled = !_uiState.value.isCameraEnabled)
    }

    fun togglePlayback() {
        if (!_uiState.value.isConnected) return
        _uiState.value = _uiState.value.copy(isPlaybackPaused = !_uiState.value.isPlaybackPaused)
    }

    fun toggleLandscapeFullscreen() {
        val nextFullscreen = !_uiState.value.isLandscapeFullscreen
        val fallbackParticipantId = _uiState.value.fullscreenParticipantId
            ?: _uiState.value.participants.firstOrNull()?.participantId
        _uiState.value = _uiState.value.copy(
            isLandscapeFullscreen = nextFullscreen,
            fullscreenParticipantId = if (nextFullscreen) fallbackParticipantId else null
        )
    }

    fun showParticipantFullscreen(participantId: String) {
        _uiState.value = _uiState.value.copy(
            isLandscapeFullscreen = true,
            fullscreenParticipantId = participantId
        )
    }

    fun exitParticipantFullscreen() {
        _uiState.value = _uiState.value.copy(
            isLandscapeFullscreen = false,
            fullscreenParticipantId = null
        )
    }

    fun clearError() {
        _uiState.value = _uiState.value.copy(error = null)
    }

    fun leaveRoom(onComplete: () -> Unit) {
        if (hasLeftRoom) {
            onComplete()
            return
        }
        hasLeftRoom = true
        viewModelScope.launch {
            runCatching { hangUp() }
            releaseRoom()
            onComplete()
        }
    }

    override fun onCleared() {
        super.onCleared()
        releaseRoom()
    }

    private suspend fun hangUp() {
        if (config.userToken.isBlank() || config.roomId.isBlank()) return

        val request = Request.Builder()
            .url(LIVE_API_BASE_URL)
            .header("token", config.userToken)
            .post(
                gson.toJson(mapOf("roomId" to config.roomId))
                    .toRequestBody("application/json; charset=utf-8".toMediaType())
            )
            .build()

        okHttpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException("挂断失败: HTTP ${response.code}")
            }
        }
    }

    private fun releaseRoom() {
        signalSocket?.disconnect()
        signalSocket = null

        _uiState.value = _uiState.value.copy(
            isConnected = false,
            isConnecting = false,
            isLandscapeFullscreen = false,
            fullscreenParticipantId = null
        )
    }

    class Factory(
        private val application: Application,
        private val config: LiveRoomSessionConfig
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return LiveRoomViewModel(application, config) as T
        }
    }
}
