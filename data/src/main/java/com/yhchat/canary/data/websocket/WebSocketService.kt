package com.yhchat.canary.data.websocket

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.LocusId
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Icon
import android.os.Build
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.RemoteInput
import androidx.core.app.TaskStackBuilder
import androidx.core.graphics.drawable.IconCompat
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.endpoint.ws.ChatSocket
import com.yhchat.canary.data.model.ChatMessage
import com.yhchat.canary.data.store.BlocklistFilter
import com.yhchat.canary.data.store.ConversationStore
import com.yhchat.canary.data.sync.BlocklistSync
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.mapNotNull
import java.util.*
import javax.inject.Inject
import javax.inject.Singleton

/**
 * WebSocket服务，用于实时接收聊天消息和发送草稿同步
 */
@Singleton
class WebSocketService @Inject constructor(
    @ApplicationContext private val context: Context,
    private val blocklist: BlocklistFilter,
    private val blocklistSync: BlocklistSync,
    private val conversations: ConversationStore,
    private val client: YhClient
) {
    private val tag = "WebSocketService"

    // All lifecycle transitions, including callbacks and disconnect(), share this short lock.
    // No suspension, decoding, or database work is performed while holding it.
    private val connectionLock = Any()
    @Volatile private var webSocket: ChatSocket? = null
    private var heartbeatJob: Job? = null
    private var reconnectJob: Job? = null
    private var isConnected = false
    private var isConnecting = false
    @Volatile private var lastReceivedAt = 0L
    @Volatile private var connectionStartedAt = 0L
    private var reconnectAttempts = 0
    @Volatile private var currentUserId: String? = null
    @Volatile private var currentSessionVersion = -1L
    private var currentPlatform: String = "windows"
    private val currentDeviceId = UUID.randomUUID().toString().replace("-", "")
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    // Recheck on collection as well as on receipt: a slow consumer may straddle sign-out.
    private class Delivery<T>(val owner: SessionOwner, val value: T)
    private val _messageEvents = MutableSharedFlow<Delivery<MessageEvent>>(extraBufferCapacity = 100)
    val messageEvents: Flow<MessageEvent> = _messageEvents.mapNotNull {
        if (it.owner.currentUserId() != null) it.value else null
    }
    private val _draftUpdates = MutableSharedFlow<Delivery<DraftUpdate>>(extraBufferCapacity = 100)
    val draftUpdates: Flow<DraftUpdate> = _draftUpdates.mapNotNull {
        if (it.owner.currentUserId() != null) it.value else null
    }
    private val _connectionState = MutableStateFlow<ConnectionState>(ConnectionState.Disconnected)
    val connectionState: StateFlow<ConnectionState> = _connectionState.asStateFlow()

    // 申请/邀请红点 - WS 收到 invite_apply 时点亮，进入通讯录时由界面清除
    private val _inviteApplyUnread = MutableStateFlow(false)
    val inviteApplyUnread: StateFlow<Boolean> = _inviteApplyUnread.asStateFlow()

    /**
     * 清除申请/邀请红点（点击通讯录导航图标时调用）
     */
    fun clearInviteApplyUnread() {
        if (_inviteApplyUnread.value) {
            _inviteApplyUnread.value = false
        }
    }
    
    // A previous login must never contribute messages to a new notification stack.
    private data class HistoryKey(val version: Long, val chatId: String, val chatType: Int)
    private val notificationMessageHistory = Collections.synchronizedMap(mutableMapOf<HistoryKey, List<NotificationMessage>>())
    
    // 头像缓存 - 避免重复加载（avatarUrl -> Bitmap）
    private val avatarBitmapCache = mutableMapOf<String, Bitmap>()
    
    // 通知消息数据类
    private data class NotificationMessage(
        val senderName: String,
        val content: String,
        val timestamp: Long,
        val senderAvatarUrl: String? = null // 发送者头像URL
    )

    companion object {
        private const val NOTIFICATION_CHANNEL_ID = "chat_messages"
        private const val NOTIFICATION_ID_BASE = 1000
    }
    
    init {
        createNotificationChannel()
    }
    
    /** Publish plugin operations through the same streams as server messages. */
    fun publishPluginMessage(sending: Boolean, message: ChatMessage, accountId: String) {
        val owner = client.activeOwner(accountId) ?: return
        val event = if (sending) MessageEvent.NewMessage(message, fromPlugin = true, accountId = accountId)
        else MessageEvent.MessageDeleted(message.msgId, message, accountId = accountId)
        scope.launch { _messageEvents.emit(Delivery(owner, event)) }
    }

    suspend fun connect(userId: String, platform: String = "windows") = ensureConnected(userId, platform)

    suspend fun ensureConnected(userId: String, platform: String = "android", networkChanged: Boolean = false) {
        currentCoroutineContext().ensureActive()
        val owner = client.activeOwner(userId) ?: return
        synchronized(connectionLock) {
            // A late network callback for the previous user must not cancel the new socket.
            if (owner.currentUserId() != userId || !scope.isActive) return
            val now = SystemClock.elapsedRealtime()
            val stale = isConnected && now - lastReceivedAt > 120_000L
            val stuck = isConnecting && now - connectionStartedAt > 30_000L
            val sameLogin = currentUserId == userId && currentSessionVersion == owner.version
            if (sameLogin && currentPlatform == platform && webSocket != null &&
                !networkChanged && !stale && !stuck
            ) return
            if (!sameLogin) {
                reconnectAttempts = 0
                _inviteApplyUnread.value = false
            }
            connectLocked(owner, platform)
        }
    }

    private fun connectLocked(owner: SessionOwner, platform: String) {
        val userId = owner.currentUserId() ?: return
        reconnectJob?.cancel()
        reconnectJob = null
        val old = webSocket
        webSocket = null
        cleanup()
        old?.cancel()
        currentUserId = userId
        currentSessionVersion = owner.version
        currentPlatform = platform
        isConnecting = true
        connectionStartedAt = SystemClock.elapsedRealtime()
        _connectionState.value = ConnectionState.Connecting
        try {
            webSocket = ChatSocket(client, owner, platform, currentDeviceId, listener)
        } catch (cancelled: CancellationException) {
            cleanup()
            throw cancelled
        } catch (_: Exception) {
            cleanup()
            _connectionState.value = ConnectionState.Error("连接失败")
            scheduleReconnect(owner)
        }
    }

    private val listener: ChatSocket.Listener = object : ChatSocket.Listener {
        override fun opened(socket: ChatSocket, login: () -> Boolean) {
            synchronized(connectionLock) {
                if (socket !== webSocket) return
                if (!login()) {
                    endLocked(socket, ConnectionState.Error("实时连接认证失败"))
                    return
                }
                lastReceivedAt = SystemClock.elapsedRealtime()
                isConnected = true
                isConnecting = false
                reconnectAttempts = 0
                _connectionState.value = ConnectionState.Connected
                startHeartbeat(socket)
            }
            blocklistSync.request(socket.owner)
        }

        override fun received(socket: ChatSocket, bytes: ByteArray?) {
            val userId = synchronized(connectionLock) {
                if (socket !== webSocket) return
                val id = socket.owner.currentUserId()
                if (id == null) {
                    endLocked(socket, ConnectionState.Disconnected)
                    return
                }
                lastReceivedAt = SystemClock.elapsedRealtime()
                id
            }
            if (bytes == null) return
            val parsed = WebSocketMessageParser.parseWebSocketMessage(bytes, userId) ?: return
            if (socket === webSocket && socket.owner.currentUserId() == userId) {
                handleMessage(socket, userId, parsed)
            }
        }

        override fun ended(socket: ChatSocket, failed: Boolean) {
            synchronized(connectionLock) {
                endLocked(socket, if (failed) ConnectionState.Error("连接失败") else ConnectionState.Disconnected)
            }
        }
    }

    private fun endLocked(socket: ChatSocket, state: ConnectionState) {
        if (socket !== webSocket) return
        webSocket = null
        cleanup()
        socket.cancel()
        _connectionState.value = state
        scheduleReconnect(socket.owner)
    }

    private fun scheduleReconnect(owner: SessionOwner) {
        if (owner.currentUserId() == null || reconnectJob?.isActive == true) return
        val attempt = reconnectAttempts + 1
        val backoff = 2000L * (1L shl (attempt - 1).coerceAtMost(4))
        val platform = currentPlatform
        reconnectJob = scope.launch {
            delay((backoff + (0L..600L).random()).coerceAtMost(30_000L))
            val job = currentCoroutineContext().job
            synchronized(connectionLock) {
                if (reconnectJob !== job || !job.isActive || webSocket != null) return@launch
                reconnectJob = null
                if (owner.currentUserId() == null) return@launch
                reconnectAttempts = attempt
                connectLocked(owner, platform)
            }
        }
    }

    internal fun sendDraftInput(owner: SessionOwner, chatId: String, input: String): Boolean =
        synchronized(connectionLock) { isConnected && webSocket?.draft(owner, chatId, input) == true }

    // 只在原账号的活动连接上清空草稿。断线不重放，以免清掉重连后的新输入。
    internal fun clearDraftAfterSend(version: Long, chatId: String) {
        synchronized(connectionLock) {
            val socket = webSocket ?: return
            if (!isConnected || socket.owner.version != version) return
            try {
                socket.clearDraft(chatId)
            } catch (e: RuntimeException) {
                // 消息已经被服务器确认；草稿同步失败不能让调用方重发消息。
                Log.w(tag, "清空远端草稿失败: ${e.javaClass.simpleName}")
            }
        }
    }

    fun disconnect() {
        synchronized(connectionLock) {
            reconnectJob?.cancel()
            reconnectJob = null
            reconnectAttempts = 0
            val old = webSocket
            webSocket = null
            cleanup()
            old?.close()
            _connectionState.value = ConnectionState.Disconnected
        }
    }

    private fun startHeartbeat(socket: ChatSocket) {
        heartbeatJob?.cancel()
        heartbeatJob = scope.launch {
            while (isActive) {
                delay(30_000L)
                synchronized(connectionLock) {
                    if (socket !== webSocket) return@launch
                    when {
                        socket.owner.currentUserId() == null -> endLocked(socket, ConnectionState.Disconnected)
                        SystemClock.elapsedRealtime() - lastReceivedAt > 120_000L ->
                            endLocked(socket, ConnectionState.Error("心跳响应超时"))
                        !socket.heartbeat() -> endLocked(socket, ConnectionState.Error("心跳发送失败"))
                        else -> Unit
                    }
                }
            }
        }
    }

    private fun isCurrentSocket(userId: String, version: Long): Boolean =
        currentUserId == userId && currentSessionVersion == version && client.sessionVersion() == version

    private fun handleMessage(socket: ChatSocket, userId: String, parsed: ParsedMessage) {
        val owner = socket.owner
        fun active() = socket === webSocket && owner.currentUserId() == userId
        when (parsed) {
            is ParsedMessage.NewMessage, is ParsedMessage.EditedMessage -> {
                val message = if (parsed is ParsedMessage.NewMessage) parsed.message
                    else (parsed as ParsedMessage.EditedMessage).message
                scope.launch {
                    if (!active() || blocklist.isBlocked(userId, message.sender.chatId) || !active()) return@launch
                    if (parsed is ParsedMessage.NewMessage) {
                        _messageEvents.emit(Delivery(owner, MessageEvent.NewMessage(message, accountId = userId)))
                        showMessageNotification(message, userId, owner.version)
                    } else {
                        _messageEvents.emit(Delivery(owner, MessageEvent.MessageEdited(message, accountId = userId)))
                    }
                }
            }
            is ParsedMessage.DraftInput -> scope.launch(start = CoroutineStart.UNDISPATCHED) {
                if (active()) _draftUpdates.emit(Delivery(owner, DraftUpdate(parsed.chatId, parsed.input)))
            }
            is ParsedMessage.BotBoardMessage -> scope.launch(start = CoroutineStart.UNDISPATCHED) {
                val event = MessageEvent.BotBoardMessage(parsed.botId, parsed.chatId, parsed.content)
                if (active()) _messageEvents.emit(Delivery(owner, event))
            }
            is ParsedMessage.StreamMessage -> scope.launch(start = CoroutineStart.UNDISPATCHED) {
                val event = MessageEvent.StreamMessage(parsed.msgId, parsed.recvId, parsed.chatId, parsed.content)
                if (active()) _messageEvents.emit(Delivery(owner, event))
            }
            is ParsedMessage.Unknown -> if (parsed.cmd == "invite_apply") synchronized(connectionLock) {
                if (active()) _inviteApplyUnread.value = true
            }
            else -> Unit
        }
    }

    /**
     * 从缓存或网络加载头像（用于通知显示）
     * 优先使用内存缓存，然后是Coil磁盘缓存，最后从网络加载
     */
    private suspend fun loadAvatarBitmap(context: Context, avatarUrl: String?): Bitmap? {
        if (avatarUrl.isNullOrEmpty()) {
            return null
        }
        
        // 1. 检查内存缓存
        avatarBitmapCache[avatarUrl]?.let {
            return it
        }
        
        return try {
            // 提取文件名（用于日志）
            val fileName = avatarUrl.substringAfterLast("/").substringBefore("?")
            
            // 2. 使用Coil加载（会自动使用磁盘缓存）
            val imageLoader = coil.Coil.imageLoader(context)
            val request = ImageRequest.Builder(context)
                .data(avatarUrl)
                .addHeader("Referer", "https://myapp.jwznb.com")
                .addHeader("User-Agent", "Mozilla/5.0 (Linux; Android 10; Mobile) AppleWebKit/537.36")
                .allowHardware(false) // 不使用硬件加速，以便转换为Bitmap
                .size(128, 128) // 限制大小，节省内存和加载时间
                .build()
            
            val result = imageLoader.execute(request)
            if (result is SuccessResult) {
                val drawable = result.drawable
                if (drawable is BitmapDrawable) {
                    val bitmap = drawable.bitmap
                    
                    // 存入内存缓存
                    avatarBitmapCache[avatarUrl] = bitmap
                    
                    // 限制缓存大小（最多缓存50个头像）
                    if (avatarBitmapCache.size > 50) {
                        val oldestKey = avatarBitmapCache.keys.first()
                        avatarBitmapCache.remove(oldestKey)
                    }
                    
                    bitmap
                } else {
                    Log.w(tag, "⚠️ 头像不是BitmapDrawable类型: ${drawable.javaClass.simpleName}")
                    null
                }
            } else {
                Log.w(tag, "⚠️ 头像加载失败: $fileName")
                null
            }
        } catch (e: Exception) {
            Log.e(tag, "❌ 加载头像异常: $avatarUrl", e)
            null
        }
    }
    
    /**
     * 显示消息通知
     */
    private suspend fun showMessageNotification(message: ChatMessage, notificationUserId: String, version: Long) {
        try {
            if (!isCurrentSocket(notificationUserId, version)) return
            // 不为自己的消息显示通知
            if (message.sender.chatId == notificationUserId) {
                return
            }

            val host = WebSocketHostRegistry.requireHost()
            // 应用在前台时不弹出系统通知
            if (host.isInForeground) {
                return
            }

            // 使用与会话列表一致的逻辑确定目标会话
            val isPrivateChat = message.chatId == message.recvId
            val targetChatId = if (isPrivateChat) {
                message.sender.chatId
            } else {
                message.chatId ?: message.sender.chatId
            }
            val targetChatType = if (isPrivateChat) {
                message.sender.chatType
            } else {
                message.chatType ?: message.sender.chatType
            }

            // 私聊时 targetChatId 与 sender.chatId 相同，避免重复读取同一黑名单项。
            if (blocklist.isBlocked(notificationUserId, message.sender.chatId)) {
                return
            }

            // chatId 是缓存表主键；只读目标行，避免每条通知扫描并映射整张会话表。
            val cachedConversation = conversations.cachedConversation(notificationUserId, targetChatId, targetChatType)

            if (cachedConversation?.doNotDisturb == 1) {
                return
            }
            
            val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            
            // 构建通知内容
            val senderName = message.sender.name.ifEmpty { "未知用户" }
            val messageContent = when (message.contentType) {
                8 -> "HTML消息" // HTML消息
                3 -> "Markdown消息" // Markdown消息
                else -> when {
                    !message.content.text.isNullOrEmpty() -> message.content.text
                    !message.content.imageUrl.isNullOrEmpty() -> "[图片]"
                    !message.content.fileUrl.isNullOrEmpty() -> "[文件]"
                    !message.content.audioUrl.isNullOrEmpty() -> "[语音]"
                    !message.content.videoUrl.isNullOrEmpty() -> "[视频]"
                    !message.content.stickerUrl.isNullOrEmpty() -> "[表情]"
                    else -> "[消息]"
                }
            }
            
            // 优先使用同一会话缓存快照，缺失时保持原默认标题。
            val conversationTitle = cachedConversation?.name?.takeIf { it.isNotEmpty() }
                ?: when (targetChatType) {
                    1, 3 -> senderName
                    2 -> "群聊"
                    else -> "会话"
                }
            val conversationAvatarUrl = cachedConversation?.avatarUrl
            
            // 加载会话头像Bitmap（用于通知的大图标）
            val conversationAvatarBitmap = loadAvatarBitmap(context, conversationAvatarUrl)
            if (!isCurrentSocket(notificationUserId, version)) return
            
            val target = ChatNotificationTarget(targetChatId, targetChatType, conversationTitle)
            val chatIntent = host.chatIntent(context, target, ChatNotificationEntry.CONTENT)

            val pendingIntent = TaskStackBuilder.create(context).run {
                addNextIntent(host.mainActivityIntent(context))
                addNextIntent(chatIntent)
                getPendingIntent(
                    targetChatId.hashCode(),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            }
            
            // 创建快捷回复输入框
            val remoteInput = RemoteInput.Builder(host.replyInputKey)
                .setLabel("输入消息...")
                .build()
            
            // 创建快捷回复Intent
            val notificationId = NOTIFICATION_ID_BASE + targetChatId.hashCode()
            val replyIntent = host.replyIntent(context, target, notificationId)
            
            val replyPendingIntent = PendingIntent.getBroadcast(
                context,
                targetChatId.hashCode() + 1000, // 使用不同的requestCode
                replyIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE // 必须使用MUTABLE才能接收RemoteInput
            )
            
            // 创建回复动作
            val replyAction = NotificationCompat.Action.Builder(
                android.R.drawable.ic_menu_send, // 使用系统发送图标
                "回复",
                replyPendingIntent
            )
                .addRemoteInput(remoteInput)
                .setAllowGeneratedReplies(true) // 允许智能回复
                .setShowsUserInterface(false) // 不显示UI，直接在通知中回复
                .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_REPLY) // 标记为回复动作
                .build()
            
            val historyKey = HistoryKey(version, targetChatId, targetChatType)
            val item = NotificationMessage(senderName, messageContent, message.sendTime, message.sender.avatarUrl)
            val messageHistory = synchronized(notificationMessageHistory) {
                (notificationMessageHistory[historyKey].orEmpty() + item).takeLast(10).also {
                    notificationMessageHistory[historyKey] = it
                }
            }
            
            // 创建"我"的Person对象
            val mePerson = androidx.core.app.Person.Builder()
                .setName("我")
                .build()
            
            // 使用 MessagingStyle 显示消息历史堆叠
            val messagingStyle = NotificationCompat.MessagingStyle(mePerson)
                .setConversationTitle(conversationTitle)
                .setGroupConversation(targetChatType == 2) // 群聊时显示为群组会话
            
            // 为每个发送者创建Person对象（包含头像）
            // 预加载所有发送者的头像（限制最多加载5个不同的发送者头像，避免性能问题）
            val uniqueSenders = messageHistory.distinctBy { it.senderAvatarUrl }.take(5)
            val avatarCache = mutableMapOf<String?, Bitmap?>()
            
            uniqueSenders.forEach { msg ->
                if (msg.senderAvatarUrl != null && !avatarCache.containsKey(msg.senderAvatarUrl)) {
                    val bitmap = loadAvatarBitmap(context, msg.senderAvatarUrl)
                    avatarCache[msg.senderAvatarUrl] = bitmap
                    if (bitmap != null) {
                    }
                }
            }
            
            // 为每个发送者创建Person对象
            val senderPersonCache = mutableMapOf<String, androidx.core.app.Person>()
            
            // 添加历史消息
            messageHistory.forEach { msg ->
                // 为每个发送者创建或复用Person对象
                val senderPerson = senderPersonCache.getOrPut(msg.senderName) {
                    val personBuilder = androidx.core.app.Person.Builder()
                        .setName(msg.senderName)
                    
                    // 使用缓存的头像
                    val cachedAvatar = avatarCache[msg.senderAvatarUrl]
                    if (cachedAvatar != null) {
                        personBuilder.setIcon(IconCompat.createWithBitmap(cachedAvatar))
                    }
                    
                    personBuilder.build()
                }
                
                messagingStyle.addMessage(
                    msg.content,
                    msg.timestamp,
                    senderPerson
                )
            }
            
            // 计算未读消息数
            val unreadCount = messageHistory.size
            
            // 创建"标记为已读"动作
            val markReadIntent = host.markReadIntent(context, targetChatId, notificationId)
            
            val markReadPendingIntent = PendingIntent.getBroadcast(
                context,
                targetChatId.hashCode() + 2000,
                markReadIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            
            val markReadAction = NotificationCompat.Action.Builder(
                android.R.drawable.ic_menu_view,
                "标记已读",
                markReadPendingIntent
            )
                .setShowsUserInterface(false)
                .build()
            
            // 构建通知
            val notificationBuilder = NotificationCompat.Builder(context, NOTIFICATION_CHANNEL_ID)
                .setSmallIcon(host.notificationSmallIcon)
                .setStyle(messagingStyle)
                .setContentIntent(pendingIntent)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setCategory(NotificationCompat.CATEGORY_MESSAGE)
                .setNumber(unreadCount) // 显示未读消息数
                .addAction(replyAction) // 添加回复动作
                .addAction(markReadAction) // 添加标记已读动作
                .setOnlyAlertOnce(false) // 每次新消息都提醒
                .setGroup("chat_group_$targetChatId") // 按会话分组
            
            // 设置大图标（会话头像）
            if (conversationAvatarBitmap != null) {
                notificationBuilder.setLargeIcon(conversationAvatarBitmap)
            } else {
            }
            
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                // 为聊天创建桌面图标（用于绑定成对话通知）
                val conversationShortcutId = "shortcut_${targetChatId}" //TODO 变量取什么呢
                val conversationShortcutLocusId = "shortcut_locus_${targetChatId}"//TODO 变量取什么呢
                val conversationShortcutBuilder =
                    ShortcutInfo.Builder(context, conversationShortcutId)
                        .setLocusId(LocusId(conversationShortcutLocusId))
                        .setActivity(host.shortcutActivity(context))
                        .setShortLabel(conversationTitle)
                        .setLongLived(true)
                        .setIntent(
                            host.chatIntent(context, target, ChatNotificationEntry.SHORTCUT)
                        )
                if (conversationAvatarBitmap != null)
                    conversationShortcutBuilder.setIcon(Icon.createWithAdaptiveBitmap(conversationAvatarBitmap))
                val conversationShortcut = conversationShortcutBuilder.build()
                val shortcutManager = context.getSystemService(Context.SHORTCUT_SERVICE) as ShortcutManager
                shortcutManager.pushDynamicShortcut(conversationShortcut) //添加图标到桌面APP的长按菜单中
                notificationBuilder.setShortcutId(conversationShortcutId)

                // 通知气泡（悬浮窗）
                val bubbleIntent = host.chatIntent(context, target, ChatNotificationEntry.BUBBLE)
                val bubbleHeight = (context.resources.displayMetrics.density * 640).toInt()
                val notificationBubbleMetadata = NotificationCompat.BubbleMetadata.Builder(
                    PendingIntent.getActivity(
                        context,
                        notificationId,
                        bubbleIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
                    ),
                    if (conversationAvatarBitmap != null) {
                        IconCompat.createWithAdaptiveBitmap(conversationAvatarBitmap)
                    } else {
                        IconCompat.createWithResource(context, host.notificationBubbleIcon)
                    }
                ).setDesiredHeight(bubbleHeight).build()
                notificationBuilder.setBubbleMetadata(notificationBubbleMetadata)
            }
            
            val notification = notificationBuilder.build()
            
            if (!isCurrentSocket(notificationUserId, version)) return
            notificationManager.notify(notificationId, notification)

            // 同时转一份给 ntfy。
            //
            // 放在系统通知之后：本机通知是主路径，ntfy 是"进程被杀掉之后还能收到"的备胎。
            // 开关和 topic 都在设置里，这里只做一次读取，没开就立刻返回。
            // 走的是异步 HTTP，不会拖住 WS 的收包协程。
            host.forwardNotification(
                context = context,
                title = conversationTitle,
                message = "$senderName：$messageContent"
            )
            
            
            
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            Log.e(tag, "Error showing notification", e)
        }
    }
    
    /**
     * 清除指定会话的通知消息历史（当用户打开会话时调用）
     */
    fun clearNotificationHistory(chatId: String, chatType: Int) {
        notificationMessageHistory.remove(HistoryKey(currentSessionVersion, chatId, chatType))
    }
    
    /**
     * 清除头像缓存
     */
    fun clearAvatarCache() {
        avatarBitmapCache.clear()
    }

    /**
     * 清除账号相关的运行时缓存。
     */
    fun clearRuntimeCaches() {
        notificationMessageHistory.clear()
        avatarBitmapCache.clear()
    }
    
    /**
     * 获取缓存统计信息
     */
    fun getCacheStats(): String {
        return "消息历史: ${notificationMessageHistory.size} 个会话, 头像缓存: ${avatarBitmapCache.size} 个"
    }
    
    /**
     * 创建通知渠道
     */
    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = NotificationChannel(
                NOTIFICATION_CHANNEL_ID,
                "聊天消息",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "接收新的聊天消息通知"
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    setAllowBubbles(true)
                }
            }
            notificationManager.createNotificationChannel(channel)

            // 兼容已存在渠道：确保气泡开关也被应用
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                notificationManager.getNotificationChannel(NOTIFICATION_CHANNEL_ID)?.let { existing ->
                    if (!existing.canBubble()) {
                        existing.setAllowBubbles(true)
                        notificationManager.createNotificationChannel(existing)
                    }
                }
            }
        }
    }
    
    /**
     * 清理资源
     */
    private fun cleanup() {
        isConnected = false
        isConnecting = false
        heartbeatJob?.cancel()
        heartbeatJob = null
    }

    /**
     * 销毁服务
     */
    fun destroy() {
        scope.cancel()
        disconnect()
    }
}

/**
 * WebSocket连接状态
 */
sealed class ConnectionState {
    object Disconnected : ConnectionState()
    object Connecting : ConnectionState()
    object Connected : ConnectionState()
    data class Error(val message: String) : ConnectionState()
}

/**
 * 消息事件
 */
sealed class MessageEvent {
    data class NewMessage(val message: ChatMessage, val fromPlugin: Boolean = false, val accountId: String? = null) : MessageEvent()
    data class MessageEdited(val message: ChatMessage, val accountId: String? = null) : MessageEvent()
    data class MessageDeleted(val msgId: String, val message: ChatMessage? = null, val accountId: String? = null) : MessageEvent()
    data class DraftUpdated(val chatId: String, val input: String) : MessageEvent()
    data class BotBoardMessage(val botId: String, val chatId: String, val content: String) : MessageEvent()
    data class StreamMessage(val msgId: String, val recvId: String, val chatId: String, val content: String) : MessageEvent()
}

/**
 * 草稿更新事件（多端同步）
 */
data class DraftUpdate(
    val chatId: String,
    val input: String,
    val timestamp: Long = System.currentTimeMillis()
)
