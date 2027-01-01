
package com.yhchat.canary.ui.conversation

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yhchat.canary.data.model.Conversation
import com.yhchat.canary.data.model.StickyData
import com.yhchat.canary.data.store.AccountStore
import com.yhchat.canary.data.store.ConversationStore
import com.yhchat.canary.data.sync.ConversationSync
import com.yhchat.canary.data.websocket.WebSocketManager
import com.yhchat.canary.utils.NetworkUtils
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 会话列表ViewModel - 集成置顶会话功能
 */
@HiltViewModel
class ConversationViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val accountStore: AccountStore,
    private val store: ConversationStore,
    private val sync: ConversationSync,
    private val webSocketManager: WebSocketManager
) : ViewModel() {

    companion object {
        /** 会话数据超过该时长未联网刷新过时，再次进入页面 / 回到前台会静默刷新一次 */
        private const val CONVERSATION_REFRESH_STALE_MS = 60_000L

        /** 同一时刻重复触发加载时的去重窗口，避免冷启动时 init 和 ON_RESUME 各请求一次 */
        private const val CONVERSATION_LOAD_DEDUP_MS = 3_000L

        private const val TAG = "ConversationViewModel"
    }

    private var currentActiveUserId: String? = null
    private var cacheCollectionJob: Job? = null
    private var conversationLoadJob: Job? = null
    private var conversationRefreshPending = false
    private var accountGeneration = 0L

    /** 上一次「发起」会话列表网络加载的时间，用于去重 */
    private var lastConversationsLoadStartedAtMs = 0L

    /** 上一次「成功」拿到网络会话数据的时间，0 表示本次进程内还没有成功联网加载过 */
    private var lastConversationsLoadedAtMs = 0L

    init {
        observeNetworkRecovery()
    }

    fun savedAvatarUrl(userId: String) = accountStore.observe().map { accounts ->
        accounts.firstOrNull { it.userId == userId }?.avatarUrl
    }

    // UI状态
    private val _uiState = MutableStateFlow(ConversationUiState())
    val uiState: StateFlow<ConversationUiState> = _uiState.asStateFlow()

    // 会话列表
    private val _conversations = MutableStateFlow<List<Conversation>>(emptyList())
    val connectionState = webSocketManager.getConnectionState()
    private val localUnread = MutableStateFlow<Set<String>>(emptySet())
    val manualUnread = localUnread.asStateFlow()
    // 请求期间只隐藏松手时已存在的未读，保留原始数据以便失败时恢复。
    private val pendingReads = MutableStateFlow<Map<String, Long>>(emptyMap())
    private val localOrder = MutableStateFlow<List<String>?>(null)
    // Keep local reminders out of the Room and server message counts.
    val conversations = combine(_conversations, localUnread, pendingReads) { rows, reminders, pending ->
        if (reminders.isEmpty() && pending.isEmpty()) rows else rows.map { row ->
            val through = pending[row.chatId]
            val visible = if (through != null && row.timestampMs <= through) {
                row.copy(unreadMessage = 0, at = 0)
            } else row
            if (row.chatId in reminders && visible.unreadMessage == 0) visible.copy(unreadMessage = 1) else visible
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun markLocalUnread(chatId: String) {
        if (currentActiveUserId == null) return
        localUnread.value = localUnread.value + chatId
        currentActiveUserId?.let { store.saveReminders(it, localUnread.value) }
    }

    private fun forgetReminder(chatId: String) {
        if (chatId !in localUnread.value) return
        localUnread.value = localUnread.value - chatId
        currentActiveUserId?.let { store.saveReminders(it, localUnread.value) }
    }
    
    // 置顶会话数据
    private val _stickyData = MutableStateFlow<StickyData?>(null)
    val serverStickyData = _stickyData.asStateFlow()
    val legacyStickyData = combine(_stickyData, localOrder) { data, order ->
        if (order == null) return@combine data
        val ranks = order.withIndex().associate { it.value to it.index }
        data?.copy(sticky = data.sticky.distinctBy { it.chatId }.sortedBy { ranks[it.chatId] ?: Int.MAX_VALUE })
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun setLegacyPinOrder(enabled: Boolean) {
        val userId = currentActiveUserId ?: return
        if (pinJob?.isActive == true || !store.hasLegacyPinOrder(userId)) return
        store.setLegacyPinOrderEnabled(userId, enabled)
        localOrder.value = if (enabled) store.readPinOrder(userId) else null
        _uiState.value = _uiState.value.copy(legacyPinOrder = enabled)
        if (!enabled) loadStickyConversations()
    }

    private fun savePinOrder(ids: List<String>) {
        val order = ids.distinct()
        localOrder.value = order
        currentActiveUserId?.let { store.savePinOrder(it, order) }
    }

    private var pinJob: Job? = null
    private var stickyLoadJob: Job? = null
    
    // 置顶会话加载状态（独立于普通会话）
    private val _stickyLoading = MutableStateFlow(false)
    val stickyLoading: StateFlow<Boolean> = _stickyLoading.asStateFlow()
    
    /**
     * 为指定账号初始化会话数据（切换账号时隔离重置；已有缓存时先展示缓存，同时联网静默刷新一次）
     */
    fun initForUser(userId: String) {
        if (userId.isBlank()) return
        if (currentActiveUserId == userId) {
            refreshConversationsIfStale(userId)
            return
        }
        val accountChanged = currentActiveUserId != userId
        val generation = ++accountGeneration
        currentActiveUserId = userId
        pendingReads.value = emptyMap()
        cacheCollectionJob?.cancel()
        pinJob?.cancel()
        stickyLoadJob?.cancel()
        conversationLoadJob?.cancel()
        conversationLoadJob = null
        conversationRefreshPending = false
        lastConversationsLoadStartedAtMs = 0L
        lastConversationsLoadedAtMs = 0L
        _uiState.value = ConversationUiState()
        _stickyLoading.value = false
        if (accountChanged) {
            _conversations.value = emptyList()
            _stickyData.value = null
            localUnread.value = store.reminders(userId)
            val legacy = store.legacyPinOrderEnabled(userId) && store.hasLegacyPinOrder(userId)
            localOrder.value = if (legacy) store.readPinOrder(userId) else null
            _uiState.value = _uiState.value.copy(legacyPinOrder = legacy)
        }

        // 绑定新账号对应数据库的 Flow
        cacheCollectionJob = viewModelScope.launch {
            var firstSnapshot = true
            store.observe(userId).collect { rows ->
                if (accountGeneration != generation) return@collect
                _conversations.value = rows
                if (rows.isNotEmpty()) _uiState.value = _uiState.value.copy(isLoading = false)
                if (firstSnapshot) {
                    firstSnapshot = false
                    if (NetworkUtils.isNetworkAvailable(context)) {
                        refreshConversationsIfStale(userId)
                    }
                }
            }
        }
    }

    /**
     * 数据超过 [CONVERSATION_REFRESH_STALE_MS] 未成功联网刷新过时，静默刷新一次会话列表。
     * 没网时直接跳过（只用缓存）；还没初始化账号（首次进入）时跳过，由 initForUser 负责；
     * 最近刚请求过（[CONVERSATION_LOAD_DEDUP_MS] 内）也会跳过，避免重复请求。
     */
    fun refreshConversationsIfStale(userId: String) {
        if (userId != currentActiveUserId) return
        // 还没完成账号初始化时（首次进入）交给 initForUser 处理，避免重复请求
        if (currentActiveUserId == null) return
        if (!NetworkUtils.isNetworkAvailable(context)) return
        val now = System.currentTimeMillis()
        if (now - lastConversationsLoadStartedAtMs < CONVERSATION_LOAD_DEDUP_MS) return
        val lastLoadedAt = lastConversationsLoadedAtMs
        if (lastLoadedAt != 0L && now - lastLoadedAt < CONVERSATION_REFRESH_STALE_MS) return
        loadConversations(isForceOrPullRefresh = _conversations.value.isEmpty())
        loadStickyConversations()
    }

    /**
     * 监听网络恢复：从「没网」变成「有网」时立刻刷新一次会话列表，
     * 保证「打开软件时没网、之后连上网」也能自动拿到最新数据。
     */
    private fun observeNetworkRecovery() {
        viewModelScope.launch {
            var lastAvailable = NetworkUtils.isNetworkAvailable(context)
            NetworkUtils.networkAvailabilityFlow(context).collect { available ->
                if (available && !lastAvailable) {
                    if (currentActiveUserId != null) {
                        loadConversations(isForceOrPullRefresh = _conversations.value.isEmpty())
                        loadStickyConversations()
                    }
                }
                lastAvailable = available
            }
        }
    }
    
    /**
     * 加载会话列表（从网络，并写入对应账号的专属数据库）
     */
    fun loadConversations(isForceOrPullRefresh: Boolean = true) {
        val userId = currentActiveUserId ?: return
        val showLoading = isForceOrPullRefresh || _conversations.value.isEmpty()
        if (conversationLoadJob?.isActive == true) {
            if (isForceOrPullRefresh) conversationRefreshPending = true
            if (showLoading) _uiState.value = _uiState.value.copy(isLoading = true, error = null)
            return
        }

        val generation = accountGeneration
        lastConversationsLoadStartedAtMs = System.currentTimeMillis()
        _uiState.value = _uiState.value.copy(syncing = true)
        conversationLoadJob = viewModelScope.launch {
            if (showLoading) {
                _uiState.value = _uiState.value.copy(isLoading = true, error = null)
            }
            try {
                sync.refresh(userId)
                coroutineContext.ensureActive()
                if (accountGeneration != generation) return@launch
                _uiState.value = _uiState.value.copy(error = null, syncFailed = false)
                lastConversationsLoadedAtMs = System.currentTimeMillis()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                if (accountGeneration == generation) {
                    Log.e(TAG, "Failed to load conversations", e)
                    _uiState.value = _uiState.value.copy(
                        error = if (_conversations.value.isEmpty()) e.message else null,
                        syncFailed = true
                    )
                }
            } finally {
                if (accountGeneration == generation) {
                    val refreshPending = conversationRefreshPending
                    conversationRefreshPending = false
                    conversationLoadJob = null
                    if (refreshPending) {
                        loadConversations(isForceOrPullRefresh = true)
                    } else {
                        _uiState.value = _uiState.value.copy(isLoading = false, syncing = false)
                    }
                }
            }
        }
    }

    /**
     * 启动WebSocket连接
     */
    fun startWebSocket(userId: String) {
        viewModelScope.launch {
            webSocketManager.connect(userId)
        }
    }
    
    /**
     * 停止WebSocket连接
     */
    fun stopWebSocket() {
        webSocketManager.disconnect()
    }
    
    /**
     * 清除错误信息
     */
    fun clearError() {
        _uiState.value = _uiState.value.copy(error = null)
    }
    
    /**
     * 加载置顶会话列表（独立加载，不影响普通会话）
     */
    fun loadStickyConversations() {
        val userId = currentActiveUserId ?: return
        if (_uiState.value.updatingPins) return
        val generation = accountGeneration
        stickyLoadJob?.cancel()
        stickyLoadJob = viewModelScope.launch {
            if (accountGeneration != generation) return@launch
            _stickyLoading.value = true
            try {
                val result = sync.pins(userId)
                coroutineContext.ensureActive()
                if (accountGeneration == generation) _stickyData.value = result
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (accountGeneration == generation) _uiState.value = _uiState.value.copy(error = error.message ?: "置顶加载失败")
            } finally {
                if (accountGeneration == generation && coroutineContext[Job]?.isActive == true) _stickyLoading.value = false
            }
        }
    }
    
    /**
     * 删除会话
     */
    fun deleteConversation(chatId: String) {
        val userId = currentActiveUserId ?: return
        val generation = accountGeneration
        viewModelScope.launch {
            try {
                sync.delete(userId, chatId)
                if (generation == accountGeneration) forgetReminder(chatId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (generation == accountGeneration) _uiState.value = _uiState.value.copy(error = error.message)
            }
        }
    }
    
    fun hasLegacyPinOrder(): Boolean = currentActiveUserId?.let(store::hasLegacyPinOrder) == true

    fun setPinPosition(conversation: Conversation, index: Int?, allowAdd: Boolean = false) {
        val userId = currentActiveUserId ?: return
        if (pinJob?.isActive == true) return
        if (_uiState.value.legacyPinOrder) {
            setLegacyPinPosition(userId, conversation, index)
            return
        }
        val generation = accountGeneration
        stickyLoadJob?.cancel()
        _stickyLoading.value = false
        _uiState.value = _uiState.value.copy(updatingPins = true, error = null)
        pinJob = viewModelScope.launch {
            try {
                val update = sync.positionPin(userId, conversation.chatId, conversation.chatType, index, allowAdd)
                coroutineContext.ensureActive()
                if (generation != accountGeneration) return@launch
                _stickyData.value = update.data
                if (update.error != null) _uiState.value = _uiState.value.copy(error = update.error)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (generation == accountGeneration) {
                    _uiState.value = _uiState.value.copy(error = error.message ?: "置顶操作失败，请下拉刷新")
                }
            } finally {
                if (generation == accountGeneration) _uiState.value = _uiState.value.copy(updatingPins = false)
            }
        }
    }

    private fun setLegacyPinPosition(userId: String, conversation: Conversation, index: Int?) {
        val generation = accountGeneration
        val id = conversation.chatId
        val ids = legacyStickyData.value?.sticky.orEmpty().map { it.chatId }
        val updated = ids.filterNot { it == id }.toMutableList()
        if (index != null) updated.add(index.coerceIn(0, updated.size), id)
        if ((id in ids) == (index != null)) {
            if (index != null) savePinOrder(updated)
            return
        }
        pinJob = viewModelScope.launch {
            try {
                sync.setPinned(userId, id, conversation.chatType, pinned = index != null)
                if (generation != accountGeneration) return@launch
                savePinOrder(updated)
                loadStickyConversations()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (generation == accountGeneration) _uiState.value = _uiState.value.copy(error = error.message ?: "置顶操作失败")
            }
        }
    }
    
    fun markConversationAsRead(chatId: String) {
        val userId = currentActiveUserId ?: return
        val row = _conversations.value.firstOrNull { it.chatId == chatId }
        if (chatId in localUnread.value) {
            forgetReminder(chatId)
            if (row == null || (row.unreadMessage == 0 && row.at == 0)) return
        }
        val through = row?.timestampMs ?: 0L
        if (pendingReads.value[chatId] == through) return
        pendingReads.value = pendingReads.value + (chatId to through)
        val generation = accountGeneration
        fun isCurrent() = generation == accountGeneration && pendingReads.value[chatId] == through
        viewModelScope.launch {
            try {
                sync.markRead(userId, chatId, through)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (isCurrent()) _uiState.value = _uiState.value.copy(error = error.message ?: "设置已读失败")
            } finally {
                if (isCurrent()) pendingReads.value = pendingReads.value - chatId
            }
        }
    }

/**
 * 会话UI状态
 */
data class ConversationUiState(
    val isLoading: Boolean = false,
    val updatingPins: Boolean = false,
    val legacyPinOrder: Boolean = false,
    val syncing: Boolean = false,
    val syncFailed: Boolean = false,
    val error: String? = null
)

}
