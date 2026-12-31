package com.yhchat.canary.data.core.network

import com.google.gson.JsonObject
import com.yhchat.canary.data.core.session.SessionOwner
import java.util.UUID
import java.util.concurrent.TimeUnit
import okhttp3.CookieJar
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener

// OkHttp canonicalizes wss to https. The upgrade itself carries no credentials.
private val upgrade = Request.Builder().url("wss://chat-ws-go.jwzhd.com/ws").build()
private val realtime by lazy {
    OkHttpClient.Builder()
        .cookieJar(CookieJar.NO_COOKIES)
        .followRedirects(false)
        .followSslRedirects(false)
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .pingInterval(30, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()
}

internal fun YhClient.openRealtime(owner: SessionOwner, listener: WebSocketListener): WebSocket {
    check(owner.currentUserId() != null) { "当前账号已切换" }
    return realtime.newWebSocket(upgrade, listener)
}

internal fun YhClient.loginRealtime(
    socket: WebSocket, response: Response, owner: SessionOwner, platform: String, deviceId: String
): Boolean {
    if (response.code != 101 || response.priorResponse != null || response.request.url != upgrade.url ||
        socket.request().url != upgrade.url || response.handshake == null
    ) return false
    val session = sessionFor(owner) ?: return false
    val frame = realtimeFrame("login", JsonObject().apply {
        addProperty("userId", session.userId)
        addProperty("token", session.token)
        addProperty("platform", platform)
        addProperty("deviceId", deviceId)
    })
    return owner.currentUserId() != null && socket.send(frame)
}

internal fun realtimeFrame(command: String, data: JsonObject = JsonObject()): String = JsonObject().apply {
    addProperty("seq", UUID.randomUUID().toString().replace("-", ""))
    addProperty("cmd", command)
    add("data", data)
}.toString()
