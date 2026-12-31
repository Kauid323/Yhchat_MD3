package com.yhchat.canary.ui.live

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yhchat.canary.data.endpoint.group.ListGroupLiveRooms
import com.yhchat.canary.data.model.LiveRoomItem
import com.yhchat.canary.data.model.LiveRoomLaunchPayload
import com.yhchat.canary.data.sync.LiveRoomSync
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

data class LiveRoomsUiState(
    val rooms: List<LiveRoomItem> = emptyList(),
    val isLoading: Boolean = false,
    val joiningRoomId: String? = null,
    val isStartingCall: Boolean = false,
    val error: String? = null
)

@HiltViewModel
class LiveRoomsViewModel @Inject constructor(
    private val listGroupLiveRooms: ListGroupLiveRooms,
    private val roomSync: LiveRoomSync
) : ViewModel() {

    private val _uiState = MutableStateFlow(LiveRoomsUiState())
    val uiState: StateFlow<LiveRoomsUiState> = _uiState.asStateFlow()

    private val _launchEvents = MutableSharedFlow<LiveRoomLaunchPayload>(extraBufferCapacity = 1)
    val launchEvents: SharedFlow<LiveRoomLaunchPayload> = _launchEvents.asSharedFlow()

    fun refresh(groupId: String, silent: Boolean = false) {
        viewModelScope.launch {
            if (!silent) {
                _uiState.value = _uiState.value.copy(isLoading = true, error = null)
            }

            listGroupLiveRooms(groupId)
                .onSuccess { rooms ->
                    _uiState.value = _uiState.value.copy(
                        rooms = rooms,
                        isLoading = false,
                        error = null
                    )
                }
                .onFailure { error ->
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        error = error.message ?: "获取直播房间失败"
                    )
                }
        }
    }

    fun clearError() {
        _uiState.value = _uiState.value.copy(error = null)
    }

    fun join(room: LiveRoomItem) {
        if (_uiState.value.isStartingCall || _uiState.value.joiningRoomId != null) return
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(joiningRoomId = room.roomId, error = null)
            launchRoom(roomSync.join(room), "加入直播房间失败")
        }
    }

    fun startGroupVoiceCall(groupId: String, roomName: String) {
        if (_uiState.value.isStartingCall || _uiState.value.joiningRoomId != null) return
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isStartingCall = true, error = null)
            launchRoom(roomSync.startGroupVoiceCall(groupId, roomName), "发起语音通话失败")
        }
    }

    private suspend fun launchRoom(result: Result<LiveRoomLaunchPayload>, fallback: String) {
        _uiState.value = _uiState.value.copy(
            isStartingCall = false,
            joiningRoomId = null,
            error = result.exceptionOrNull()?.let { it.message ?: fallback }
        )
        result.onSuccess { _launchEvents.emit(it) }
    }
}
