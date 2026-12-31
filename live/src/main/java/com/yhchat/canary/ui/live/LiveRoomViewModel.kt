package com.yhchat.canary.ui.live

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yhchat.canary.data.endpoint.live.HangUpLiveRoom
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class LiveRoomViewModel @Inject constructor(
    private val hangUp: HangUpLiveRoom
) : ViewModel() {
    private var roomId = ""
    private var hasLeftRoom = false

    fun attachRoom(id: String) {
        roomId = id
    }

    fun leaveRoom(onComplete: () -> Unit) {
        if (hasLeftRoom || roomId.isBlank()) {
            onComplete()
            return
        }
        hasLeftRoom = true
        viewModelScope.launch {
            hangUp(roomId).onFailure {
                Log.w("LiveRoomViewModel", "挂断直播房间失败")
            }
            onComplete()
        }
    }
}
