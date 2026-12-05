package com.yhchat.canary.data.websocket

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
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
import com.google.protobuf.CodedInputStream
import com.google.gson.Gson
import com.google.gson.JsonObject
import com.yhchat.canary.AppForegroundTracker
import com.yhchat.canary.MainActivity
import com.yhchat.canary.R
import com.yhchat.canary.data.model.ChatMessage
import com.yhchat.canary.data.repository.CacheRepository
import com.yhchat.canary.data.repository.TokenRepository
import com.yhchat.canary.proto.chat_ws_go.INFO
import com.yhchat.canary.proto.chat_ws_go.WsMsg
import com.yhchat.canary.proto.chat_ws_go.bot_board_message
import com.yhchat.canary.proto.chat_ws_go.draft_input
import com.yhchat.canary.proto.chat_ws_go.edit_message
import com.yhchat.canary.proto.chat_ws_go.push_message
import com.yhchat.canary.proto.chat_ws_go.stream_message
import com.yhchat.canary.ui.chat.ChatActivity
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.*
import java.util.*
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * WebSocket服务，用于实时接收聊天消息和发送草稿同步
 */
@Singleton
class WebSocketService @Inject constructor(
    private val tokenRepository: TokenRepository,
    private val context: Context
) {
    private val tag = "WebSocketService"
    private val gson = Gson()
    
    @Volatile private var webSocket: WebSocket? = null
    private var heartbeatJob: Job? = null
    private var reconnectJob: Job? = null
    @Volatile private var isConnected = false
    @Volatile private var isConnecting = false
    @Volatile private var shouldReconnect = true
    private val connectionMutex = Mutex()
    @Volatile private var lastReceivedAt = 0L
    @Volatile private var connectionStartedAt = 0L
    private var reconnectAttempts = 0
    private var currentUserId: String? = null
    private var currentPlatform: String = "windows"
    private var currentDeviceId: String = UUID.randomUUID().toString().replace("-", "")
    
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    
    // 消息事件流 - 用于UI更新
    private val _messageEvents = MutableSharedFlow<MessageEvent>(
        replay = 0,
        extraBufferCapacity = 100
    )
    val messageEvents: SharedFlow<MessageEvent> = _messageEvents.asSharedFlow()
    
    // 连接状态流
    private val _connectionState = MutableSharedFlow<ConnectionState>(
        replay = 1,
        extraBufferCapacity = 10
    )
    val connectionState: SharedFlow<ConnectionState> = _connectionState.asSharedFlow()

    // 会话更新流 - 当收到新消息时更新会话列表
    private val _conversationUpdates = MutableSharedFlow<ConversationUpdate>(
        replay = 0,
        extraBufferCapacity = 50
    )
    val conversationUpdates: SharedFlow<ConversationUpdate> = _conversationUpdates.asSharedFlow()
    
    // 草稿更新流 - 用于多端草稿同步
    private val _draftUpdates = MutableSharedFlow<DraftUpdate>(
        replay = 0,
        extraBufferCapacity = 100
    )
    val draftUpdates: SharedFlow<DraftUpdate> = _draftUpdates.asSharedFlow()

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
    
    // 黑名单仓库
    private val blocklistRepository by lazy { com.yhchat.canary.data.repository.BlocklistRepository(context) }
    
    // 通知消息历史 - 用于消息堆叠显示（chatId -> 消息列表）
    private val notificationMessageHistory = mutableMapOf<String, MutableList<NotificationMessage>>()
    
    // 头像缓存 - 避免重复加载（avatarUrl -> Bitmap）
    private val avatarBitmapCache = mutableMapOf<String, Bitmap>()
    
    // 通知消息数据类
    private data class NotificationMessage(
        val senderName: String,
        val content: String,
        val timestamp: Long,
        val senderAvatarUrl: String? = null // 发送者头像URL
    )

    private val okHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.SECONDS) // 禁用读取超时，依赖心跳机制
        .writeTimeout(10, TimeUnit.SECONDS)
        .pingInterval(30, TimeUnit.SECONDS) // OkHttp 自动 ping/pong 帧
        .retryOnConnectionFailure(true)
        .build()

    companion object {
        private const val NOTIFICATION_CHANNEL_ID = "chat_messages"
        private const val NOTIFICATION_ID_BASE = 1000
    }
    
    init {
        createNotificationChannel()
    }
    
    /** Publish plugin operations through the same streams as server messages. */
    fun publishPluginMessage(sending: Boolean, message: ChatMessage, accountId: String) {
        scope.launch {
            val secure = com.yhchat.canary.data.local.SecureTokenStorage.getInstance(context)
            if (secure.getUserId() != accountId || secure.getUserToken().isNullOrBlank()) return@launch
            if (sending) {
                _messageEvents.emit(MessageEvent.NewMessage(message, fromPlugin = true, accountId = accountId))
                if (secure.getUserId() == accountId) {
                    _conversationUpdates.emit(ConversationUpdate.NewMessage(message))
                }
            } else {
                _messageEvents.emit(MessageEvent.MessageDeleted(message.msgId, message, accountId = accountId))
            }
        }
    }

    /**
     * 连接WebSocket
     */
    suspend fun connect(userId: String, platform: String = "windows") {
        connectionMutex.withLock { connectLocked(userId, platform) }
    }

    /** 前台服务和页面会同时请求连接，必须串行判断，避免互相替换 socket。 */
    private suspend fun connectLocked(userId: String, platform: String) {
        if (userId.isBlank()) return
        val sameAccount = currentUserId == userId && currentPlatform == platform
        shouldReconnect = true
        if (sameAccount && webSocket != null && (isConnected || isConnecting)) return

        reconnectJob?.cancel()
        reconnectJob = null
        val oldSocket = webSocket
        webSocket = null // 先失效，旧 socket 的回调不能清理新连接。
        cleanup()
        oldSocket?.cancel()
        currentUserId = userId
        currentPlatform = platform
        isConnecting = true
        connectionStartedAt = SystemClock.elapsedRealtime()

        val token = tokenRepository.getTokenSync()
        if (token.isNullOrBlank()) {
            isConnecting = false
            _connectionState.emit(ConnectionState.Error("未登录"))
            return
        }
        
        try {
            _connectionState.emit(ConnectionState.Connecting)
            
            val request = Request.Builder()
                .url("wss://chat-ws-go.jwzhd.com/ws")
                .build()
            
            webSocket = okHttpClient.newWebSocket(request, object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    if (!isCurrentSocket(webSocket)) {
                        Log.w(tag, "Ignore onOpen from stale socket")
                        return
                    }
                    lastReceivedAt = SystemClock.elapsedRealtime()
                    isConnected = true
                    isConnecting = false
                    reconnectAttempts = 0
                    reconnectJob?.cancel()
                    reconnectJob = null
                    
                    // 发送登录请求 - 参考yh_user_sdk/core/ws.py
                    val loginData = JsonObject().apply {
                        addProperty("seq", UUID.randomUUID().toString().replace("-", ""))
                        addProperty("cmd", "login")
                        add("data", JsonObject().apply {
                            addProperty("userId", userId)
                            addProperty("token", token)
                            addProperty("platform", platform)
                            addProperty("deviceId", currentDeviceId)
                        })
                    }
                    
                    val loginJson = gson.toJson(loginData)
                    webSocket.send(loginJson)
                    
                    scope.launch {
                        _connectionState.emit(ConnectionState.Connected)
                    }
                    
                    // 启动心跳 - 30秒间隔
                    startHeartbeat(webSocket)
                }

                override fun onMessage(webSocket: WebSocket, bytes: okio.ByteString) {
                    if (!isCurrentSocket(webSocket)) {
                        Log.w(tag, "Ignore binary message from stale socket")
                        return
                    }
                    try {
                        lastReceivedAt = SystemClock.elapsedRealtime()
                        handleBinaryMessage(bytes.toByteArray())
                    } catch (e: Exception) {
                        Log.e(tag, "❌ Error handling binary message", e)
                        // 不要因为解析错误而断开连接，继续接收下一条消息
                    }
                }
                
                override fun onMessage(webSocket: WebSocket, text: String) {
                    if (!isCurrentSocket(webSocket)) {
                        Log.w(tag, "Ignore text message from stale socket")
                        return
                    }
                    try {
                        lastReceivedAt = SystemClock.elapsedRealtime()
                        // WebSocket 应该只返回二进制 protobuf 消息，不应该有文本消息
                        // 如果收到文本消息，可能是服务器错误或连接问题
                    } catch (e: Exception) {
                        Log.e(tag, "Error handling text message", e)
                    }
                }
                
                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    if (!isCurrentSocket(webSocket)) {
                        Log.w(tag, "Ignore onClosing from stale socket")
                        return
                    }
                    webSocket.close(code, reason)
                }
                
                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    if (!isCurrentSocket(webSocket)) {
                        Log.w(tag, "Ignore onClosed from stale socket")
                        return
                    }
                    cleanup()
                    this@WebSocketService.webSocket = null
                    isConnecting = false
                    
                    scope.launch {
                        _connectionState.emit(ConnectionState.Disconnected)
                    }
                    scheduleReconnect("closed_$code")
                }
                
                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    if (!isCurrentSocket(webSocket)) {
                        Log.w(tag, "Ignore onFailure from stale socket")
                        return
                    }
                    Log.e(tag, "❌ WebSocket failure: ${t.javaClass.simpleName} - ${t.message}", t)
                    if (response != null) {
                        Log.e(tag, "Response code: ${response.code}, message: ${response.message}")
                    }
                    cleanup()
                    this@WebSocketService.webSocket = null
                    isConnecting = false
                    
                    scope.launch {
                        _connectionState.emit(ConnectionState.Error(t.message ?: "连接失败"))
                    }
                    scheduleReconnect("failure_${t.javaClass.simpleName}")
                }
            })
            
        } catch (e: CancellationException) {
            isConnecting = false
            throw e
        } catch (e: Exception) {
            isConnecting = false
            Log.e(tag, "Error connecting to WebSocket", e)
            _connectionState.emit(ConnectionState.Error(e.message ?: "连接失败"))
            scheduleReconnect("connect_exception_${e.javaClass.simpleName}")
        }
    }
    
    /** 网络切换、任务移除和前台服务巡检使用同一入口，恢复半开连接。 */
    suspend fun ensureConnected(userId: String, platform: String = "android", networkChanged: Boolean = false) {
        connectionMutex.withLock {
            val now = SystemClock.elapsedRealtime()
            val stale = isConnected && now - lastReceivedAt > 120_000L
            val stuck = isConnecting && now - connectionStartedAt > 30_000L
            if (networkChanged || stale || stuck) {
                val previous = webSocket
                webSocket = null
                cleanup()
                previous?.cancel()
                _connectionState.tryEmit(ConnectionState.Disconnected)
            }
            connectLocked(userId, platform)
        }
    }

    private fun isCurrentSocket(socket: WebSocket): Boolean {
        return socket === webSocket
    }

    private fun failSocket(socket: WebSocket, reason: String) {
        if (!isCurrentSocket(socket)) return
        webSocket = null
        cleanup()
        socket.cancel()
        _connectionState.tryEmit(ConnectionState.Error(reason))
        scheduleReconnect(reason)
    }

    private fun scheduleReconnect(reason: String) {
        if (!shouldReconnect) {
            return
        }

        val userId = currentUserId
        if (userId.isNullOrEmpty()) {
            Log.w(tag, "No userId cached, skip reconnect. reason=$reason")
            return
        }

        if (isConnected) {
            return
        }

        if (reconnectJob?.isActive == true) {
            return
        }

        val attempt = reconnectAttempts + 1
        val maxExp = (attempt - 1).coerceAtMost(4)
        val backoffDelay = 2000L * (1L shl maxExp)
        val jitter = (0L..600L).random()
        val delayMs = (backoffDelay + jitter).coerceAtMost(30000L)

        reconnectJob = scope.launch {
            delay(delayMs)

            if (!shouldReconnect || isConnected) {
                return@launch
            }

            reconnectAttempts = attempt
            // connect 会取消排队重连；先移除自身引用，避免重连协程把自己取消。
            reconnectJob = null
            runCatching {
                connect(userId, currentPlatform)
            }.onFailure { e ->
                Log.e(tag, "Reconnect attempt failed", e)
            }
        }
    }

    /**
     * 发送草稿同步消息
     */
    fun sendDraftInput(chatId: String, input: String) {
        if (!isConnected || webSocket == null) {
            Log.w(tag, "WebSocket not connected, cannot send draft")
            return
        }
        
        try {
            // 参考用户提供的草稿同步格式
            val dataObject = JsonObject().apply {
                addProperty("chatId", chatId)
                addProperty("input", input)
                addProperty("deviceId", currentDeviceId)
            }
            val draftData = JsonObject().apply {
                addProperty("seq", UUID.randomUUID().toString().replace("-", ""))
                addProperty("cmd", "inputInfo")
                add("data", dataObject)
            }
            
            val draftJson = gson.toJson(draftData)
            webSocket?.send(draftJson)
            
        } catch (e: Exception) {
            Log.e(tag, "Error sending draft input", e)
        }
    }
    
    /**
     * 断开连接
     */
    fun disconnect() {
        shouldReconnect = false
        reconnectJob?.cancel()
        reconnectJob = null
        reconnectAttempts = 0
        isConnecting = false
        cleanup()
        webSocket?.close(1000, "User disconnect")
        webSocket = null
    }
    
    /**
     * 启动心跳 - 参考yh_user_sdk/core/ws.py
     */
    private fun startHeartbeat(webSocket: WebSocket) {
        heartbeatJob?.cancel()
        heartbeatJob = scope.launch {
            while (isActive && isCurrentSocket(webSocket)) {
                delay(30_000L)
                if (!isCurrentSocket(webSocket)) break
                // 息屏后 TCP 可能仍显示连接中，但网络实际已断；不能只发心跳不检查响应。
                if (SystemClock.elapsedRealtime() - lastReceivedAt > 120_000L) {
                    failSocket(webSocket, "心跳响应超时")
                    break
                }
                try {
                    val heartbeatData = JsonObject().apply {
                        addProperty("seq", UUID.randomUUID().toString().replace("-", ""))
                        addProperty("cmd", "heartbeat")
                        add("data", JsonObject())
                    }
                    if (!webSocket.send(gson.toJson(heartbeatData))) {
                        failSocket(webSocket, "心跳发送失败")
                        break
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    failSocket(webSocket, "心跳异常：${e.message}")
                    break
                }
            }
        }
    }

    /** Read the shared INFO header without materializing unknown payload fields. */
    private fun parseCommandInfo(bytes: ByteArray): INFO? {
        val input = CodedInputStream.newInstance(bytes)
        while (true) {
            val tag = input.readTag()
            if (tag == 0) return null
            // Field 1 is INFO (length-delimited); all other fields are skipped as raw wire data.
            if (tag == 10) return INFO.parseFrom(input.readByteArray())
            if (!input.skipField(tag)) return null
        }
    }

    /**
     * 处理二进制消息 - 参考yh_user_sdk/core/ws.py的decode方法
     */
    private fun handleBinaryMessage(bytes: ByteArray) {
        try {
            // INFO 是每类 WS 消息共用的头部字段；只解析该字段，避免先按 heartbeat_ack 扫描整帧。
            val info = parseCommandInfo(bytes) ?: return
            val cmd = info.cmd
            
            
            when (cmd) {
                "login_ack" -> {
                    // 登录响应，连接已完全建立（如果服务器有发送的话）
                }
                
                "heartbeat_ack" -> {
                    // 心跳响应，连接正常
                }
                
                "push_message" -> {
                    // 新消息推送
                    val pushMessage = push_message.parseFrom(bytes)
                    if (pushMessage.hasData() && pushMessage.data.hasMsg()) {
                        val protoMsg = pushMessage.data.msg
                        val chatMessage = convertWsMsgToMessage(protoMsg)
                        
                        // 详细日志用于调试
                        
                        val notificationUserId = currentUserId
                        scope.launch {
                            val senderId = chatMessage.sender.chatId
                            if (blocklistRepository.isUserBlocked(senderId)) {
                                return@launch
                            }
                            
                            // 发送消息事件供UI更新
                            _messageEvents.emit(MessageEvent.NewMessage(chatMessage, accountId = notificationUserId))
                            
                            // 更新会话列表
                            _conversationUpdates.emit(ConversationUpdate.NewMessage(chatMessage))
                            
                            // 显示通知（在协程中）
                            showMessageNotificationAsync(chatMessage, notificationUserId)
                        }
                        
                    }
                }
                
                "edit_message" -> {
                    // 消息编辑
                    val editMessage = edit_message.parseFrom(bytes)
                    if (editMessage.hasData() && editMessage.data.hasMsg()) {
                        val protoMsg = editMessage.data.msg
                        val chatMessage = convertWsMsgToMessage(protoMsg)
                        val eventAccountId = currentUserId

                        
                        scope.launch {
                            val senderId = chatMessage.sender.chatId
                            if (blocklistRepository.isUserBlocked(senderId)) {
                                return@launch
                            }
                            
                            _messageEvents.emit(MessageEvent.MessageEdited(chatMessage, accountId = eventAccountId))
                            _conversationUpdates.emit(ConversationUpdate.MessageEdited(chatMessage))
                        }
                        
                    }
                }
                
                "draft_input" -> {
                    // 草稿同步（多端输入同步）
                    val draftInput = draft_input.parseFrom(bytes)
                    if (draftInput.hasData() && draftInput.data.hasDraft()) {
                        val draft = draftInput.data.draft
                        scope.launch {
                            // 直接发射草稿更新事件，只需要chatId判断就够了
                            _draftUpdates.emit(
                                DraftUpdate(
                                    chatId = draft.chatId,
                                    input = draft.input
                                )
                            )
                            
                            Log.d(tag, "✅ 草稿更新事件已发射")
                        }
                    }
                }
                
                "bot_board_message" -> {
                    // 机器人公告
                    val botBoardMessage = bot_board_message.parseFrom(bytes)
                    if (botBoardMessage.hasData() && botBoardMessage.data.hasBoard()) {
                        val board = botBoardMessage.data.board
                        
                        scope.launch {
                            _messageEvents.emit(MessageEvent.BotBoardMessage(
                                board.botId, 
                                board.chatId, 
                                board.content
                            ))
                        }
                    }
                }
                
                "stream_message" -> {
                    // 流式消息
                    val streamMsg = stream_message.parseFrom(bytes)
                    if (streamMsg.hasData() && streamMsg.data.hasMsg()) {
                        val msg = streamMsg.data.msg
                        
                        scope.launch {
                            _messageEvents.emit(MessageEvent.StreamMessage(
                                msgId = msg.msgId,
                                recvId = msg.recvId,
                                chatId = msg.chatId,
                                content = msg.content
                            ))
                        }
                    }
                }
                
                "invite_apply" -> {
                    // 有人申请/邀请我（好友申请、群聊/机器人邀请）
                    // 协议里这条推送只有 info.seq / info.cmd，没有申请人信息，所以只点亮红点，
                    // 真正的数据由通讯录的「申请/邀请列表」重新请求获取
                    _inviteApplyUnread.value = true
                }
                
                else -> {
                }
            }
            
        } catch (e: Exception) {
            Log.e(tag, "Error parsing binary message", e)
        }
    }
    
    /**
     * 将WebSocket Proto消息转换为应用内消息模型
     * 注意：消息应该放在protoMsg.chatId对应的会话中，而不是sender.chatId
     */
    private fun convertWsMsgToMessage(protoMsg: WsMsg): ChatMessage {
        val sender = com.yhchat.canary.data.model.MessageSender(
            chatId = protoMsg.sender.chatId,
            chatType = protoMsg.sender.chatType,
            name = protoMsg.sender.name,
            avatarUrl = protoMsg.sender.avatarUrl,
            tagOld = protoMsg.sender.tagOldList,
            tag = protoMsg.sender.tagList.map { tag ->
                com.yhchat.canary.data.model.MessageTag(
                    id = tag.id,
                    text = tag.text,
                    color = tag.color
                )
            }
        )

        val content = com.yhchat.canary.data.model.MessageContent(
            text = if (protoMsg.content.text.isNotEmpty()) protoMsg.content.text else null,
            buttons = if (protoMsg.content.buttons.isNotEmpty()) protoMsg.content.buttons else null,
            imageUrl = if (protoMsg.content.imageUrl.isNotEmpty()) protoMsg.content.imageUrl else null,
            fileName = if (protoMsg.content.fileName.isNotEmpty()) protoMsg.content.fileName else null,
            fileUrl = if (protoMsg.content.fileUrl.isNotEmpty()) protoMsg.content.fileUrl else null,
            form = if (protoMsg.content.form.isNotEmpty()) protoMsg.content.form else null,
            quoteMsgText = if (protoMsg.content.quoteMsgText.isNotEmpty()) protoMsg.content.quoteMsgText else null,
            stickerUrl = if (protoMsg.content.stickerUrl.isNotEmpty()) protoMsg.content.stickerUrl else null,
            postId = if (protoMsg.content.postId.isNotEmpty()) protoMsg.content.postId else null,
            postTitle = if (protoMsg.content.postTitle.isNotEmpty()) protoMsg.content.postTitle else null,
            postContent = if (protoMsg.content.postContent.isNotEmpty()) protoMsg.content.postContent else null,
            postContentType = if (protoMsg.content.postContentType.isNotEmpty()) protoMsg.content.postContentType else null,
            expressionId = if (protoMsg.content.expressionId.isNotEmpty()) protoMsg.content.expressionId else null,
            fileSize = if (protoMsg.content.fileSize > 0) protoMsg.content.fileSize else null,
            videoUrl = if (protoMsg.content.videoUrl.isNotEmpty()) protoMsg.content.videoUrl else null,
            audioUrl = if (protoMsg.content.audioUrl.isNotEmpty()) protoMsg.content.audioUrl else null,
            audioTime = if (protoMsg.content.audioTime > 0) protoMsg.content.audioTime else null,
            stickerItemId = if (protoMsg.content.stickerItemId > 0) protoMsg.content.stickerItemId else null,
            stickerPackId = if (protoMsg.content.stickerPackId > 0) protoMsg.content.stickerPackId else null,
            callText = if (protoMsg.content.callText.isNotEmpty()) protoMsg.content.callText else null,
            callStatusText = if (protoMsg.content.callStatusText.isNotEmpty()) protoMsg.content.callStatusText else null,
            width = if (protoMsg.content.width > 0) protoMsg.content.width else null,
            height = if (protoMsg.content.height > 0) protoMsg.content.height else null
        )

        val cmd = if (protoMsg.hasCmd()) {
            com.yhchat.canary.data.model.MessageCmd(
                name = protoMsg.cmd.name,
                type = protoMsg.cmd.id.toInt()
            )
        } else null

        val direction = when {
            protoMsg.sender.chatId.isBlank() -> ""
            !currentUserId.isNullOrBlank() && protoMsg.sender.chatId.isNotBlank() -> {
                if (protoMsg.sender.chatId == currentUserId) "right" else "left"
            }
            protoMsg.sender.chatId == protoMsg.recvId -> "right"
            else -> "left"
        }
        
        return ChatMessage(
            msgId = protoMsg.msgId,
            sender = sender,
            direction = direction,
            contentType = protoMsg.contentType,
            content = content,
            sendTime = protoMsg.timestamp,
            cmd = cmd,
            msgDeleteTime = if (protoMsg.deleteTime > 0) protoMsg.deleteTime else null,
            quoteMsgId = if (protoMsg.quoteMsgId.isNotEmpty()) protoMsg.quoteMsgId else null,
            msgSeq = if (protoMsg.msgSeq > 0) protoMsg.msgSeq else null,
            editTime = if (protoMsg.editTime > 0) protoMsg.editTime else null,
            chatId = protoMsg.chatId.takeIf { it.isNotBlank() },
            chatType = protoMsg.chatType.takeIf { it > 0 },
            recvId = protoMsg.recvId.takeIf { it.isNotBlank() }
        )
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
     * 显示消息通知（异步版本，支持加载头像）
     */
    private suspend fun showMessageNotificationAsync(message: ChatMessage, notificationUserId: String?) {
        withContext(Dispatchers.IO) {
            if (notificationUserId != currentUserId) return@withContext
            try {
                showMessageNotification(message, notificationUserId)
            } catch (e: Exception) {
                Log.e(tag, "Error showing notification", e)
            }
        }
    }
    
    /**
     * 显示消息通知
     */
    private suspend fun showMessageNotification(message: ChatMessage, notificationUserId: String?) {
        try {
            // 不为自己的消息显示通知
            if (message.sender.chatId == notificationUserId) {
                return
            }

            // 应用在前台时不弹出系统通知
            if (AppForegroundTracker.isInForeground) {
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
            if (blocklistRepository.isUserBlocked(message.sender.chatId)) {
                return
            }

            // chatId 是缓存表主键；只读目标行，避免每条通知扫描并映射整张会话表。
            val cachedTitleConversation = CacheRepository(context)
                .getCachedConversationSync(targetChatId, notificationUserId)
            val cachedConversation = cachedTitleConversation
                ?.takeIf { it.chatType == targetChatType }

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
            val conversationTitle = cachedTitleConversation?.name?.takeIf { it.isNotEmpty() }
                ?: when (targetChatType) {
                    1, 3 -> senderName
                    2 -> "群聊"
                    else -> "会话"
                }
            val conversationAvatarUrl = cachedConversation?.avatarUrl
            
            // 加载会话头像Bitmap（用于通知的大图标）
            val conversationAvatarBitmap = loadAvatarBitmap(context, conversationAvatarUrl)
            
            val chatIntent = Intent(context, ChatActivity::class.java).apply {
                putExtra("chatId", targetChatId)
                putExtra("chatType", targetChatType)
                putExtra("chatName", conversationTitle)
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }

            val pendingIntent = TaskStackBuilder.create(context).run {
                addNextIntent(Intent(context, MainActivity::class.java))
                addNextIntent(chatIntent)
                getPendingIntent(
                    targetChatId.hashCode(),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            }
            
            // 创建快捷回复输入框
            val remoteInput = RemoteInput.Builder(com.yhchat.canary.receiver.NotificationReplyReceiver.KEY_TEXT_REPLY)
                .setLabel("输入消息...")
                .build()
            
            // 创建快捷回复Intent
            val notificationId = NOTIFICATION_ID_BASE + targetChatId.hashCode()
            val replyIntent = Intent(context, com.yhchat.canary.receiver.NotificationReplyReceiver::class.java).apply {
                putExtra(com.yhchat.canary.receiver.NotificationReplyReceiver.EXTRA_CHAT_ID, targetChatId)
                putExtra(com.yhchat.canary.receiver.NotificationReplyReceiver.EXTRA_CHAT_TYPE, targetChatType)
                putExtra(com.yhchat.canary.receiver.NotificationReplyReceiver.EXTRA_CHAT_NAME, conversationTitle)
                putExtra(com.yhchat.canary.receiver.NotificationReplyReceiver.EXTRA_NOTIFICATION_ID, notificationId)
            }
            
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
            
            // 添加到消息历史
            val historyKey = "$targetChatId-$targetChatType"
            if (!notificationMessageHistory.containsKey(historyKey)) {
                notificationMessageHistory[historyKey] = mutableListOf()
            }
            notificationMessageHistory[historyKey]?.add(
                NotificationMessage(
                    senderName = senderName, 
                    content = messageContent, 
                    timestamp = message.sendTime,
                    senderAvatarUrl = message.sender.avatarUrl
                )
            )
            
            // 限制历史消息数量（最多保留10条）
            val messageHistory = notificationMessageHistory[historyKey] ?: mutableListOf()
            if (messageHistory.size > 10) {
                messageHistory.removeAt(0)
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
            val markReadIntent = Intent(context, com.yhchat.canary.receiver.NotificationReplyReceiver::class.java).apply {
                action = "ACTION_MARK_AS_READ"
                putExtra(com.yhchat.canary.receiver.NotificationReplyReceiver.EXTRA_CHAT_ID, targetChatId)
                putExtra(com.yhchat.canary.receiver.NotificationReplyReceiver.EXTRA_NOTIFICATION_ID, notificationId)
            }
            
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
                .setSmallIcon(R.drawable.ic_launcher_foreground)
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
                        .setActivity(ComponentName(context, MainActivity::class.java))
                        .setShortLabel(conversationTitle)
                        .setLongLived(true)
                        .setIntent(
                            Intent(context, ChatActivity::class.java).apply {
                                putExtra("chatId", targetChatId)
                                putExtra("chatType", targetChatType)
                                putExtra("chatName", conversationTitle)
                                action = "com.yhchat.canary.action.OPEN_CHAT_SHORTCUT_$targetChatId"
                                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                            }
                        )
                if (conversationAvatarBitmap != null)
                    conversationShortcutBuilder.setIcon(Icon.createWithAdaptiveBitmap(conversationAvatarBitmap))
                val conversationShortcut = conversationShortcutBuilder.build()
                val shortcutManager = context.getSystemService(Context.SHORTCUT_SERVICE) as ShortcutManager
                shortcutManager.pushDynamicShortcut(conversationShortcut) //添加图标到桌面APP的长按菜单中
                notificationBuilder.setShortcutId(conversationShortcutId)

                // 通知气泡（悬浮窗）
                val bubbleIntent = Intent(context, ChatActivity::class.java).apply {
                    putExtra("chatId", targetChatId)
                    putExtra("chatType", targetChatType)
                    putExtra("chatName", conversationTitle)
                    putExtra("fromBubble", true)
                    action = "com.yhchat.canary.action.OPEN_CHAT_BUBBLE_$targetChatId"
                    setPackage(context.packageName)
                    flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                }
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
                        IconCompat.createWithResource(context, R.mipmap.ic_launcher)
                    }
                ).setDesiredHeight(bubbleHeight).build()
                notificationBuilder.setBubbleMetadata(notificationBubbleMetadata)
            }
            
            val notification = notificationBuilder.build()
            
            // 显示通知，使用正确的chatId的哈希作为通知ID
            notificationManager.notify(notificationId, notification)

            // 同时转一份给 ntfy。
            //
            // 放在系统通知之后：本机通知是主路径，ntfy 是"进程被杀掉之后还能收到"的备胎。
            // 开关和 topic 都在设置里，这里只做一次读取，没开就立刻返回。
            // 走的是异步 HTTP，不会拖住 WS 的收包协程。
            com.yhchat.canary.utils.NtfyNotifier.notify(
                context = context,
                title = conversationTitle,
                message = "$senderName：$messageContent"
            )
            
            
            
        } catch (e: Exception) {
            Log.e(tag, "Error showing notification", e)
        }
    }
    
    /**
     * 清除指定会话的通知消息历史（当用户打开会话时调用）
     */
    fun clearNotificationHistory(chatId: String, chatType: Int) {
        // 为了兼容性保留chatType参数，但历史key还是需要包含chatType的
        val historyKey = "$chatId-$chatType"
        notificationMessageHistory.remove(historyKey)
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
        shouldReconnect = false
        disconnect()
        scope.cancel()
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
 * 会话更新事件
 */
sealed class ConversationUpdate {
    data class NewMessage(val message: ChatMessage) : ConversationUpdate()
    data class MessageEdited(val message: ChatMessage) : ConversationUpdate()
}

/**
 * 草稿更新事件（多端同步）
 */
data class DraftUpdate(
    val chatId: String,  // 只需要chatId判断就够了
    val input: String,
    val timestamp: Long = System.currentTimeMillis()
)
