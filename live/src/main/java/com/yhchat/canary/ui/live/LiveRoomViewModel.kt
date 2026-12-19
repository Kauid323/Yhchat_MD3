package com.yhchat.canary.ui.live

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.google.gson.Gson
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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
    val currentUserId: String,
    val autoMic: Boolean = false
)

/**
 * Owns the room credentials and the server-side hang-up request.
 *
 * The actual LiveKit room, media publishing and remote track playback live in the
 * local WebView client (assets/live/room.html). That keeps the APK free of the
 * native LiveKit SDK and its multi-megabyte WebRTC binaries.
 */
internal class LiveRoomViewModel(
    application: Application,
    val config: LiveRoomSessionConfig
) : AndroidViewModel(application) {

    companion object {
        private const val TAG = "LiveRoomViewModel"
        private const val LIVE_HANG_UP_URL = "https://chat-go.jwzhd.com/v1/live/hang_up"
    }

    private val okHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    private val gson = Gson()
    private var hasLeftRoom = false

    fun leaveRoom(onComplete: () -> Unit) {
        if (hasLeftRoom) {
            onComplete()
            return
        }
        hasLeftRoom = true
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    hangUp()
                }
            }.onFailure {
                Log.w(TAG, "hang_up request failed", it)
            }
            onComplete()
        }
    }

    private fun hangUp() {
        if (config.userToken.isBlank() || config.roomId.isBlank()) return

        val request = Request.Builder()
            .url(LIVE_HANG_UP_URL)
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
