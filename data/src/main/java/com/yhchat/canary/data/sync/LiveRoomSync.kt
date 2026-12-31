package com.yhchat.canary.data.sync

import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.endpoint.live.GetLiveRoomInfo
import com.yhchat.canary.data.endpoint.live.HangUpLiveRoom
import com.yhchat.canary.data.endpoint.live.JoinLiveRoom
import com.yhchat.canary.data.endpoint.msg.SendMessage
import com.yhchat.canary.data.model.LiveRoomItem
import com.yhchat.canary.data.model.LiveRoomLaunchPayload
import com.yhchat.canary.data.store.LiveRoomSession
import com.yhchat.canary.data.store.LiveRoomStore
import java.util.UUID
import javax.inject.Inject

class LiveRoomSync @Inject constructor(
    private val owner: SessionOwner,
    private val joinRoom: JoinLiveRoom,
    private val roomInfo: GetLiveRoomInfo,
    private val hangUp: HangUpLiveRoom,
    private val sendMessage: SendMessage,
    private val rooms: LiveRoomStore
) {
    suspend fun join(room: LiveRoomItem): Result<LiveRoomLaunchPayload> {
        val joined = joinRoom(room.roomId, room.chatId).getOrElse { return Result.failure(it) }
        val info = roomInfo(room.roomId).getOrElse { error ->
            hangUp(room.roomId)
            return Result.failure(error)
        }
        return rooms.prepare(LiveRoomSession(
            owner = owner,
            roomId = room.roomId,
            roomTitle = info.title.orEmpty().ifBlank { room.title.orEmpty().ifBlank { "语音房间" } },
            roomAvatarUrl = room.avatarUrl,
            hostNickname = room.nickname,
            autoMic = false,
            ticket = joined.data?.joinToken.orEmpty()
        ))
    }

    suspend fun startGroupVoiceCall(groupId: String, roomName: String): Result<LiveRoomLaunchPayload> {
        val displayName = roomName.trim().take(60).ifBlank { "语音通话" }
        val msgId = UUID.randomUUID().toString().replace("-", "")
        val issued = sendMessage.startCall(msgId, groupId, displayName).getOrElse { return Result.failure(it) }
        // Some servers accept the call message without returning the media credential.
        val ticket = issued.ifBlank {
            joinRoom(msgId, groupId).getOrElse { error ->
                return Result.failure(IllegalStateException("语音通话消息已发送，但自动加入失败：${error.message}", error))
            }.data?.joinToken.orEmpty()
        }
        return rooms.prepare(LiveRoomSession(
            owner = owner,
            roomId = msgId,
            roomTitle = displayName,
            roomAvatarUrl = "",
            hostNickname = "我",
            autoMic = true,
            ticket = ticket
        ))
    }
}
