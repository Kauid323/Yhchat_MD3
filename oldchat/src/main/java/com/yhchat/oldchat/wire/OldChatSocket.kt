package com.yhchat.oldchat.wire

import com.yhchat.oldchat.RpcException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import okio.ByteString.Companion.toByteString
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/** A null invalidation requests an authoritative refresh, including after every hello. */
class OldChatSocket {
    private val transport = OldChatTransport()
    private val client = OkHttpClient.Builder().followRedirects(false)
        .pingInterval(25, TimeUnit.SECONDS).build()

    fun events(token: String): Flow<Long?> = callbackFlow<Long?> {
        val noise = transport.socketSession()
        ensureActive()
        val ready = CompletableDeferred<Unit>()
        val hello = JSONObject().put("type", "hello").put("token", token)
            .put("pts", 0L).put("foreground", true)
        val greeting = noise.seal(hello.toString().encodeToByteArray()).toByteString()
        val request = Request.Builder().url("$OLDCHAT_ORIGIN/v3/ws").build()
        val socket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                if (!webSocket.send(greeting)) close(IOException("旧聊握手失败"))
            }

            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                try {
                    require(bytes.size <= 8 * 1024 * 1024)
                    val frame = JSONObject(noise.open(bytes.toByteArray()).decodeToString())
                    val chat = frame.optLong("chat_id").takeIf { it > 0 }
                    when (frame.optString("type")) {
                        "hello_ok" -> ready.complete(Unit)
                        "error" -> throw RpcException(frame.optString("err"), "旧聊实时连接失败")
                        "upd" -> Unit // One batch can affect several direct conversations.
                        "msg", "msg_edit", "msg_delete", "chat" -> {
                            if (ready.isCompleted && trySend(chat).isFailure) close()
                            return
                        }
                        else -> return
                    }
                    if (ready.isCompleted && trySend(null).isFailure) close()
                } catch (e: Exception) {
                    close(e)
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) { close(t) }
            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { close() }
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) { close() }
        })
        val heartbeat = launch {
            if (withTimeoutOrNull(12_000L) { ready.await() } == null) {
                close(IOException("旧聊握手超时"))
                return@launch
            }
            while (isActive) {
                delay(25_000L)
                if (System.currentTimeMillis() >= noise.expiresAt ||
                    !socket.send(noise.seal("""{"type":"ping"}""".encodeToByteArray()).toByteString())) {
                    close()
                    break
                }
            }
        }
        awaitClose {
            heartbeat.cancel()
            socket.cancel()
        }
    }.flowOn(Dispatchers.IO)
}
