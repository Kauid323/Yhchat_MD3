package com.yhchat.canary.data.store

import android.os.SystemClock
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.LiveRoomLaunchPayload
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** In-memory handoff only. A room must never reconnect using a different login. */
class LiveRoomSession internal constructor(
    private val owner: SessionOwner,
    val roomId: String,
    val roomTitle: String,
    val roomAvatarUrl: String,
    val hostNickname: String,
    val autoMic: Boolean,
    private val ticket: String
) {
    val currentUserId: String? get() = owner.currentUserId()

    /** Only the media client receives its short-lived LiveKit credential. */
    fun mediaTicket(): String? = ticket.takeIf { currentUserId != null }
}

@Singleton
class LiveRoomStore @Inject constructor() {
    private class Pending(val room: LiveRoomSession, val createdAt: Long)
    private val pending = linkedMapOf<String, Pending>()

    @Synchronized
    internal fun prepare(room: LiveRoomSession): Result<LiveRoomLaunchPayload> {
        if (room.currentUserId == null) return Result.failure(IllegalStateException("当前账号已切换"))
        val now = SystemClock.elapsedRealtime()
        pending.entries.removeAll { expired(it.value, now) }
        if (pending.size >= 8) pending.remove(pending.keys.first())
        val id = UUID.randomUUID().toString()
        pending[id] = Pending(room, now)
        return Result.success(LiveRoomLaunchPayload(id))
    }

    @Synchronized
    fun take(launchId: String): LiveRoomSession? {
        val item = pending.remove(launchId) ?: return null
        return item.room.takeUnless { expired(item, SystemClock.elapsedRealtime()) }
    }

    private fun expired(item: Pending, now: Long): Boolean =
        now - item.createdAt >= 60_000L || item.room.currentUserId == null
}
