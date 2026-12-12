package com.yhchat.canary.plugin

// Adapted from murexide-project/Murexide (GPL-3.0), commit 8d6819159dc0b723e4337643e68adbd66103056e.

import android.app.Activity
import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Bundle
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.yhchat.canary.R
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Article
import androidx.compose.material.icons.automirrored.filled.NavigateNext
import androidx.compose.material.icons.filled.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import java.lang.ref.WeakReference

object PluginPermissions {
    const val NETWORK = "network"
    const val CLIPBOARD = "clipboard"
    const val NOTIFICATION = "notification"
    const val VIBRATE = "vibrate"
    const val READ_SETTINGS = "readSettings"
    const val READ_ACCOUNT = "readAccount"
    const val OPEN_CHAT = "openChat"
    const val START_ACTIVITY = "startActivity"
    const val RESTART = "restartApp"
    const val OPEN_URL = "openUrl"
    const val STORAGE = "storage"
    const val LOG = "log"
    const val SHARE = "share"
    const val USER_BOT = "user_bot"
    const val ALL = "all"

    val KNOWN = setOf(
        NETWORK, CLIPBOARD, NOTIFICATION, VIBRATE, READ_SETTINGS,
        READ_ACCOUNT, OPEN_CHAT, START_ACTIVITY, RESTART, OPEN_URL,
        STORAGE, LOG, SHARE, USER_BOT, ALL
    )

    fun label(p: String): String = when (p) {
        NETWORK -> "网络请求"
        CLIPBOARD -> "读写剪贴板"
        NOTIFICATION -> "发送通知"
        VIBRATE -> "震动"
        READ_SETTINGS -> "读取应用设置"
        READ_ACCOUNT -> "读取当前账号"
        OPEN_CHAT -> "打开会话"
        START_ACTIVITY -> "启动 Activity"
        RESTART -> "重启应用"
        OPEN_URL -> "打开外部链接"
        STORAGE -> "插件存储"
        LOG -> "写入日志"
        SHARE -> "系统分享"
        USER_BOT -> "用户 Bot（发送与撤回消息）"
        ALL -> "全部权限"
        else -> p
    }

    fun icon(p: String): ImageVector = when (p) {
        NETWORK -> Icons.Default.CloudUpload
        CLIPBOARD -> Icons.Default.ContentCopy
        NOTIFICATION -> Icons.Default.Notifications
        VIBRATE -> Icons.Default.PlayCircle
        READ_SETTINGS -> Icons.Default.Settings
        READ_ACCOUNT -> Icons.Default.Person
        OPEN_CHAT -> Icons.Default.ChatBubble
        START_ACTIVITY -> Icons.AutoMirrored.Filled.NavigateNext
        RESTART -> Icons.Default.Refresh
        OPEN_URL -> Icons.Default.Link
        STORAGE -> Icons.Default.Storage
        LOG -> Icons.AutoMirrored.Filled.Article
        SHARE -> Icons.Default.Share
        USER_BOT -> Icons.Default.SmartToy
        ALL -> Icons.Default.AdminPanelSettings
        else -> Icons.Default.Build
    }

    fun risk(p: String): Int = when (p) {
        ALL, USER_BOT -> 3
        NETWORK, READ_ACCOUNT, READ_SETTINGS, OPEN_CHAT, START_ACTIVITY, RESTART, STORAGE -> 2
        else -> 1
    }

    fun description(p: String): String = when (p) {
        NETWORK -> "可向外部服务器收发数据，你的消息内容可能被插件读取"
        CLIPBOARD -> "可读取或覆盖系统剪贴板内容"
        NOTIFICATION -> "可向通知栏推送消息"
        VIBRATE -> "可触发设备震动反馈"
        READ_SETTINGS -> "可读取主题、开关等应用设置"
        READ_ACCOUNT -> "可读取当前登录账号的用户名与头像"
        OPEN_CHAT -> "可直接跳转到指定会话"
        START_ACTIVITY -> "可通过完整类名启动应用内任意页面"
        RESTART -> "可触发应用重启"
        OPEN_URL -> "可调用浏览器打开任意链接"
        STORAGE -> "可在插件自己的空间内持久化数据"
        LOG -> "可写入插件日志文件"
        SHARE -> "可调用系统分享面板"
        USER_BOT -> "可使用当前登录账号自动发送消息或撤回消息，操作会直接影响真实会话，请仅授权可信插件"
        ALL -> "等同于授予以上全部能力，请仅信任可信来源"
        else -> "未知权限"
    }
}

object PluginNotification {
    private const val CHANNEL_ID = "plugin_notifications"
    private const val CHANNEL_NAME = "插件通知"

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL_ID, CHANNEL_NAME, NotificationManager.IMPORTANCE_DEFAULT)
            context.getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
        }
    }

    fun post(context: Context, pluginId: String, title: String, content: String) {
        ensureChannel(context)
        val id = (pluginId.hashCode() xor title.hashCode())
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(content)
            .setStyle(NotificationCompat.BigTextStyle().bigText(content))
            .setAutoCancel(true)
        runCatching {
            NotificationManagerCompat.from(context).notify(id, builder.build())
        }
    }
}

object PluginSystem {
    @Volatile var publishLocalMessage: ((Boolean, com.yhchat.canary.data.model.ChatMessage, String) -> Unit)? = null

    // These host pages moved or were renamed; retain Murexide's public page ids.
    private val activityAliases = mapOf(
        "com.juhao.murexide.ui.about.AboutActivity" to "com.yhchat.canary.ui.settings.AppInfoActivity",
        "com.juhao.murexide.ui.chatsearch.ChatSearchActivity" to "com.yhchat.canary.ui.group.ChatSearchActivity",
        "com.juhao.murexide.ui.community.ba.BaDetailActivity" to "com.yhchat.canary.ui.community.BoardDetailActivity",
        "com.juhao.murexide.ui.community.ba.CreatePostActivity" to "com.yhchat.canary.ui.community.CreatePostActivity",
        "com.juhao.murexide.ui.community.detail.PostDetailActivity" to "com.yhchat.canary.ui.community.PostDetailActivity",
        "com.juhao.murexide.ui.community.myposts.MyPostsActivity" to "com.yhchat.canary.ui.community.MyPostsActivity",
        "com.juhao.murexide.ui.conversation.CreationActivity" to "com.yhchat.canary.ui.create.CreateActivity",
        "com.juhao.murexide.ui.conversationdetail.DiskActivity" to "com.yhchat.canary.ui.disk.GroupDiskActivity",
        "com.juhao.murexide.ui.conversationdetail.GroupSettingsActivity" to "com.yhchat.canary.ui.group.GroupSettingsActivity",
        "com.juhao.murexide.ui.conversationdetail.BotSettingsActivity" to "com.yhchat.canary.ui.bot.BotEditActivity",
        "com.juhao.murexide.ui.conversationdetail.GroupTagActivity" to "com.yhchat.canary.ui.group.GroupTagManagementActivity",
        "com.juhao.murexide.ui.settings.chatbackground.ChatBackgroundActivity" to "com.yhchat.canary.ui.background.ChatBackgroundActivity",
        "com.juhao.murexide.ui.sticker.StickerDetailActivity" to "com.yhchat.canary.ui.sticker.StickerPackDetailActivity"
    )
    private val upstreamActivities = activityAliases.entries.associate { (upstream, host) -> host to upstream }

    fun pageName(activity: Activity): String = upstreamActivities[activity.javaClass.name]
        ?: activity.javaClass.name.replace("com.yhchat.canary", "com.juhao.murexide")

    fun hostActivity(name: String): String = activityAliases[name]
        ?: name.replace("com.juhao.murexide", "com.yhchat.canary")

    fun hostActivityExtras(context: Context, name: String, extras: Map<String, Any?>): Map<String, Any?> {
        if (!name.startsWith("com.juhao.murexide.")) return extras
        val result = extras.toMutableMap()
        fun alias(source: String, target: String) {
            if (source in extras && target !in extras) result[target] = extras[source]
        }
        when (name.removePrefix("com.juhao.murexide.")) {
            "ui.chat.ChatActivity" -> {
                alias("chat_id", "chatId")
                alias("chat_type", "chatType")
                alias("chat_name", "chatName")
                alias("chat_avatar", "avatarUrl")
                alias("search_target_msg_id", "searchTargetMsgId")
                alias("search_target_msg_seq", "searchTargetMsgSeq")
            }
            "ui.community.ba.BaDetailActivity", "ui.community.ba.CreatePostActivity" -> {
                alias("ba_id", "board_id")
                alias("ba_name", "board_name")
                if (name.endsWith(".CreatePostActivity")) {
                    val editing = (extras["post_id"] as? Number)?.toLong()?.let { it > 0L } == true
                    alias("title", if (editing) "original_title" else "draft_title")
                    alias("content", if (editing) "original_content" else "draft_content")
                    if (!editing && "content_type" in extras && "draft_markdown_mode" !in extras) {
                        result["draft_markdown_mode"] = (extras["content_type"] as? Number)?.toInt() == 2
                    }
                }
            }
            "ui.conversationdetail.DiskActivity" -> alias("chat_id", "extra_group_id")
            "ui.conversationdetail.GroupSettingsActivity" -> {
                alias("group_id", "groupId")
                alias("group_name", "groupName")
            }
            "ui.conversationdetail.BotSettingsActivity" -> {
                alias("bot_id", "botId")
                alias("bot_name", "botName")
            }
            "ui.sticker.StickerDetailActivity" -> {
                if ("pack_id" in extras && "sticker_pack_id" !in extras) {
                    result["sticker_pack_id"] = extras["pack_id"].toString()
                }
            }
            "ui.conversation.CreationActivity" -> if ("initial_tab" !in extras) {
                when (extras["creation_kind"]) {
                    "GROUP" -> result["initial_tab"] = 0
                    "BOT" -> result["initial_tab"] = 1
                }
            }
        }
        // These upstream pages read the active account themselves; the host expects an Intent token.
        if (name in setOf("com.juhao.murexide.ui.community.ba.CreatePostActivity",
                "com.juhao.murexide.ui.community.myposts.MyPostsActivity") && "token" !in extras) {
            result["token"] = com.yhchat.canary.data.local.SecureTokenStorage.getInstance(context).getUserToken().orEmpty()
        }
        return result
    }

    fun dispatchAccountChanged(context: Context) {
        val app = context.applicationContext
        val snapshot = PluginAccountSnapshot.capture(app)
        val id = snapshot.id
        PluginScripts.enqueue(app, "plugin") {
            val account = id?.let { uid -> runCatching {
                kotlinx.coroutines.runBlocking {
                    com.yhchat.canary.data.local.AppDatabase.getDatabase(app).savedAccountDao().getAccount(uid)
                }
            }.getOrNull() }
            PluginDispatcher.dispatchAppEvent(app, "account.changed", mapOf(
                "accountId" to id, "username" to account?.name, "avatar" to account?.avatarUrl
            ), accountSnapshot = snapshot)
        }
    }

    fun start(application: Application, service: com.yhchat.canary.data.websocket.WebSocketService) {
        publishLocalMessage = service::publishPluginMessage
        PluginNotification.ensureChannel(application)
        // Publish loaded plugins and enqueue onLaunched before accepting host events.
        PluginManager.init(application)
        application.registerActivityLifecycleCallbacks(PluginActivityTracker)
        application.registerActivityLifecycleCallbacks(PluginActivityCallbacks())
        PluginScripts.enqueue(application, "plugin") {
            PluginDispatcher.dispatchAppEvent(application, if (wsConnected) "ws.connected" else "ws.disconnected")
            PluginDispatcher.dispatchAppEvent(application, if (isNetworkOnline(application)) "network.online" else "network.offline")
            dispatchAccountChanged(application)
        }
        val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO)
        scope.launch {
            service.messageEvents.collect { event ->
                when (event) {
                    is com.yhchat.canary.data.websocket.MessageEvent.NewMessage -> if (!event.fromPlugin) PluginDispatcher.dispatchMessageEvent(application, "new", event.message, event.accountId?.let(::PluginAccountSnapshot))
                    is com.yhchat.canary.data.websocket.MessageEvent.MessageEdited -> PluginDispatcher.dispatchMessageEvent(application, "edit", event.message, event.accountId?.let(::PluginAccountSnapshot))
                    is com.yhchat.canary.data.websocket.MessageEvent.MessageDeleted -> {
                        val message = event.message
                        if (message != null) PluginDispatcher.dispatchMessageEvent(application, "recall", message, event.accountId?.let(::PluginAccountSnapshot))
                        else PluginDispatcher.dispatchAppEvent(application, "ws.message", mapOf("type" to "recall", "msgId" to event.msgId), accountSnapshot = event.accountId?.let(::PluginAccountSnapshot))
                    }
                    else -> Unit
                }
            }
        }
        scope.launch {
            service.connectionState.collect { state ->
                val connected = state is com.yhchat.canary.data.websocket.ConnectionState.Connected
                if (connected != wsConnected) {
                    wsConnected = connected
                    PluginDispatcher.dispatchAppEvent(application, if (connected) "ws.connected" else "ws.disconnected")
                }
            }
        }
        val cm = application.getSystemService(ConnectivityManager::class.java)
        setNetworkOnline(isNetworkOnline(application))
        cm?.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
            private fun update() {
                val online = isNetworkOnline(application)
                if (online != networkOnline.value) {
                    setNetworkOnline(online)
                    PluginDispatcher.dispatchAppEvent(application, if (online) "network.online" else "network.offline")
                }
            }
            override fun onAvailable(network: android.net.Network) = update()
            override fun onLost(network: android.net.Network) = update()
            override fun onCapabilitiesChanged(network: android.net.Network, caps: NetworkCapabilities) = update()
        })
    }

    val httpClient = okhttp3.OkHttpClient.Builder()
        .connectTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
        .readTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
        .writeTimeout(30, java.util.concurrent.TimeUnit.SECONDS).build()
    private val _networkOnline = MutableStateFlow(true)
    val networkOnline: StateFlow<Boolean> = _networkOnline.asStateFlow()

    @Volatile var wsConnected: Boolean = false

    fun setNetworkOnline(online: Boolean) {
        _networkOnline.value = online
    }

    fun isNetworkOnline(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    fun isWsConnected(): Boolean = wsConnected
}

object PluginActivityTracker : Application.ActivityLifecycleCallbacks {
    @Volatile
    private var current: WeakReference<Activity>? = null

    fun currentActivity(): Activity? = current?.get()

    override fun onActivityResumed(activity: Activity) {
        current = WeakReference(activity)
    }

    override fun onActivityPaused(activity: Activity) { }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) { }
    override fun onActivityStarted(activity: Activity) { }
    override fun onActivityStopped(activity: Activity) { }
    override fun onActivityDestroyed(activity: Activity) {
        if (current?.get() === activity) current = null
    }
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) { }
}