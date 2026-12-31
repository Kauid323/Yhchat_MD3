package com.yhchat.canary.data.websocket

import android.util.Log
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.store.MessageWriter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * WebSocket管理器 - 协调WebSocket服务和数据存储
 * 负责处理收到的消息并更新本地数据
 */
@Singleton
class WebSocketManager @Inject constructor(
    private val webSocketService: WebSocketService,
    private val writer: MessageWriter
) {
    private val tag = "WebSocketManager"
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    
    init {
        // 在初始化时就开始持续监听WebSocket消息
        // 使用SupervisorJob确保一个子协程失败不会影响其他协程
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            webSocketService.messageEvents.collect { event ->
                handleMessageEvent(event)
            }
        }
    }
    
    /**
     * 连接WebSocket
     */
    suspend fun connect(userId: String, platform: String = "android") {
        webSocketService.connect(userId, platform)
    }
    
    /**
     * 断开WebSocket连接
     */
    fun disconnect() {
        webSocketService.disconnect()
    }
    
    /**
     * 发送草稿同步
     */
    fun sendDraftInput(owner: SessionOwner, chatId: String, input: String): Boolean =
        webSocketService.sendDraftInput(owner, chatId, input)
    
    /**
     * 获取连接状态流
     */
    fun getConnectionState(): SharedFlow<ConnectionState> {
        return webSocketService.connectionState
    }
    
    /**
     * 获取消息事件流 - 供UI监听
     */
    fun getMessageEvents(): Flow<MessageEvent> {
        return webSocketService.messageEvents
    }
    
    /**
     * 获取草稿更新流 - 供聊天界面UI监听（多端同步）
     */
    fun getDraftUpdates(): Flow<DraftUpdate> {
        return webSocketService.draftUpdates
    }
    
    /**
     * 清除指定会话的通知历史
     */
    fun clearNotificationHistory(chatId: String, chatType: Int) {
        webSocketService.clearNotificationHistory(chatId, chatType)
    }
    
    /**
     * 清除头像缓存
     */
    fun clearAvatarCache() {
        webSocketService.clearAvatarCache()
    }
    
    /**
     * 处理消息事件
     */
    private suspend fun handleMessageEvent(event: MessageEvent) {
        try {
            when (event) {
                is MessageEvent.NewMessage -> writer.apply(event.accountId, event.message, edited = false)
                is MessageEvent.MessageEdited -> writer.apply(event.accountId, event.message, edited = true)
                is MessageEvent.MessageDeleted -> writer.delete(event.accountId, event.msgId)
                is MessageEvent.DraftUpdated -> {
                    
                    // 可以在这里处理草稿同步，比如更新UI状态
                    // 暂时只记录日志
                }
                
                is MessageEvent.BotBoardMessage -> {
                    
                    // 处理机器人公告消息
                    // 可以显示为系统消息或特殊通知
                }
                
                is MessageEvent.StreamMessage -> {
                    // 流式消息由前台实时渲染，无需写入本地数据库
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            Log.e(tag, "Error handling message event", e)
        }
    }
    
    /**
     * 销毁管理器
     */
    fun destroy() {
        scope.cancel()
        webSocketService.destroy()
    }
}
