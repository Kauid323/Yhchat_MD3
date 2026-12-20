package com.yhchat.canary.data.repository

import com.yhchat.canary.data.api.ApiService
import com.yhchat.canary.data.model.GroupLiveRoomsRequest
import com.yhchat.canary.data.model.LiveHangUpRequest
import com.yhchat.canary.data.model.LiveJoinRequest
import com.yhchat.canary.data.model.LiveJoinResponse
import com.yhchat.canary.data.model.LiveRoomInfo
import com.yhchat.canary.data.model.LiveRoomInfoRequest
import com.yhchat.canary.data.model.LiveRoomItem
import com.yhchat.canary.proto.send_message
import com.yhchat.canary.proto.send_message_send
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

data class GroupVoiceCallStart(
    val roomId: String,
    val joinToken: String,
    val title: String
)

@Singleton
class LiveRepository @Inject constructor(
    private val apiService: ApiService,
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

    suspend fun joinLiveRoom(roomId: String, chatId: String): Result<LiveJoinResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val token = tokenRepository.getTokenSync().orEmpty()
            require(token.isNotBlank()) { "未登录" }

            val response = apiService.joinLiveRoom(
                token = token,
                request = LiveJoinRequest(roomId = roomId, chatId = chatId)
            )

            require(response.isSuccessful) { "加入房间失败: HTTP ${response.code()}" }
            val body = response.body() ?: error("加入房间响应为空")
            require(body.code == 1) { body.message.ifBlank { "加入房间失败" } }
            require(body.data?.joinToken?.isNotBlank() == true) { "加入房间 token 为空" }
            body
        }
    }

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
        invitees: List<String>,
        roomName: String
    ): Result<GroupVoiceCallStart> = withContext(Dispatchers.IO) {
        runCatching {
            val token = tokenRepository.getTokenSync().orEmpty()
            require(token.isNotBlank()) { "未登录" }
            val displayName = roomName.trim().take(60).ifBlank { "语音通话" }
            val msgId = UUID.randomUUID().toString().replace("-", "")
            val content = send_message_send.Content.newBuilder()
                .setRoomName(displayName)
                .addAllCallInvitees(invitees.map { it.trim() }.filter { it.isNotEmpty() }.distinct())
                .build()
            val request = send_message_send.newBuilder()
                .setMsgId(msgId)
                .setChatId(groupId)
                .setChatType(2L)
                .setContent(content)
                .setContentType(13L)
                .build()
            val response = apiService.sendMessage(
                token = token,
                request = request.toByteArray().toRequestBody("application/x-protobuf".toMediaType())
            )
            if (!response.isSuccessful) {
                val errorBytes = response.errorBody()?.use { it.bytes() }.orEmpty()
                val serverMessage = runCatching { send_message.parseFrom(errorBytes).status.msg }
                    .getOrNull()
                    ?.takeIf { it.isNotBlank() }
                    ?: errorBytes.toString(Charsets.UTF_8).trim()
                        .takeIf { it.isNotBlank() && it.none { ch -> ch == '\u0000' } }
                        ?.take(180)
                error(
                    "发送通话消息失败: HTTP ${response.code()}" +
                        (serverMessage?.let { "，$it" } ?: "")
                )
            }
            val body = response.body() ?: error("发起语音通话响应为空")
            val parsed = body.use { send_message.parseFrom(it.bytes()) }
            require(parsed.status.code == 1) {
                "发送通话消息失败" +
                    (parsed.status.msg.takeIf { it.isNotBlank() }?.let { "：$it" } ?: "：服务器拒绝了请求")
            }
            var joinToken = parsed.joinToken
            if (joinToken.isBlank()) {
                val joinResult = joinLiveRoom(msgId, groupId)
                joinToken = joinResult.getOrNull()?.data?.joinToken.orEmpty()
                require(joinToken.isNotBlank()) {
                    val reason = joinResult.exceptionOrNull()?.message
                    "语音通话消息已发送，但自动加入失败" +
                        (reason?.takeIf { it.isNotBlank() }?.let { "：$it" } ?: "：服务器未返回入会凭据")
                }
            }
            GroupVoiceCallStart(roomId = msgId, joinToken = joinToken, title = displayName)
        }
    }
}
