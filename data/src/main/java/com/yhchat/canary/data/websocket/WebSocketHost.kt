package com.yhchat.canary.data.websocket

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.annotation.DrawableRes

/** Conversation information required by the app's notification destinations. */
data class ChatNotificationTarget(
    val chatId: String,
    val chatType: Int,
    val chatName: String
)

/** Different entry points retain their own Intent actions and extras in the app host. */
enum class ChatNotificationEntry {
    CONTENT,
    SHORTCUT,
    BUBBLE
}

/** App-owned destinations, resources and integrations used by the data layer. */
interface WebSocketHost {
    val isInForeground: Boolean
    val replyInputKey: String

    @get:DrawableRes
    val notificationSmallIcon: Int

    @get:DrawableRes
    val notificationBubbleIcon: Int

    fun mainActivityIntent(context: Context): Intent
    fun shortcutActivity(context: Context): ComponentName
    fun chatIntent(
        context: Context,
        target: ChatNotificationTarget,
        entry: ChatNotificationEntry
    ): Intent
    fun replyIntent(context: Context, target: ChatNotificationTarget, notificationId: Int): Intent
    fun markReadIntent(context: Context, chatId: String, notificationId: Int): Intent

    /** Called after the local system notification has been posted. */
    fun forwardNotification(context: Context, title: String, message: String)
}

/** Install from Application.onCreate before starting any WebSocket connections. */
object WebSocketHostRegistry {
    @Volatile
    private var host: WebSocketHost? = null

    fun install(host: WebSocketHost) {
        this.host = host
    }

    fun requireHost(): WebSocketHost = checkNotNull(host) {
        "WebSocketHost must be installed by the application before notifications are handled"
    }
}
