package com.yhchat.canary.data.endpoint.ws

import com.google.gson.JsonObject
import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.loginRealtime
import com.yhchat.canary.data.core.network.openRealtime
import com.yhchat.canary.data.core.network.realtimeFrame
import com.yhchat.canary.data.core.session.SessionOwner
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString

/** One /ws upgrade per instance. Authentication is only attempted by the active connection. */
internal class ChatSocket(
    client: YhClient,
    val owner: SessionOwner,
    platform: String,
    private val deviceId: String,
    listener: Listener
) {
    interface Listener {
        fun opened(socket: ChatSocket, login: () -> Boolean)
        fun received(socket: ChatSocket, bytes: ByteArray?)
        fun ended(socket: ChatSocket, failed: Boolean)
    }

    private val connection = client.openRealtime(owner, object : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            listener.opened(this@ChatSocket) {
                client.loginRealtime(webSocket, response, owner, platform, deviceId)
            }
        }

        override fun onMessage(webSocket: WebSocket, bytes: ByteString) =
            listener.received(this@ChatSocket, bytes.toByteArray())

        override fun onMessage(webSocket: WebSocket, text: String) = listener.received(this@ChatSocket, null)

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            webSocket.close(1000, null)
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) =
            listener.ended(this@ChatSocket, failed = false)

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) =
            listener.ended(this@ChatSocket, failed = true)
    })

    fun draft(sender: SessionOwner, chatId: String, input: String): Boolean {
        if (sender.version != owner.version) return false
        return sendDraftFrame("inputInfo", chatId, input)
    }

    fun clearDraft(chatId: String): Boolean = sendDraftFrame("draft_input", chatId, "")

    private fun sendDraftFrame(command: String, chatId: String, input: String): Boolean {
        if (chatId.isBlank()) return false
        val frame = realtimeFrame(command, JsonObject().apply {
            addProperty("chatId", chatId)
            addProperty("input", input)
            addProperty("deviceId", deviceId)
        })
        return owner.currentUserId() != null && connection.send(frame)
    }

    fun heartbeat(): Boolean = owner.currentUserId() != null && connection.send(realtimeFrame("heartbeat"))
    fun cancel() = connection.cancel()
    fun close() = connection.close(1000, "User disconnect")
}
