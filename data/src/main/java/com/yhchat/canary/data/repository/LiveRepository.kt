package com.yhchat.canary.data.repository

import com.yhchat.canary.data.api.ApiService
import com.yhchat.canary.data.model.GroupLiveRoomsRequest
import com.yhchat.canary.data.model.LiveHangUpRequest
import com.yhchat.canary.data.endpoint.live.JoinLiveRoom
import com.yhchat.canary.data.endpoint.msg.SendMessage
import com.yhchat.canary.data.model.LiveJoinResponse
import com.yhchat.canary.data.model.LiveRoomInfo
import com.yhchat.canary.data.model.LiveRoomInfoRequest
import com.yhchat.canary.data.model.LiveRoomItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.UUID
import javax.inject.Inject

data class GroupVoiceCallStart(
    val roomId: String,
    val joinToken: String,
    val title: String
)

class LiveRepository @Inject constructor(
    private val apiService: ApiService,
    private val sendMessage: SendMessage,
    private val joinRoom: JoinLiveRoom,
    private val tokenRepository: TokenRepository
) {
    suspend fun getSessionToken(): String? = tokenRepository.getTokenSync()

    fun getCurrentUserId(): String? = tokenRepository.getUserIdSync()

    suspend fun getGroupLiveRooms(groupId: String): Result<List<LiveRoomItem>> = withContext(Dispatchers.IO) {
        runCatching {
            val token = tokenRepository.getTokenSync().orEmpty()
            require(token.isNotBlank()) { "未登录" }

            val response = apiService.getGroupLiveRooms(
                token = token,
                request = GroupLiveRoomsRequest(groupId = groupId)
            )

            require(response.isSuccessful) { "获取直播房间失败: HTTP ${response.code()}" }
            val body = response.body() ?: error("直播房间响应为空")
            require(body.code == 1) { body.message.ifBlank { "获取直播房间失败" } }

            body.data?.rooms.orEmpty()
        }
    }

    suspend fun joinLiveRoom(roomId: String, chatId: String): Result<LiveJoinResponse> =
        joinRoom(roomId, chatId)

    suspend fun getLiveRoomInfo(roomId: String): Result<LiveRoomInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val token = tokenRepository.getTokenSync().orEmpty()
            require(token.isNotBlank()) { "未登录" }

            val response = apiService.getLiveRoomInfo(
                token = token,
                request = LiveRoomInfoRequest(roomId = roomId)
            )

            require(response.isSuccessful) { "获取房间详情失败: HTTP ${response.code()}" }
            val body = response.body() ?: error("房间详情响应为空")
            require(body.code == 1) { body.message.ifBlank { "获取房间详情失败" } }
            body.data?.room ?: error("房间详情为空")
        }
    }

    suspend fun hangUpLiveRoom(roomId: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val token = tokenRepository.getTokenSync().orEmpty()
            require(token.isNotBlank()) { "未登录" }

            val response = apiService.hangUpLiveRoom(
                token = token,
                request = LiveHangUpRequest(roomId = roomId)
            )

            require(response.isSuccessful) { "挂断房间失败: HTTP ${response.code()}" }
            val body = response.body() ?: error("挂断房间响应为空")
            require(body.code == 1) { body.message.ifBlank { "挂断房间失败" } }
        }
    }

    /**
     * Sends a content-type 13 group voice call message and returns the LiveKit token the
     * server issues for the room it just created.
     */
    suspend fun startGroupVoiceCall(
        groupId: String,
        roomName: String
    ): Result<GroupVoiceCallStart> {
        val displayName = roomName.trim().take(60).ifBlank { "语音通话" }
        val msgId = UUID.randomUUID().toString().replace("-", "")
        val issued = sendMessage.startCall(msgId, groupId, displayName).getOrElse { return Result.failure(it) }
        val joinToken = issued.ifBlank {
            joinRoom(msgId, groupId).getOrElse { error ->
                return Result.failure(IllegalStateException("语音通话消息已发送，但自动加入失败：${error.message}", error))
            }.data?.joinToken.orEmpty()
        }
        return Result.success(GroupVoiceCallStart(roomId = msgId, joinToken = joinToken, title = displayName))
    }
}
