package com.yhchat.canary

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import com.yhchat.canary.data.websocket.ChatNotificationEntry
import com.yhchat.canary.data.websocket.ChatNotificationTarget
import com.yhchat.canary.data.websocket.WebSocketHost
import com.yhchat.canary.receiver.NotificationReplyReceiver
import com.yhchat.canary.ui.chat.ChatActivity
import com.yhchat.canary.utils.NtfyNotifier

/** App implementation installed in WebSocketHostRegistry during Application.onCreate. */
object DataWebSocketHost : WebSocketHost {
    override val isInForeground: Boolean
        get() = AppForegroundTracker.isInForeground

    override val replyInputKey: String
        get() = NotificationReplyReceiver.KEY_TEXT_REPLY

    override val notificationSmallIcon: Int
        get() = R.drawable.ic_launcher_foreground

    override val notificationBubbleIcon: Int
        get() = R.mipmap.ic_launcher

    override fun mainActivityIntent(context: Context): Intent =
        Intent(context, MainActivity::class.java)

    override fun shortcutActivity(context: Context): ComponentName =
        ComponentName(context, MainActivity::class.java)

    override fun chatIntent(
        context: Context,
        target: ChatNotificationTarget,
        entry: ChatNotificationEntry
    ): Intent = Intent(context, ChatActivity::class.java).apply {
        putExtra("chatId", target.chatId)
        putExtra("chatType", target.chatType)
        putExtra("chatName", target.chatName)
        when (entry) {
            ChatNotificationEntry.CONTENT -> Unit
            ChatNotificationEntry.SHORTCUT -> {
                action = "com.yhchat.canary.action.OPEN_CHAT_SHORTCUT_${target.chatId}"
            }
            ChatNotificationEntry.BUBBLE -> {
                putExtra("fromBubble", true)
                action = "com.yhchat.canary.action.OPEN_CHAT_BUBBLE_${target.chatId}"
                setPackage(context.packageName)
            }
        }
        flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
    }

    override fun replyIntent(
        context: Context,
        target: ChatNotificationTarget,
        notificationId: Int
    ): Intent = Intent(context, NotificationReplyReceiver::class.java).apply {
        putExtra(NotificationReplyReceiver.EXTRA_CHAT_ID, target.chatId)
        putExtra(NotificationReplyReceiver.EXTRA_CHAT_TYPE, target.chatType)
        putExtra(NotificationReplyReceiver.EXTRA_CHAT_NAME, target.chatName)
        putExtra(NotificationReplyReceiver.EXTRA_NOTIFICATION_ID, notificationId)
    }

    override fun markReadIntent(
        context: Context,
        chatId: String,
        notificationId: Int
    ): Intent = Intent(context, NotificationReplyReceiver::class.java).apply {
        action = "ACTION_MARK_AS_READ"
        putExtra(NotificationReplyReceiver.EXTRA_CHAT_ID, chatId)
        putExtra(NotificationReplyReceiver.EXTRA_NOTIFICATION_ID, notificationId)
    }

    override fun forwardNotification(context: Context, title: String, message: String) {
        NtfyNotifier.notify(context = context, title = title, message = message)
    }
}
