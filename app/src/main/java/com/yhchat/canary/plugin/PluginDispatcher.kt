package com.yhchat.canary.plugin

// Adapted from murexide-project/Murexide (GPL-3.0), commit 8d6819159dc0b723e4337643e68adbd66103056e.

import android.app.Activity
import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import com.yhchat.canary.data.model.ChatMessage
import java.lang.ref.WeakReference

object PluginDispatcher {
    fun dispatchMessageEvent(context: Context, type: String, message: ChatMessage, accountSnapshot: PluginAccountSnapshot? = null) {
        dispatchAppEvent(context, "ws.message", mapOf(
            "type" to (if ((message.msgDeleteTime ?: 0L) > 0L) "recall" else type), "msgId" to message.msgId,
            "chatId" to message.chatId, "chatType" to message.chatType,
            "senderId" to (if (type == "edit") "" else message.sender.chatId),
            "senderName" to (if (type == "edit") "" else message.sender.name),
            "content" to message.content.text.orEmpty(),
            "contentType" to message.contentType, "timestamp" to message.sendTime
        ), accountSnapshot = accountSnapshot)
    }

    fun dispatchAppEvent(context: Context, event: String, extras: Map<String, Any?> = emptyMap(), accountSnapshot: PluginAccountSnapshot? = null) {
        val activity = PluginActivityTracker.currentActivity()
        val state = when (event) {
            "ws.connected" -> mapOf("connected" to true, "ws.connected" to true)
            "ws.disconnected" -> mapOf("connected" to false, "ws.connected" to false)
            "network.online" -> mapOf("online" to true, "network.online" to true)
            "network.offline" -> mapOf("online" to false, "network.online" to false)
            else -> emptyMap()
        }
        dispatch(context, activity?.let(PluginSystem::pageName), event, state + extras, activity, accountSnapshot = accountSnapshot)
    }

    fun dispatchActivityEvent(activity: Activity, event: String, extras: Map<String, Any?> = emptyMap()) {
        dispatch(activity, PluginSystem.pageName(activity), event, extras, activity)
    }

    fun refreshActivityPlugins(pluginIds: Set<String>) {
        if (pluginIds.isEmpty()) return
        val reference = WeakReference(PluginActivityTracker.currentActivity() ?: return)
        Handler(Looper.getMainLooper()).post {
            val activity = reference.get() ?: return@post
            if (activity.isFinishing || activity.isDestroyed) return@post
            if (PluginActivityTracker.currentActivity() !== activity) return@post
            if (activity is LifecycleOwner && !activity.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return@post
            dispatch(activity, PluginSystem.pageName(activity), "resumed", emptyMap(), activity, pluginIds)
        }
    }

    private fun dispatch(context: Context, pageClass: String?, event: String, extras: Map<String, Any?>, activity: Activity?, pluginIds: Set<String>? = null, accountSnapshot: PluginAccountSnapshot? = null) {
        val fileEvent = when (event) {
            "created" -> "onCreated"
            "started" -> "onStarted"
            "resumed" -> "onResumed"
            "paused" -> "onPaused"
            "stopped" -> "onStopped"
            "destroyed" -> "onDestroyed"
            "saveInstanceState" -> "onSaveInstanceState"
            "ws.message" -> "onWSMsg"
            "ws.connected", "ws.disconnected" -> "onWSStateChanged"
            "network.online", "network.offline" -> "onNetworkChanged"
            "account.changed" -> "onAccountChanged"
            "app.foreground" -> "onAppForeground"
            else -> event.takeIf { it.matches(Regex("on[A-Za-z][A-Za-z0-9_]*")) } ?: return
        }
        val appContext = context.applicationContext
        val eventAccount = accountSnapshot ?: PluginAccountSnapshot.capture(appContext)
        val activityReference = activity?.let { WeakReference(it) }
        for (plugin in PluginSession.allPlugins()) {
            if (pluginIds != null && plugin.manifest.id !in pluginIds) continue
            val scripts = plugin.events.filter { it.event == fileEvent && (it.page == "regular" || it.page == pageClass) }
                .sortedBy { if (it.page == "regular") 0 else 1 }
            if (scripts.isEmpty()) continue
            PluginScripts.enqueue(appContext, plugin.manifest.id) {
                if (PluginSession.findPlugin(plugin.manifest.id) !== plugin) return@enqueue
                scripts.forEach { script ->
                    PluginScripts.executeEvent(appContext, plugin, script, pageClass, event, extras, activityReference?.get(), eventAccount)
                }
            }
        }
        if (activity != null) PluginScripts.refreshActivity(activity)
    }
}
