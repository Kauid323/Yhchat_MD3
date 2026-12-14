package com.yhchat.canary.ui.chat

import android.content.Context
import com.yhchat.canary.messaging.AttachmentKind
import android.content.SharedPreferences
import android.util.Log
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.cachedIn
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.yhchat.canary.data.local.ReadPositionStore
import com.yhchat.canary.data.model.BotLlmParamValue
import com.yhchat.canary.data.model.BotLlmRefParamItem
import com.yhchat.canary.data.model.ChatMessage
import com.yhchat.canary.data.model.GroupDetail
import com.yhchat.canary.data.model.GroupMemberInfo
import com.yhchat.canary.data.model.SplitUploadProgress
import com.yhchat.canary.data.model.MsgForwardReceive
import com.yhchat.canary.data.repository.BlocklistRepository
import com.yhchat.canary.data.repository.GroupRepository
import com.yhchat.canary.data.repository.MessageRepository
import com.yhchat.canary.data.repository.ChatMessagePagingSource
import com.yhchat.canary.data.repository.SendMessageMedia
import com.yhchat.canary.data.repository.SendMessagePayload
import com.yhchat.canary.data.repository.TokenRepository
import com.yhchat.canary.data.websocket.MessageEvent
import com.yhchat.canary.data.websocket.WebSocketManager
import com.yhchat.canary.proto.bot.board
import com.yhchat.canary.proto.bot.bot_info
import com.yhchat.canary.proto.group.Bot_data
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

data class ChatUiState(
    val error: String? = null,
    val isConnected: Boolean = false,
    val newMessageReceived: Boolean = false,  // 标记是否收到新消息
    val groupInfo: GroupDetail? = null,
    val groupMembers: Map<String, GroupMemberInfo> = emptyMap(),  // 群成员信息：chatId -> GroupMemberInfo
    val groupMemberCount: Int = 0,
    val botInfo: bot_info? = null,
    val botBoard: board? = null,  // 机器人看板（单个机器人聊天）
    val groupBots: List<Bot_data> = emptyList(),  // 群聊中的机器人列表
    val groupBotBoards: Map<String, board.Board_data> = emptyMap(),  // 群聊机器人看板：botId -> board_data
    val botLlmRefParams: List<BotLlmRefParamItem> = emptyList(),
    val botLlmParamValues: Map<String, List<BotLlmParamValue>> = emptyMap(),
    val chatBackgroundUrl: String? = null,  // 聊天背景图片URL
    val menuButtons: List<com.yhchat.canary.data.model.MenuButton> = emptyList(),  // 群聊菜单按钮
    val uploadProgress: Float? = null, // 上传进度 (0.0 - 1.0)
    val scrollToMsgId: String? = null,
    /** 分块上传进度；非空表示正在分块发送大文件 */
    val splitUploadProgress: com.yhchat.canary.data.model.SplitUploadProgress? = null
)

private data class ChatPagingRequest(
    val chatId: String,
    val chatType: Int,
    val generation: Long,
    val initialMessages: List<ChatMessage> = emptyList(),
    val fetchLatestWithInitialMessages: Boolean = false
)

@HiltViewModel
class ChatViewModel @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val provider: com.yhchat.canary.messaging.ChatProvider,
    private val messageRepository: MessageRepository,
    private val tokenRepository: TokenRepository,
    private val webSocketManager: WebSocketManager,
    private val groupRepository: GroupRepository,
    private val readPositionStore: ReadPositionStore,
    private val apiService: com.yhchat.canary.data.api.ApiService,
    private val botRepository: com.yhchat.canary.data.repository.BotRepository,
    private val draftStore: com.yhchat.canary.data.local.DraftStore
) : ViewModel() {
    
    private val blocklistRepository = BlocklistRepository(context)
    private val gson = Gson()
    private val llmParamsPrefs = context.getSharedPreferences("bot_llm_params_cache", Context.MODE_PRIVATE)

    private var currentChatId: String = ""
    private var currentChatType: Int = 1
    private var currentUserId: String = ""
    private var chatGeneration: Long = 0L
    private var messageJumpJob: Job? = null
    private var messageJumpTarget: Pair<String, Long>? = null
    private var webSocketCollectorJob: kotlinx.coroutines.Job? = null

    private val tag = "ChatViewModel"
    
    // 常量
    private companion object {
        const val DEFAULT_MSG_COUNT = 20
        const val STREAM_RENDER_INTERVAL_MS = 32L
        const val DEFAULT_LOAD_MEMBERS_COUNT = 100
        const val MEMBERS_PER_PAGE = 50
    }

    suspend fun forwardMessage(
        msgId: String,
        sourceChatType: Int,
        receive: List<MsgForwardReceive>
    ): Result<Boolean> {
        return messageRepository.forwardMessage(
            msgId = msgId,
            sourceChatType = sourceChatType,
            receive = receive
        )
    }

    private var lastTextSendAtMs: Long = 0L
    private val textSendDebounceWindowMs: Long = 800L

    private val _uiState = MutableStateFlow(ChatUiState())
    val uiState: StateFlow<ChatUiState> = _uiState.asStateFlow()

    private val _messages = mutableStateListOf<ChatMessage>()
    val messages: List<ChatMessage> = _messages
    private val pagingChat = MutableStateFlow<ChatPagingRequest?>(null)
    private var pagingRequestGeneration = 0L
    @Volatile private var activeMessagePagingSource: androidx.paging.PagingSource<com.yhchat.canary.data.repository.ChatMessagePageKey, ChatMessage>? = null
    private var latestPagedMessage: ChatMessage? = null
    private var loadedPagedMessagesSnapshot: List<ChatMessage> = emptyList()
    private val _loadedPagedMessages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val loadedPagedMessages: StateFlow<List<ChatMessage>> = _loadedPagedMessages.asStateFlow()
    private val loadedPagedMessageIds = mutableSetOf<String>()
    private val jumpLoadedMessageIds = mutableSetOf<String>()
    val deletedMessageIds: SnapshotStateList<String> = mutableStateListOf()

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val pagedMessages = pagingChat
        .filterNotNull()
        .distinctUntilChanged()
        .flatMapLatest { request ->
            Pager(
                config = PagingConfig(
                    pageSize = DEFAULT_MSG_COUNT,
                    initialLoadSize = DEFAULT_MSG_COUNT,
                    // Paging requires a positive distance when placeholders are disabled.
                    // ChatScreen requests append at 80%; keep edge prefetch minimal.
                    prefetchDistance = 1,
                    enablePlaceholders = false,
                    maxSize = DEFAULT_MSG_COUNT * 5
                ),
                pagingSourceFactory = {
                    val source = if (provider.owns(request.chatId)) {
                        com.yhchat.canary.messaging.ProviderHistorySource(provider, request.chatId, request.chatType)
                    } else ChatMessagePagingSource(
                        messageRepository = messageRepository,
                        chatId = request.chatId,
                        chatType = request.chatType,
                        loadBlockedUserIds = blocklistRepository::getBlockedUserIdsSet,
                        initialMessages = request.initialMessages,
                        fetchLatestWithInitialMessages = request.fetchLatestWithInitialMessages
                    )
                    if (pagingChat.value?.generation == request.generation) activeMessagePagingSource = source
                    source
                }
            ).flow
        }
        .cachedIn(viewModelScope)

    /** Track only the loaded Paging window for message-jump membership checks. */
    fun updateLoadedPagedMessages(messages: List<ChatMessage>, clearIfEmpty: Boolean = false) {
        // A Pager generation switch briefly publishes an empty snapshot. Keep the
        // last real window until the replacement page arrives.
        if (messages.isEmpty()) {
            if (clearIfEmpty) {
                loadedPagedMessagesSnapshot = emptyList()
                _loadedPagedMessages.value = emptyList()
                loadedPagedMessageIds.clear()
                latestPagedMessage = null
            }
            return
        }
        loadedPagedMessagesSnapshot = messages.toList()
        _loadedPagedMessages.value = loadedPagedMessagesSnapshot
        loadedPagedMessageIds.clear()
        loadedPagedMessageIds.addAll(messages.map { it.msgId }.filter { it.isNotBlank() })
        handleAutoCollapseForMessages(messages)
        val latestInSnapshot = messages.maxByOrNull { it.sendTime }
        val previousLatest = latestPagedMessage
        if (latestInSnapshot != null &&
            (previousLatest == null || latestInSnapshot.sendTime > previousLatest.sendTime)
        ) {
            latestPagedMessage = latestInSnapshot
        }
    }

    private fun updateMessageOverlay(message: ChatMessage) {
        val existingIndex = _messages.indexOfFirst { it.msgId == message.msgId }
        if (existingIndex >= 0) {
            _messages[existingIndex] = message
        } else {
            val insertIndex = _messages.indexOfLast { it.sendTime <= message.sendTime } + 1
            _messages.add(insertIndex, message)
        }
    }

    private fun discardJumpLoadedMessages() {
        if (jumpLoadedMessageIds.isEmpty()) return
        val removableIds = jumpLoadedMessageIds.filterNot { it in loadedPagedMessageIds }.toSet()
        if (removableIds.isNotEmpty()) {
            _messages.removeAll { it.msgId in removableIds }
        }
        jumpLoadedMessageIds.clear()
    }

    fun isMessageDeleted(msgId: String): Boolean = msgId in deletedMessageIds

    // 长消息折叠状态
    private val _collapsedMessageIds = mutableStateListOf<String>()
    val collapsedMessageIds: SnapshotStateList<String> = _collapsedMessageIds
    
    fun isMessageCollapsed(msgId: String): Boolean = _collapsedMessageIds.contains(msgId)
    
    fun toggleMessageCollapse(msgId: String) {
        if (_collapsedMessageIds.contains(msgId)) {
            _collapsedMessageIds.remove(msgId)
        } else {
            _collapsedMessageIds.add(msgId)
        }
    }

    private val collapsibleContentTypes = setOf(1, 3, 8)

    private val chatPrefs = context.getSharedPreferences("chat_settings", Context.MODE_PRIVATE)
    private var autoCollapseLongMessages = chatPrefs.getBoolean("auto_collapse_long_messages", true)
    private val chatPrefsListener = SharedPreferences.OnSharedPreferenceChangeListener { prefs, key ->
        if (key == "auto_collapse_long_messages") {
            autoCollapseLongMessages = prefs.getBoolean(key, true)
            if (autoCollapseLongMessages) {
                handleAutoCollapseForMessages(_messages)
            } else {
                _collapsedMessageIds.clear()
            }
        }
    }

    private fun shouldAutoCollapseMessage(message: ChatMessage): Boolean {
        if (!autoCollapseLongMessages) return false
        val text = message.content.text ?: return false
        val collapseThreshold = if (message.contentType == 8) 1500 else 800
        if (text.length < collapseThreshold) return false
        return collapsibleContentTypes.contains(message.contentType)
    }

    private fun handleAutoCollapseForMessages(messages: List<ChatMessage>) {
        if (!autoCollapseLongMessages) return
        for (msg in messages) {
            if (shouldAutoCollapseMessage(msg) && !_collapsedMessageIds.contains(msg.msgId)) {
                _collapsedMessageIds.add(msg.msgId)
            }
        }
    }
    
    // 流式消息缓存：msgId -> 累积的content
    private val streamingMessages = mutableMapOf<String, String>()
    private val streamingMessageSenders = mutableMapOf<String, com.yhchat.canary.data.model.MessageSender>()
    private val streamingMessageContentTypes = mutableMapOf<String, Int>()
    private data class PendingStreamMessage(
        val recvId: String,
        val chatId: String,
        val content: StringBuilder
    )
    private val pendingStreamMessages = linkedMapOf<String, PendingStreamMessage>()
    private var streamRenderJob: Job? = null
    
    // 远程草稿输入（多端同步）
    private val _remoteDraftInput = MutableStateFlow<String?>(null)
    val remoteDraftInput: StateFlow<String?> = _remoteDraftInput.asStateFlow()
    
    // 上次发送草稿的时间戳（用于防止自己的草稿被立即应用回来）
    private var lastDraftSentTime = 0L
    
    init {
        messageRepository.setBotLlmParamsProvider { chatId, chatType ->
            if (chatId == currentChatId && chatType == currentChatType) {
                getBotLlmParamsForSending()
            } else {
                null
            }
        }
        chatPrefs.registerOnSharedPreferenceChangeListener(chatPrefsListener)
        // 监听多端草稿同步
        viewModelScope.launch {
            webSocketManager.getDraftUpdates().collect { draftUpdate ->
                if (!provider.owns(currentChatId)) handleDraftUpdate(draftUpdate)
            }
        }
    }

    /**
     * 处理草稿更新（多端同步）
     */
    private fun handleDraftUpdate(draftUpdate: com.yhchat.canary.data.websocket.DraftUpdate) {
        
        // 如果草稿时间戳距离上次发送草稿时间小于1秒，可能是自己发送的，跳过
        val timeSinceLastSent = System.currentTimeMillis() - lastDraftSentTime
        if (timeSinceLastSent < 1000) {
            return
        }
        
        // 只判断chatId就够了
        if (draftUpdate.chatId == currentChatId) {
            // 当前正在该聊天界面，直接更新输入框
            _remoteDraftInput.value = draftUpdate.input
        } else {
            // 不在该聊天界面，保存草稿到本地
            draftStore.saveDraft(draftUpdate.chatId, currentChatType, draftUpdate.input)
        }
    }
    
    /**
     * 清除远程草稿输入状态
     */
    fun clearRemoteDraftInput() {
        _remoteDraftInput.value = null
    }
    
    /**
     * 初始化聊天
     */
    fun usesProvider(chatId: String) = provider.owns(chatId)
    fun detailAccess(chat: String) = provider.access(chat)
    val providerAccount = provider.account
    private var readSequence = 0L
    private var sendingText: Job? = null
    private val confirmedRecalls = mutableSetOf<String>()

    private fun loadedMessage(id: String) = _messages.firstOrNull { it.msgId == id }
        ?: loadedPagedMessagesSnapshot.firstOrNull { it.msgId == id }

    suspend fun observeProvider(chatId: String, chatType: Int, visibleRows: () -> List<ChatMessage>) {
        val generation = chatGeneration
        provider.updates(chatId).collect {
            if (generation != chatGeneration || currentChatId != chatId) return@collect
            try {
                val page = provider.history(chatId, chatType, null)
                if (generation != chatGeneration) return@collect
                val previous = maxOf(latestPagedMessage?.msgSeq ?: 0L, _messages.maxOfOrNull { it.msgSeq ?: 0L } ?: 0L)
                val latest = page.firstOrNull()?.msgSeq ?: 0L
                if (previous > 0 && latest > previous && page.none { it.msgSeq == previous }) {
                    refreshLatestMessages()
                    return@collect
                }
                for (message in page) {
                    // A refresh started before a successful recall may still contain the original.
                    if (message.msgId in confirmedRecalls && message.msgDeleteTime == null) continue
                    val paged = loadedPagedMessagesSnapshot.firstOrNull { it.msgId == message.msgId }
                    if (paged != message) updateMessageOverlay(message)
                    else _messages.removeAll { it.msgId == message.msgId }
                }
                if (latest > previous) {
                    handleAutoCollapseForMessages(page)
                    _uiState.value = _uiState.value.copy(newMessageReceived = true)
                }
                if (latest > readSequence) {
                    provider.markRead(chatId, latest)
                    if (generation == chatGeneration) readSequence = latest
                }
                if (generation != chatGeneration) return@collect
                val older = visibleRows().mapNotNull { row ->
                    row.msgSeq?.takeIf { row.contentType in setOf(0, 2, 4, 10, 11) && page.none { fresh -> fresh.msgId == row.msgId } }
                }
                if (older.isNotEmpty()) {
                    val refreshed = provider.refreshAttachments(chatId, chatType, older)
                    if (generation != chatGeneration) return@collect
                    for (item in refreshed) {
                        val previousItem = loadedMessage(item.msgId) ?: continue
                        if (previousItem.msgDeleteTime == null && item.msgId !in confirmedRecalls && item != previousItem) {
                            updateMessageOverlay(item)
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (generation == chatGeneration) _uiState.value = _uiState.value.copy(error = e.message)
            }
        }
    }

    fun initChat(chatId: String, chatType: Int, userId: String) {
        chatGeneration += 1
        streamRenderJob?.cancel()
        streamRenderJob = null
        pendingStreamMessages.clear()
        cancelUpload()
        messageJumpJob?.cancel()
        messageJumpJob = null
        messageJumpTarget = null
        _uiState.value = _uiState.value.copy(
            scrollToMsgId = null
        )
        currentChatId = chatId
        currentChatType = chatType
        currentUserId = userId
        streamingMessages.clear()
        streamingMessageSenders.clear()
        streamingMessageContentTypes.clear()
        loadedPagedMessageIds.clear()
        loadedPagedMessagesSnapshot = emptyList()
        _loadedPagedMessages.value = emptyList()
        jumpLoadedMessageIds.clear()
        latestPagedMessage = null
        deletedMessageIds.clear()
        activeMessagePagingSource = null
        pagingChat.value = ChatPagingRequest(chatId, chatType, ++pagingRequestGeneration)
        
        
        // 清空之前的消息
        _messages.clear()
        _collapsedMessageIds.clear()
        
        // 清除远程草稿输入状态（切换聊天时）
        _remoteDraftInput.value = null
        
        webSocketCollectorJob?.cancel()
        readSequence = 0L
        confirmedRecalls.clear()
        sendingText?.cancel()
        sendingText = null
        if (provider.owns(chatId)) {
            _uiState.value = ChatUiState(isConnected = true)
            return
        }
        // 清除该会话的通知历史
        webSocketManager.clearNotificationHistory(chatId, chatType)

        loadBotLlmRefParams(chatId, chatType)
        
        // 如果是群聊，加载群成员信息、机器人列表和菜单按钮
        if (chatType == 2) { // 群聊
            loadGroupInfo(chatId)
            loadGroupBotsAndBoards(chatId)
            loadGroupMenuButtons(chatId)
        } else if (chatType == 3) { // 机器人
            loadBotInfo(chatId)
            loadBotBoard(chatId, 3)
        }
        
        // 开始监听WebSocket消息
        startListeningToWebSocketMessages()
        
        // 消息列表由 Paging 3 首次加载；避免旧的整页请求再并行拉取一遍。
    }

    private fun llmParamsPrefKey(chatId: String, chatType: Int): String = "${chatType}_$chatId"

    private fun loadCachedBotLlmParams(chatId: String, chatType: Int): List<BotLlmParamValue> {
        val key = llmParamsPrefKey(chatId, chatType)
        val raw = llmParamsPrefs.getString(key, null) ?: return emptyList()
        return runCatching {
            val type = object : TypeToken<List<BotLlmParamValue>>() {}.type
            gson.fromJson<List<BotLlmParamValue>>(raw, type).orEmpty()
        }.getOrElse { emptyList() }
    }

    private fun saveCachedBotLlmParams(chatId: String, chatType: Int, values: List<BotLlmParamValue>) {
        val key = llmParamsPrefKey(chatId, chatType)
        llmParamsPrefs.edit().putString(key, gson.toJson(values)).apply()
    }

    private fun parseBotLlmParamValues(botId: String, paramJson: String): List<BotLlmParamValue> {
        if (paramJson.isBlank()) return emptyList()
        return runCatching {
            val mapType = object : TypeToken<List<Map<String, Any?>>>() {}.type
            val rawList = gson.fromJson<List<Map<String, Any?>>>(paramJson, mapType).orEmpty()
            rawList.mapIndexed { index, item ->
                val id = (item["id"] as? String).orEmpty().ifBlank { "param_$index" }
                val name = (item["name"] as? String).orEmpty().ifBlank { id }
                val label = (item["label"] as? String).orEmpty().ifBlank { name }
                val type = (item["type"] as? String).orEmpty().ifBlank { "input" }
                val options = (item["options"] as? String).orEmpty()
                BotLlmParamValue(
                    id = id,
                    name = name,
                    label = label,
                    type = type,
                    options = options,
                    value = null,
                    selectValue = null,
                    botId = botId
                )
            }
        }.getOrElse { emptyList() }
    }

    private fun loadBotLlmRefParams(chatId: String, chatType: Int) {
        viewModelScope.launch {
            botRepository.getBotLlmRefParams(chatId, chatType).fold(
                onSuccess = { list ->
                    if (list.isEmpty()) {
                        _uiState.value = _uiState.value.copy(
                            botLlmRefParams = emptyList(),
                            botLlmParamValues = emptyMap()
                        )
                        return@fold
                    }

                    val cachedByBot = loadCachedBotLlmParams(chatId, chatType).groupBy { it.botId }
                    val merged = list.associate { item ->
                        val parsed = parseBotLlmParamValues(item.botId, item.paramJson)
                        val cachedById = cachedByBot[item.botId].orEmpty().associateBy { it.id }
                        val values = parsed.map { field ->
                            val cached = cachedById[field.id]
                            if (field.type.equals("select", ignoreCase = true)) {
                                field.copy(selectValue = cached?.selectValue)
                            } else {
                                field.copy(value = cached?.value)
                            }
                        }
                        item.botId to values
                    }

                    _uiState.value = _uiState.value.copy(
                        botLlmRefParams = list,
                        botLlmParamValues = merged
                    )
                },
                onFailure = {
                    _uiState.value = _uiState.value.copy(
                        botLlmRefParams = emptyList(),
                        botLlmParamValues = emptyMap()
                    )
                }
            )
        }
    }

    private fun persistCurrentBotLlmParams() {
        if (currentChatId.isBlank()) return
        val flattened = _uiState.value.botLlmParamValues.values.flatten()
        saveCachedBotLlmParams(currentChatId, currentChatType, flattened)
    }

    fun updateBotLlmInputValue(botId: String, paramId: String, value: String) {
        val currentMap = _uiState.value.botLlmParamValues
        val updated = currentMap[botId].orEmpty().map { item ->
            if (item.id == paramId) item.copy(value = value) else item
        }
        _uiState.value = _uiState.value.copy(
            botLlmParamValues = currentMap.toMutableMap().apply { put(botId, updated) }
        )
        persistCurrentBotLlmParams()
    }

    fun updateBotLlmSelectValue(botId: String, paramId: String, value: String) {
        val currentMap = _uiState.value.botLlmParamValues
        val updated = currentMap[botId].orEmpty().map { item ->
            if (item.id == paramId) item.copy(selectValue = value) else item
        }
        _uiState.value = _uiState.value.copy(
            botLlmParamValues = currentMap.toMutableMap().apply { put(botId, updated) }
        )
        persistCurrentBotLlmParams()
    }

    private fun getBotLlmParamsForSending(): String? {
        if (_uiState.value.botLlmRefParams.isEmpty()) return null
        val filled = _uiState.value.botLlmParamValues.values
            .flatten()
            .mapNotNull { item ->
                if (item.type.equals("select", ignoreCase = true)) {
                    item.selectValue?.takeIf { it.isNotBlank() }?.let {
                        item.copy(selectValue = it, value = null)
                    }
                } else {
                    item.value?.takeIf { it.isNotBlank() }?.let {
                        item.copy(value = it, selectValue = null)
                    }
                }
            }
        return if (filled.isEmpty()) null else gson.toJson(filled)
    }

    /**
     * 加载群聊基本信息
     */
    private fun loadGroupInfo(groupId: String) {
        viewModelScope.launch {
            groupRepository.setTokenRepository(tokenRepository)
            
            groupRepository.getGroupInfo(groupId).fold(
                onSuccess = { groupDetail ->
                    _uiState.value = _uiState.value.copy(
                        groupInfo = groupDetail,
                        groupMemberCount = groupDetail.memberCount,
                        groupMembers = emptyMap()
                    )
                },
                onFailure = { error ->
                    Log.e(tag, "❌ Failed to load group info", error)
                    _uiState.value = _uiState.value.copy(error = "加载群信息失败: ${error.message}")
                }
            )
        }
    }

    /**
     * 加载群成员信息（加载群信息和部分成员以显示权限标签）
     */
    private fun loadGroupMembers(groupId: String) {
        viewModelScope.launch {
            groupRepository.setTokenRepository(tokenRepository)
            
            // 加载群信息以获取成员总数
            groupRepository.getGroupInfo(groupId).fold(
                onSuccess = { groupInfo ->
                    
                    // 只加载前100人用于显示权限标签，避免加载所有成员
                    val membersToLoad = minOf(DEFAULT_LOAD_MEMBERS_COUNT, groupInfo.memberCount)
                    val pages = (membersToLoad + MEMBERS_PER_PAGE - 1) / MEMBERS_PER_PAGE  // 向上取整
                    val allMembers = mutableListOf<GroupMemberInfo>()
                    
                    for (page in 1..pages) {
                        groupRepository.getGroupMembers(groupId, page = page, size = MEMBERS_PER_PAGE).fold(
                            onSuccess = { members ->
                                allMembers.addAll(members)
                                Log.d(tag, "Loaded page $page: ${members.size} members, total: ${allMembers.size}")
                            },
                            onFailure = { error ->
                                Log.e(tag, "Failed to load group members page $page", error)
                            }
                        )
                    }
                    
                    // 转换为 Map: userId -> GroupMemberInfo
                    val membersMap: Map<String, GroupMemberInfo> = allMembers.associateBy { it.userId }
                    
                    _uiState.value = _uiState.value.copy(
                        groupMembers = membersMap,
                        groupMemberCount = groupInfo.memberCount
                    )
                    Log.d(tag, "Group members loaded: ${membersMap.size} members (for permission display)")
                },
                onFailure = { error ->
                    Log.e(tag, "Failed to load group info", error)
                }
            )
        }
    }
    
    /**
     * 加载群聊中的机器人列表和他们的看板
     */
    private fun loadGroupBotsAndBoards(chatId: String) {
        viewModelScope.launch {
            groupRepository.getGroupBots(chatId).fold(
                onSuccess = { bots ->
                    _uiState.value = _uiState.value.copy(
                        groupBots = bots,
                        groupBotBoards = emptyMap()
                    )
                    if (bots.isNotEmpty()) {
                        // 只需要调用一次API，获取所有机器人的看板
                        loadGroupBotBoards(chatId)
                    }
                },
                onFailure = { error ->
                    Log.e(tag, "加载群聊机器人列表失败", error)
                }
            )
        }
    }

    /**
     * 加载群聊内所有机器人的看板
     * @param chatId 群聊ID
     */
    private fun loadGroupBotBoards(chatId: String) {
        viewModelScope.launch {
            // 使用chatType=2获取群聊的看板
            botRepository.getBotBoard(chatId, 2).fold(
                onSuccess = { boardResponse ->
                    val boardsDataList = boardResponse.boardList
                    val boardsMap = boardsDataList.associateBy { it.botId }
                    _uiState.value = _uiState.value.copy(groupBotBoards = boardsMap)
                },
                onFailure = { error ->
                    Log.e(tag, "加载群聊机器人看板失败", error)
                }
            )
        }
    }

    /**
     * 刷新机器人看板
     */
    fun refreshBotBoard(chatId: String, chatType: Int) {
        if (chatType == 2) {
            loadGroupBotBoards(chatId)
        } else if (chatType == 3) {
            loadBotBoard(chatId, 3)
        }
    }

    /**
     * 加载群菜单按钮
     */
    fun loadGroupMenuButtons(chatId: String) {
        viewModelScope.launch {
            groupRepository.getGroupMenuButtons(chatId).fold(
                onSuccess = { buttons ->
                    _uiState.value = _uiState.value.copy(menuButtons = buttons)
                },
                onFailure = { error ->
                    Log.e(tag, "加载群聊菜单按钮失败", error)
                }
            )
        }
    }

    /**
     * 点击群菜单按钮
     */
    fun clickMenuButton(button: com.yhchat.canary.data.model.MenuButton) {
        viewModelScope.launch {
            groupRepository.clickMenuButton(
                buttonId = button.id,
                chatId = currentChatId,
                chatType = currentChatType,
                value = button.content
            ).fold(
                onSuccess = {
                    Log.d(tag, "点击菜单按钮成功: ${button.id}")
                },
                onFailure = { error ->
                    Log.e(tag, "点击菜单按钮失败", error)
                }
            )
        }
    }

    /**
     * 开始监听WebSocket消息
     */
    private fun startListeningToWebSocketMessages() {
        webSocketCollectorJob?.cancel()
        webSocketCollectorJob = viewModelScope.launch {
            webSocketManager.getMessageEvents().collect { event ->
                when (event) {
                    is MessageEvent.NewMessage -> {
                        handleNewMessage(event.message)
                    }
                    is MessageEvent.MessageEdited -> {
                        handleEditedMessage(event.message)
                    }
                    is MessageEvent.MessageDeleted -> {
                        handleDeletedMessage(event.msgId)
                    }
                    is MessageEvent.StreamMessage -> {
                        enqueueStreamMessage(event)
                    }
                    else -> {
                        // 忽略其他事件类型
                    }
                }
            }
        }
    }

    /**
     * 处理新消息
     */
    private suspend fun handleNewMessage(message: ChatMessage) {
        val isBlocked = kotlin.runCatching {
            blocklistRepository.isUserBlocked(message.sender.chatId)
        }.getOrElse { false }
        if (isBlocked) {
            return
        }

        flushPendingStreamMessage(message.msgId)
        jumpLoadedMessageIds.remove(message.msgId)
        val normalizedMessage = normalizeMessageOwnership(message)
        val targetChatId = resolveMessageChatId(normalizedMessage)

        if (normalizedMessage.msgId.isNotBlank() &&
            targetChatId == currentChatId &&
            normalizedMessage.sender.chatType == 3
        ) {
            streamingMessages.putIfAbsent(
                normalizedMessage.msgId,
                normalizedMessage.content.text ?: ""
            )
            streamingMessageSenders.putIfAbsent(normalizedMessage.msgId, normalizedMessage.sender)
            streamingMessageContentTypes[normalizedMessage.msgId] = normalizedMessage.contentType
        }
        
        if (targetChatId == currentChatId) {
            // 检查消息是否已存在，避免重复添加
            val existingIndex = _messages.indexOfFirst { it.msgId == normalizedMessage.msgId }
            if (existingIndex == -1) {
                // 按时间排序插入新消息
                val insertIndex = _messages.indexOfLast { it.sendTime <= normalizedMessage.sendTime } + 1
                _messages.add(insertIndex, normalizedMessage)
                
                handleAutoCollapseForMessages(listOf(normalizedMessage))
                
                // 标记收到新消息，触发UI更新
                _uiState.value = _uiState.value.copy(newMessageReceived = true)
                
                // 初始化流式消息缓存（如果是机器人消息，准备接收stream_message）
                if (normalizedMessage.sender.chatType == 3) {
                    streamingMessages[normalizedMessage.msgId] = normalizedMessage.content.text ?: ""
                    streamingMessageSenders[normalizedMessage.msgId] = normalizedMessage.sender
                    streamingMessageContentTypes[normalizedMessage.msgId] = normalizedMessage.contentType
                }
            }
        }
    }

    /**
     * 处理撤回消息
     */
    private fun handleRecalledMessage(msgId: String) {
        val existingIndex = _messages.indexOfFirst { it.msgId == msgId }
        if (existingIndex != -1) {
            val message = _messages[existingIndex]
            _messages[existingIndex] = message.copy(msgDeleteTime = System.currentTimeMillis())
        }
        streamingMessages.remove(msgId)
        streamingMessageSenders.remove(msgId)
        streamingMessageContentTypes.remove(msgId)
    }

    /**
     * 重置新消息标记
     */
    fun resetNewMessageFlag() {
        _uiState.value = _uiState.value.copy(newMessageReceived = false)
    }

    /**
     * 获取消息编辑历史
     */
    suspend fun getMessageEditHistory(msgId: String): Result<List<com.yhchat.canary.data.model.MessageEditRecord>> {
        return messageRepository.getMessageEditHistory(msgId)
    }

    /**
     * 添加表情到个人收藏
     */
    fun addExpressionToFavorites(expressionId: String) {
        viewModelScope.launch {
            try {
                val result = messageRepository.addExpressionToFavorites(expressionId)
                result.fold(
                    onSuccess = {
                        Log.d(tag, "添加表情成功: $expressionId")
                    },
                    onFailure = { error ->
                        Log.e(tag, "添加表情失败: ${error.message}")
                        _uiState.value = _uiState.value.copy(error = "添加表情失败: ${error.message}")
                    }
                )
            } catch (e: Exception) {
                Log.e(tag, "添加表情异常", e)
                _uiState.value = _uiState.value.copy(error = "添加表情异常: ${e.message}")
            }
        }
    }

    /**
     * 获取用户Token（辅助方法）
     */
    private suspend fun getUserToken(): String? {
        val token = tokenRepository.getTokenSync()
        currentCoroutineContext().ensureActive()
        if (token.isNullOrEmpty()) {
            Log.e(tag, "Token为空")
            _uiState.value = _uiState.value.copy(error = "未登录")
        }
        return token
    }

    /**
     * 获取七牛上传Token的通用方法
     */
    private suspend fun getQiniuUploadToken(
        tokenType: String,
        getTokenApi: suspend (String) -> retrofit2.Response<com.yhchat.canary.data.api.QiniuTokenResponse>
    ): String? {
        val userToken = getUserToken() ?: return null

        val tokenResponse = getTokenApi(userToken)
        currentCoroutineContext().ensureActive()

        if (!tokenResponse.isSuccessful || tokenResponse.body()?.code != 1) {
            Log.e(tag, "获取${tokenType}上传token失败: ${tokenResponse.code()}")
            _uiState.value = _uiState.value.copy(error = "获取${tokenType}上传token失败")
            return null
        }

        val uploadToken = tokenResponse.body()?.data?.token
        if (uploadToken.isNullOrEmpty()) {
            Log.e(tag, "${tokenType}上传token为空")
            _uiState.value = _uiState.value.copy(error = "获取${tokenType}上传token失败")
            return null
        }

        return uploadToken
    }

    private var uploadJob: Job? = null

    private class AttachmentUpload(val chatId: String, val chatType: Int) {
        val progress = Channel<Pair<Float, SplitUploadProgress?>>(Channel.CONFLATED)

        fun report(fraction: Float, split: SplitUploadProgress? = null) {
            progress.trySend(fraction to split)
        }
    }

    private fun startAttachmentUpload(
        failureMessage: String,
        block: suspend (AttachmentUpload) -> Unit
    ): Job {
        val attachment = AttachmentUpload(currentChatId, currentChatType)
        uploadJob?.cancel()
        return viewModelScope.launch(start = CoroutineStart.LAZY) {
            val owner = coroutineContext[Job]
            if (uploadJob !== owner) return@launch
            val progressCollector = launch {
                for ((fraction, split) in attachment.progress) {
                    if (uploadJob === owner) {
                        _uiState.value = _uiState.value.copy(uploadProgress = fraction, splitUploadProgress = split)
                    }
                }
            }
            try {
                check(attachment.chatId.isNotBlank()) { "聊天未初始化" }
                _uiState.value = _uiState.value.copy(uploadProgress = 0f, splitUploadProgress = null)
                block(attachment)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                if (isActive && uploadJob === owner) {
                    Log.e(tag, failureMessage, e)
                    _uiState.value = _uiState.value.copy(error = "$failureMessage: ${e.message}")
                }
            } finally {
                attachment.progress.cancel()
                progressCollector.cancel()
                if (uploadJob === owner) {
                    uploadJob = null
                    _uiState.value = _uiState.value.copy(uploadProgress = null, splitUploadProgress = null)
                }
            }
        }.also {
            uploadJob = it
            it.start()
        }
    }

    private suspend fun AttachmentUpload.sendViaProvider(uri: android.net.Uri, kind: AttachmentKind) {
        provider.sendAttachment(chatId, uri, kind) { report(it) }
        currentCoroutineContext().ensureActive()
        if (currentChatId == chatId) requestPostSendRefresh()
    }

    fun sendVoiceAttachment(chat: String, uri: android.net.Uri) {
        if (chat != currentChatId || !provider.owns(chat)) return
        startAttachmentUpload("发送语音失败") { attachment ->
            attachment.sendViaProvider(uri, AttachmentKind.VOICE)
        }
    }

    private suspend fun sendUploadedAttachment(attachment: AttachmentUpload, payload: SendMessagePayload) {
        currentCoroutineContext().ensureActive()
        val result = messageRepository.sendMessage(
            chatId = attachment.chatId,
            chatType = attachment.chatType,
            payload = payload
        )
        currentCoroutineContext().ensureActive()
        check(result.getOrThrow()) { "服务器未确认发送" }
        requestPostSendRefresh()
    }

    fun cancelUpload() {
        val previous = uploadJob ?: return
        uploadJob = null
        previous.cancel()
        _uiState.value = _uiState.value.copy(uploadProgress = null, splitUploadProgress = null)
    }

    /**
     * 上传并发送图片
     */
    fun uploadAndSendImage(
        context: android.content.Context,
        imageUri: android.net.Uri,
        quoteMsgId: String? = null,
        quoteMsgText: String? = null,
        quoteImageUrl: String? = null,
        quoteImageName: String? = null,
        quoteVideoUrl: String? = null,
        quoteVideoTime: Long? = null
    ): Job {
        return startAttachmentUpload("发送图片失败") { attachment ->
            if (provider.owns(attachment.chatId)) {
                attachment.sendViaProvider(imageUri, AttachmentKind.IMAGE)
                return@startAttachmentUpload
            }
            val uploadToken = getQiniuUploadToken("图片") {
                apiService.getQiniuImageToken(it)
            } ?: return@startAttachmentUpload

            val uploadResult = com.yhchat.canary.utils.ImageUploadUtil.uploadImage(
                context = context,
                imageUri = imageUri,
                uploadToken = uploadToken,
                onProgress = { attachment.report(it) }
            )
            currentCoroutineContext().ensureActive()
            val uploadResponse = uploadResult.getOrThrow()

            val width = uploadResponse.avinfo?.video?.width ?: 1080
            val height = uploadResponse.avinfo?.video?.height ?: 1920
            val imageSuffix = uploadResponse.key.substringAfterLast('.', "jpg").lowercase()
            val imageMime = when (imageSuffix) {
                "png" -> "image/png"
                "gif" -> "image/gif"
                "webp" -> "image/webp"
                else -> "image/jpeg"
            }

            sendUploadedAttachment(
                attachment = attachment,
                payload = SendMessagePayload(
                    contentType = 2,
                    imageKey = uploadResponse.key,
                    fileSize = uploadResponse.fsize,
                    quoteMsgId = quoteMsgId,
                    quoteMsgText = quoteMsgText,
                    quoteImageUrl = quoteImageUrl,
                    quoteImageName = quoteImageName,
                    quoteVideoUrl = quoteVideoUrl,
                    quoteVideoTime = quoteVideoTime,
                    media = SendMessageMedia(
                        fileKey = uploadResponse.key,
                        fileType = imageMime,
                        fileSize = uploadResponse.fsize,
                        fileSuffix = imageSuffix,
                        imageWidth = width.toLong(),
                        imageHeight = height.toLong()
                    )
                )
            )
        }
    }

    /**
     * 上传并发送视频
     */
    fun uploadAndSendVideo(
        context: android.content.Context,
        videoUri: android.net.Uri,
        quoteMsgId: String? = null,
        quoteMsgText: String? = null,
        quoteImageUrl: String? = null,
        quoteImageName: String? = null,
        quoteVideoUrl: String? = null,
        quoteVideoTime: Long? = null
    ) {
        startAttachmentUpload("发送视频失败") { attachment ->
            if (provider.owns(attachment.chatId)) {
                attachment.sendViaProvider(videoUri, AttachmentKind.VIDEO)
                return@startAttachmentUpload
            }
            val uploadToken = getQiniuUploadToken("视频") {
                apiService.getQiniuVideoToken(it)
            } ?: return@startAttachmentUpload

            val uploadResult = com.yhchat.canary.utils.VideoUploadUtil.uploadVideo(
                context = context,
                videoUri = videoUri,
                uploadToken = uploadToken,
                onProgress = { attachment.report(it) }
            )
            currentCoroutineContext().ensureActive()
            val uploadResponse = uploadResult.getOrThrow()

            val videoSuffix = uploadResponse.key.substringAfterLast('.', "mp4").lowercase()

            sendUploadedAttachment(
                attachment = attachment,
                payload = SendMessagePayload(
                    contentType = 10,
                    videoKey = uploadResponse.key,
                    quoteMsgId = quoteMsgId,
                    quoteMsgText = quoteMsgText,
                    quoteImageUrl = quoteImageUrl,
                    quoteImageName = quoteImageName,
                    quoteVideoUrl = quoteVideoUrl,
                    quoteVideoTime = quoteVideoTime,
                    media = SendMessageMedia(
                        fileKey = uploadResponse.key,
                        fileType = "video/mp4",
                        fileHash = uploadResponse.hash,
                        fileSize = uploadResponse.fsize,
                        fileSuffix = videoSuffix
                    )
                )
            )
        }
    }

    /**
     * 上传并发送文件
     */
    fun uploadAndSendFile(
        context: android.content.Context,
        fileUri: android.net.Uri,
        quoteMsgId: String? = null,
        quoteMsgText: String? = null,
        quoteImageUrl: String? = null,
        quoteImageName: String? = null,
        quoteVideoUrl: String? = null,
        quoteVideoTime: Long? = null
    ) {
        startAttachmentUpload("发送文件失败") { attachment ->
            if (provider.owns(attachment.chatId)) {
                attachment.sendViaProvider(fileUri, AttachmentKind.FILE)
                return@startAttachmentUpload
            }
            // ---- 非 VIP 分块上传 ----
            // 开关打开且文件超过阈值时，走「切块 → 逐块上传 → 生成 .splitfiles」这条路，
            // 最终把清单本身当作一个小文件发出去。
            val splitEnabled = com.yhchat.canary.ui.settings.isSplitUploadEnabled(context)
            val sourceSize = queryFileSize(context, fileUri)
            if (splitEnabled && sourceSize >
                com.yhchat.canary.utils.splitfile.SplitFileSettings.SPLIT_THRESHOLD_BYTES
            ) {
                uploadSplitFile(
                    attachment = attachment,
                    context = context,
                    fileUri = fileUri,
                    quoteMsgId = quoteMsgId,
                    quoteMsgText = quoteMsgText,
                    quoteImageUrl = quoteImageUrl,
                    quoteImageName = quoteImageName,
                    quoteVideoUrl = quoteVideoUrl,
                    quoteVideoTime = quoteVideoTime
                )
                return@startAttachmentUpload
            }

            val uploadToken = getQiniuUploadToken("文件") {
                apiService.getQiniuFileToken(it)
            } ?: return@startAttachmentUpload

            val uploadResult = com.yhchat.canary.utils.FileUploadUtil.uploadFile(
                context = context,
                fileUri = fileUri,
                uploadToken = uploadToken,
                onProgress = { attachment.report(it) }
            )
            currentCoroutineContext().ensureActive()
            val uploadResponse = uploadResult.getOrThrow()

            val fileName = getFileNameFromUri(context, fileUri) ?: "未知文件"

            val fileKey = uploadResponse.key

            sendUploadedAttachment(
                attachment = attachment,
                payload = SendMessagePayload(
                    contentType = 4,
                    fileName = fileName,
                    fileKey = fileKey,
                    fileSize = uploadResponse.fsize,
                    quoteMsgId = quoteMsgId,
                    quoteMsgText = quoteMsgText,
                    quoteImageUrl = quoteImageUrl,
                    quoteImageName = quoteImageName,
                    quoteVideoUrl = quoteVideoUrl,
                    quoteVideoTime = quoteVideoTime
                )
            )
        }
    }

    /** 查询 content:// 或 file:// 的文件大小 */
    private fun queryFileSize(context: android.content.Context, uri: android.net.Uri): Long {
        return runCatching {
            context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length }
                ?: runCatching {
                    context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                        val idx = cursor.getColumnIndex(android.provider.OpenableColumns.SIZE)
                        if (cursor.moveToFirst() && idx >= 0) cursor.getLong(idx) else -1L
                    }
                }.getOrNull()
                ?: -1L
        }.getOrDefault(-1L)
    }

    /**
     * 分块上传：切块 → 逐块传七牛 → 生成 .splitfiles → 把清单当小文件发出去。
     *
     * 复用的还是 [uploadAndSendFile] 那条发送链路，只是把「上传的对象」
     * 从原文件换成了清单文件。
     */
    private suspend fun uploadSplitFile(
        attachment: AttachmentUpload,
        context: android.content.Context,
        fileUri: android.net.Uri,
        quoteMsgId: String?,
        quoteMsgText: String?,
        quoteImageUrl: String?,
        quoteImageName: String?,
        quoteVideoUrl: String?,
        quoteVideoTime: Long?
    ) {
        attachment.report(0f, SplitUploadProgress())
        val uploadToken = getQiniuUploadToken("文件") {
            apiService.getQiniuFileToken(it)
        } ?: return
        val originalName = getFileNameFromUri(context, fileUri) ?: "未知文件"
        val chunkSize = com.yhchat.canary.utils.splitfile.SplitFileSettings.chunkSizeBytes(context)
        if (com.yhchat.canary.utils.splitfile.SplitFileSettings.uploadProtocol(context) ==
            com.yhchat.canary.utils.splitfile.SplitFileSettings.RICKKOBE
        ) {
            com.yhchat.canary.utils.splitfile.RickkobeSplitUploader.upload(
                context, fileUri, originalName, uploadToken, chunkSize,
                messageRepository, attachment.chatId, attachment.chatType
            ) { progress -> attachment.report(progress.fraction, progress) }
            currentCoroutineContext().ensureActive()
            requestPostSendRefresh()
            return
        }

        // 由发送任务持有临时目录；切换会话时，IO 尚未交回清单也能清理。
        val manifestDir = File(context.cacheDir, "split_manifest_${java.util.UUID.randomUUID()}")
        check(manifestDir.mkdir()) { "无法创建分块清单缓存" }
        try {
            val manifestFile = com.yhchat.canary.utils.splitfile.SplitFileUploader.splitAndUpload(
                context = context,
                fileUri = fileUri,
                uploadToken = uploadToken,
                manifestDirectory = manifestDir,
                chunkSize = chunkSize,
                originalName = originalName,
                onProgress = { progress -> attachment.report(progress.fraction, progress) }
            ).getOrThrow()
            currentCoroutineContext().ensureActive()
            val manifestUpload = com.yhchat.canary.utils.FileUploadUtil.uploadFile(
                context = context,
                fileUri = android.net.Uri.fromFile(manifestFile),
                uploadToken = uploadToken
            ).getOrThrow()
            sendUploadedAttachment(
                attachment = attachment,
                payload = SendMessagePayload(
                    contentType = 4,
                    fileName = manifestFile.name,
                    fileKey = manifestUpload.key,
                    fileSize = manifestUpload.fsize,
                    quoteMsgId = quoteMsgId,
                    quoteMsgText = quoteMsgText,
                    quoteImageUrl = quoteImageUrl,
                    quoteImageName = quoteImageName,
                    quoteVideoUrl = quoteVideoUrl,
                    quoteVideoTime = quoteVideoTime
                )
            )
        } finally {
            runCatching { manifestDir.deleteRecursively() }
        }
    }

    /**
     * 上传并发送音频（用于TTS合成的音频）
     */
    fun uploadAndSendAudio(
        context: android.content.Context,
        audioUri: android.net.Uri,
        quoteMsgId: String? = null,
        quoteMsgText: String? = null,
        quoteImageUrl: String? = null,
        quoteImageName: String? = null,
        quoteVideoUrl: String? = null,
        quoteVideoTime: Long? = null
    ) {
        startAttachmentUpload("发送音频失败") { attachment ->
            if (provider.owns(attachment.chatId)) {
                attachment.sendViaProvider(audioUri, AttachmentKind.VOICE)
                return@startAttachmentUpload
            }
            val uploadToken = getQiniuUploadToken("音频") {
                apiService.getQiniuAudioToken(it)
            } ?: return@startAttachmentUpload
            val audioFile = getFileFromUri(context, audioUri) ?: error("无法读取音频文件")
            try {
                val accessKey = uploadToken.substringBefore(':').takeIf { it.isNotEmpty() }
                    ?: error("上传凭证格式错误")
                val uploadDomain = com.yhchat.canary.utils.AudioUtils.getQiniuUploadDomain(accessKey)
                    ?: error("获取上传域名失败")
                currentCoroutineContext().ensureActive()
                val uploadResponse = com.yhchat.canary.utils.AudioUtils.uploadAudioToQiniu(
                    file = audioFile,
                    token = uploadToken,
                    uploadUrl = uploadDomain,
                    onProgress = { attachment.report(it) }
                ) ?: error("音频上传失败")
                currentCoroutineContext().ensureActive()
                val duration = com.yhchat.canary.utils.AudioUtils.getAudioDuration(audioFile)
                val audioSuffix = uploadResponse.key.substringAfterLast('.', "m4a").lowercase()
                sendUploadedAttachment(
                    attachment = attachment,
                    payload = SendMessagePayload(
                        contentType = 11,
                        audioKey = uploadResponse.key,
                        audioTime = duration,
                        fileSize = uploadResponse.fsize,
                        quoteMsgId = quoteMsgId,
                        quoteMsgText = quoteMsgText,
                        quoteImageUrl = quoteImageUrl,
                        quoteImageName = quoteImageName,
                        quoteVideoUrl = quoteVideoUrl,
                        quoteVideoTime = quoteVideoTime,
                        media = SendMessageMedia(
                            fileKey = uploadResponse.key,
                            fileType = "audio/m4a",
                            fileHash = uploadResponse.hash,
                            fileSize = uploadResponse.fsize,
                            fileSuffix = audioSuffix
                        )
                    )
                )
            } finally {
                audioFile.delete()
            }
        }
    }

    /**
     * 从URI获取文件（复制到临时目录）
     */
    private fun getFileFromUri(context: android.content.Context, uri: android.net.Uri): File? {
        return try {
            val inputStream = context.contentResolver.openInputStream(uri) ?: return null
            val tempFile = java.io.File(context.cacheDir, "temp_audio_${System.currentTimeMillis()}.wav")

            inputStream.use { input ->
                tempFile.outputStream().use { output ->
                    input.copyTo(output)
                }
            }

            if (tempFile.exists() && tempFile.length() > 0) {
                tempFile
            } else {
                null
            }
        } catch (e: Exception) {
            null
        }
    }

    /**
     * 从URI获取文件名
     */
    private fun getFileNameFromUri(context: android.content.Context, uri: android.net.Uri): String? {
        var fileName: String? = null

        try {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIndex = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                    if (nameIndex >= 0) {
                        fileName = cursor.getString(nameIndex)
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(tag, "无法从ContentResolver获取文件名", e)
        }

        if (fileName == null) {
            uri.lastPathSegment?.let { segment ->
                fileName = if (segment.contains('/')) {
                    segment.substringAfterLast('/')
                } else if (segment.contains(':')) {
                    segment.substringAfterLast(':')
                } else {
                    segment
                }
            }
        }

        if (fileName.isNullOrBlank()) {
            fileName = "file_${System.currentTimeMillis()}"
        }

        return fileName
    }

    /**
     * 处理编辑的消息
     */
    private fun handleEditedMessage(message: ChatMessage) {
        discardPendingStreamMessage(message.msgId)
        val normalizedMessage = normalizeMessageOwnership(message)
        val existingIndex = _messages.indexOfFirst { it.msgId == normalizedMessage.msgId }
        if (existingIndex != -1) {
            val existingMessage = _messages[existingIndex]
            val mergedMessage = existingMessage.mergeEditedMessage(normalizedMessage)
            _messages[existingIndex] = mergedMessage
            streamingMessages.remove(normalizedMessage.msgId)
            streamingMessageSenders.remove(normalizedMessage.msgId)
            streamingMessageContentTypes.remove(normalizedMessage.msgId)
            refreshEditedMessageFromApi(
                patchMessage = normalizedMessage,
                fallbackMessage = mergedMessage
            )
            return
        }

        val targetChatId = resolveMessageChatId(normalizedMessage)
        if (targetChatId == currentChatId) {
            refreshEditedMessageFromApi(
                patchMessage = normalizedMessage,
                fallbackMessage = normalizedMessage
            )
        }
    }
    
    /**
     * 处理删除的消息
     */
    private fun handleDeletedMessage(messageId: String) {
        discardPendingStreamMessage(messageId)
        deletedMessageIds.add(messageId)
        loadedPagedMessageIds.remove(messageId)
        jumpLoadedMessageIds.remove(messageId)
        val existingIndex = _messages.indexOfFirst { it.msgId == messageId }
        if (existingIndex != -1) {
            _messages.removeAt(existingIndex)
        }
        streamingMessages.remove(messageId)
        streamingMessageSenders.remove(messageId)
        streamingMessageContentTypes.remove(messageId)
    }
    
    /**
     * 暂存短时间内到达的流式分片，合并后再更新快照列表，避免每个 WS 分片都重绘消息项。
     */
    private fun enqueueStreamMessage(event: MessageEvent.StreamMessage) {
        if (event.chatId != currentChatId) return

        val pending = pendingStreamMessages[event.msgId]
        if (pending != null && (pending.chatId != event.chatId || pending.recvId != event.recvId)) {
            flushPendingStreamMessage(event.msgId)
        }

        val target = pendingStreamMessages.getOrPut(event.msgId) {
            PendingStreamMessage(event.recvId, event.chatId, StringBuilder())
        }
        target.content.append(event.content)

        if (streamRenderJob?.isActive != true) {
            streamRenderJob = viewModelScope.launch {
                delay(STREAM_RENDER_INTERVAL_MS)
                flushPendingStreamMessages()
                streamRenderJob = null
            }
        }
    }

    private fun flushPendingStreamMessages() {
        if (pendingStreamMessages.isEmpty()) return
        val pending = pendingStreamMessages.toList()
        pendingStreamMessages.clear()
        for ((msgId, stream) in pending) {
            handleStreamMessage(
                MessageEvent.StreamMessage(
                    msgId = msgId,
                    recvId = stream.recvId,
                    chatId = stream.chatId,
                    content = stream.content.toString()
                )
            )
        }
    }

    private fun flushPendingStreamMessage(msgId: String) {
        val stream = pendingStreamMessages.remove(msgId) ?: return
        handleStreamMessage(
            MessageEvent.StreamMessage(
                msgId = msgId,
                recvId = stream.recvId,
                chatId = stream.chatId,
                content = stream.content.toString()
            )
        )
        if (pendingStreamMessages.isEmpty()) {
            streamRenderJob?.cancel()
            streamRenderJob = null
        }
    }

    private fun discardPendingStreamMessage(msgId: String) {
        pendingStreamMessages.remove(msgId)
        if (pendingStreamMessages.isEmpty()) {
            streamRenderJob?.cancel()
            streamRenderJob = null
        }
    }

    /**
     * 处理已合并的流式消息内容并更新当前消息项。
     */
    private fun handleStreamMessage(event: MessageEvent.StreamMessage) {
        // 判断消息是否属于当前聊天
        if (event.chatId != currentChatId) {
            return
        }
        jumpLoadedMessageIds.remove(event.msgId)
        
        
        // 查找是否已有此消息
        val existingIndex = _messages.indexOfFirst { it.msgId == event.msgId }
        
        val senderOverride = streamingMessageSenders[event.msgId]
        val cachedContentType = streamingMessageContentTypes[event.msgId]

        if (existingIndex == -1) {
            // 消息不存在，先创建基础消息（push_message的作用）
            val latestKnownSender = _messages.asReversed().firstOrNull {
                it.sender.chatType == 3 && it.chatId == event.chatId
            }?.sender

            val baseSender = if (currentChatType == 3) {
                // 机器人私聊的流式消息，sender 必须固定为 botId，不能用 recvId 兜底。
                senderOverride
                    ?: latestKnownSender
                    ?: buildDefaultBotSender(event.chatId, event.recvId)
            } else {
                senderOverride
                    ?: latestKnownSender
                    ?: resolveGroupBotSender(event.recvId)
                    ?: buildDefaultBotSender(event.chatId, event.recvId)
            }

            val initialContent = buildString {
                val cached = streamingMessages[event.msgId].orEmpty()
                if (cached.isNotEmpty()) append(cached)
                append(event.content)
            }

            val baseMessage = ChatMessage(
                msgId = event.msgId,
                sender = baseSender,
                direction = "left",
                contentType = cachedContentType ?: 1,
                content = com.yhchat.canary.data.model.MessageContent(
                    text = initialContent
                ),
                sendTime = System.currentTimeMillis(),
                cmd = null,
                msgDeleteTime = null,
                quoteMsgId = null,
                msgSeq = null,
                editTime = null,
                chatId = event.chatId,
                chatType = 3,
                recvId = event.recvId
            )
            
            val insertIndex = _messages.indexOfLast { it.sendTime <= baseMessage.sendTime } + 1
            _messages.add(insertIndex, baseMessage)
            streamingMessages[event.msgId] = initialContent
            streamingMessageSenders[event.msgId] = baseSender
            streamingMessageContentTypes.putIfAbsent(event.msgId, baseMessage.contentType)
        } else {
            // 消息已存在，追加内容
            val existingMessage = _messages[existingIndex]
            val baseContent = streamingMessages[event.msgId] ?: existingMessage.content.text.orEmpty()
            val accumulatedContent = baseContent + event.content
            streamingMessages[event.msgId] = accumulatedContent
            val resolvedSender = if (currentChatType == 3) {
                senderOverride
                    ?: existingMessage.sender.takeIf { it.chatType == 3 && it.chatId == event.chatId }
                    ?: buildDefaultBotSender(event.chatId, event.recvId)
            } else {
                senderOverride
                    ?: existingMessage.sender.takeIf { it.chatType == 3 && it.chatId == event.chatId }
                    ?: resolveGroupBotSender(event.recvId)
                    ?: buildDefaultBotSender(event.chatId, event.recvId)
            }
            streamingMessageSenders.putIfAbsent(event.msgId, resolvedSender)

            val resolvedContentType = when {
                existingMessage.contentType == 14 -> 14
                cachedContentType == 14 -> 14
                else -> existingMessage.contentType.takeIf { it != 1 } ?: (cachedContentType ?: existingMessage.contentType)
            }

            val updatedMessage = existingMessage.copy(
                sender = if (existingMessage.sender.chatType == 3 && existingMessage.sender.chatId != event.chatId) {
                    resolvedSender
                } else {
                    existingMessage.sender
                },
                contentType = resolvedContentType,
                content = existingMessage.content.copy(text = accumulatedContent)
            )
            _messages[existingIndex] = updatedMessage
            streamingMessageContentTypes[event.msgId] = updatedMessage.contentType
        }
    }

    private fun resolveGroupBotSender(botId: String?): com.yhchat.canary.data.model.MessageSender? {
        if (botId.isNullOrBlank()) return null
        val bot = uiState.value.groupBots.firstOrNull { it.botId == botId }
        return bot?.let {
            com.yhchat.canary.data.model.MessageSender(
                chatId = it.botId,
                chatType = 3,
                name = it.name.ifBlank { "机器人" },
                avatarUrl = it.avatarUrl,
                tagOld = emptyList(),
                tag = emptyList()
            )
        }
    }

    private fun buildDefaultBotSender(chatId: String, recvId: String?): com.yhchat.canary.data.model.MessageSender {
        val botInfo = uiState.value.botInfo?.data
        val resolvedName = botInfo?.name?.takeIf { it.isNotBlank() } ?: "机器人"
        val resolvedAvatar = botInfo?.avatarUrl.orEmpty()
        // 机器人会话里，发送者始终应是 botId 本身；recvId 只是消息接收者，不能拿来当 sender。
        val resolvedChatId = chatId.takeIf { it.isNotBlank() } ?: recvId.orEmpty()
        return com.yhchat.canary.data.model.MessageSender(
            chatId = resolvedChatId,
            chatType = 3,
            name = resolvedName,
            avatarUrl = resolvedAvatar,
            tagOld = emptyList(),
            tag = emptyList()
        )
    }

    /**
     * 通过消息ID加载消息（用于跳转到引用消息或搜索结果定位）
     * 使用 list-message-by-mid-seq API 精确定位并加载消息
     * @param quoteMsgId 目标消息ID
     * @param targetMsgSeq 消息序列号，未指定或点击引用消息时默认为 64 位无符号整数（uint64）的最大值 (-1L / 0xFFFFFFFFFFFFFFFFL)
     */
    fun loadMessageByIdAndScroll(quoteMsgId: String, targetMsgSeq: Long? = null) {
        if (currentChatId.isEmpty()) {
            Log.w(tag, "⚠️ 聊天未初始化，无法加载消息")
            return
        }

        val requestChatId = currentChatId
        val requestChatType = currentChatType
        val requestGeneration = chatGeneration
        val target = quoteMsgId to (targetMsgSeq ?: -1L)
        if (_messages.any { it.msgId == quoteMsgId } || quoteMsgId in loadedPagedMessageIds) {
            messageJumpJob?.cancel()
            _uiState.value = _uiState.value.copy(scrollToMsgId = quoteMsgId)
            return
        }
        if (messageJumpTarget == target && messageJumpJob?.isActive == true) return
        discardJumpLoadedMessages()
        messageJumpJob?.cancel()
        messageJumpTarget = target
        _uiState.value = _uiState.value.copy(scrollToMsgId = null)

        messageJumpJob = viewModelScope.launch {
            try {
                if (provider.owns(requestChatId)) {
                    val source = provider.findMessage(requestChatId, requestChatType, quoteMsgId)
                    if (chatGeneration != requestGeneration) return@launch
                    if (source == null || source.msgDeleteTime != null || quoteMsgId in confirmedRecalls) {
                        _uiState.value = _uiState.value.copy(error = "原消息已撤回或不可用")
                        return@launch
                    }
                    updateMessageOverlay(source)
                    jumpLoadedMessageIds.add(quoteMsgId)
                    _uiState.value = _uiState.value.copy(scrollToMsgId = quoteMsgId)
                    return@launch
                }
                val minExistingSendTime = _messages.minOfOrNull { it.sendTime }
                val timeGapThresholdMs = 4 * 60 * 60 * 1000L
                val accumulatedMessages = linkedMapOf<String, ChatMessage>()
                val requestedMsgIds = mutableSetOf<String>()
                val blockedUserIds = blocklistRepository.getBlockedUserIdsSet()
                coroutineContext.ensureActive()
                if (chatGeneration != requestGeneration) return@launch

                var nextQueryMsgId = quoteMsgId
                var nextQueryMsgSeq = target.second
                var previousPageNewestTime: Long? = null
                for (iteration in 1..10) {
                    if (!requestedMsgIds.add(nextQueryMsgId)) break
                    val result = messageRepository.getMessagesByMsgId(
                        chatId = requestChatId,
                        chatType = requestChatType,
                        msgId = nextQueryMsgId,
                        msgCount = 30,
                        msgSeq = nextQueryMsgSeq
                    )
                    coroutineContext.ensureActive()
                    if (chatGeneration != requestGeneration) return@launch

                    val fetchedList = result.getOrNull() ?: break
                    val pageNewest = fetchedList.maxByOrNull { it.sendTime } ?: break
                    for (message in fetchedList) {
                        val senderId = message.sender.chatId
                        if ((senderId.isBlank() || senderId !in blockedUserIds) &&
                            message.msgId !in accumulatedMessages
                        ) {
                            accumulatedMessages[message.msgId] = message
                        }
                    }

                    // 按原始页推进，屏蔽消息只影响显示。
                    if (minExistingSendTime == null ||
                        minExistingSendTime - pageNewest.sendTime <= timeGapThresholdMs ||
                        previousPageNewestTime?.let { pageNewest.sendTime < it } == true ||
                        pageNewest.msgId.isBlank()
                    ) break
                    previousPageNewestTime = pageNewest.sendTime
                    nextQueryMsgId = pageNewest.msgId
                    nextQueryMsgSeq = pageNewest.msgSeq?.takeIf { it > 0L } ?: -1L
                }

                if (accumulatedMessages.isNotEmpty()) {
                    // Keep the visible window and the fetched jump context in the
                    // new Paging generation. The source can then append older pages
                    // from the oldest seeded message instead of remaining anchored
                    // at the latest page's cursor.
                    val pagingSeed = (loadedPagedMessagesSnapshot + accumulatedMessages.values)
                        .distinctBy { it.msgId }
                        .sortedWith(compareByDescending<ChatMessage> { it.sendTime }.thenByDescending { it.msgId })
                    val existingOverlayIds = _messages.mapTo(mutableSetOf()) { it.msgId }
                    val combinedMessages = (_messages + accumulatedMessages.values)
                        .distinctBy { it.msgId }
                        .sortedBy { it.sendTime }
                    _messages.clear()
                    _messages.addAll(combinedMessages)
                    jumpLoadedMessageIds.addAll(
                        accumulatedMessages.keys.filter {
                            it !in existingOverlayIds && it !in loadedPagedMessageIds
                        }
                    )
                    handleAutoCollapseForMessages(accumulatedMessages.values.toList())
                    activeMessagePagingSource = null
                    pagingChat.value = ChatPagingRequest(
                        chatId = requestChatId,
                        chatType = requestChatType,
                        generation = ++pagingRequestGeneration,
                        initialMessages = pagingSeed,
                        fetchLatestWithInitialMessages = loadedPagedMessagesSnapshot.isEmpty()
                    )
                }
                _uiState.value = _uiState.value.copy(scrollToMsgId = quoteMsgId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                if (chatGeneration == requestGeneration && isActive) {
                    Log.e(tag, "❌ 加载消息异常 msgId: $quoteMsgId", e)
                    _uiState.value = _uiState.value.copy(error = "加载引用消息异常")
                }
            }
        }
    }
    
    fun clearScrollToMsgId() {
        _uiState.value = _uiState.value.copy(scrollToMsgId = null)
    }
    /**
     * 保存草稿
     */
    fun saveDraft(content: String) {
        if (provider.owns(currentChatId)) return
        if (currentChatId.isNotEmpty()) {
            draftStore.saveDraft(currentChatId, currentChatType, content)
        }
    }

    /**
     * 获取草稿
     */
    fun getDraft(chatId: String, chatType: Int): String? {
        if (provider.owns(chatId)) return null
        return draftStore.getDraft(chatId, chatType)
    }

    /**
     * 清除草稿
     */
    fun clearDraft() {
        if (provider.owns(currentChatId)) return
        if (currentChatId.isNotEmpty()) {
            draftStore.clearDraft(currentChatId, currentChatType)
        }
    }

    /**
     * 发送文本消息
     */
    fun sendTextMessage(text: String, quoteMsgId: String? = null) {
        sendMessage(text, 1, quoteMsgId)
    }
    
    /**
     * 发送消息（支持不同类型）
     * @param text 消息文本
     * @param contentType 消息类型：1-文本，3-Markdown，8-HTML
     * @param quoteMsgId 引用消息ID
     * @param quoteMsgText 引用消息文本
     * @param commandId 指令ID
     * @param mentionedIds @的用户ID列表
     */
    fun sendMessage(
        text: String, 
        contentType: Int = 1, 
        quoteMsgId: String? = null,
        quoteMsgText: String? = null,
        quoteImageUrl: String? = null,
        quoteImageName: String? = null,
        quoteVideoUrl: String? = null,
        quoteVideoTime: Long? = null,
        commandId: Long? = null,
        mentionedIds: List<String>? = null,
        onSuccess: () -> Unit = {},
        onError: (String) -> Unit = {},
        isSendTextAllowEmptySetting: Boolean = false,//TODO 英语不好不知道起什么变量名
    ) {
        if (currentChatId.isEmpty()) {
            Log.w(tag, "Chat not initialized")
            onError("Chat not initialized")
            return
        }
        if (provider.owns(currentChatId)) {
            if (sendingText?.isActive == true || text.isBlank()) return
            val chat = currentChatId
            val generation = chatGeneration
            sendingText = viewModelScope.launch {
                try {
                    val quote = quoteMsgId?.takeIf { it.isNotBlank() }?.let { id ->
                        loadedMessage(id) ?: provider.findMessage(chat, currentChatType, id)
                            ?: error("原消息已不可用，请取消引用后重试")
                    }
                    if (generation != chatGeneration) return@launch
                    provider.send(chat, text, quote, if (currentChatType == 2) mentionedIds.orEmpty() else emptyList())
                    if (generation != chatGeneration) return@launch
                    onSuccess()
                    refreshLatestMessages()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (generation != chatGeneration) return@launch
                    val reason = e.message ?: "消息发送失败"
                    _uiState.value = _uiState.value.copy(error = reason)
                    onError(reason)
                }
            }
            return
        }
        // 如果是指令消息，允许空文本；否则检查文本是否为空；如果设置了允许发送空文本消息的话也行
        if (text.isEmpty() && commandId == null && !isSendTextAllowEmptySetting) {
            Log.w(tag, "Cannot send empty message without command")
            onError("Cannot send empty message")
            return
        }

        val now = System.currentTimeMillis()
        if (now - lastTextSendAtMs < textSendDebounceWindowMs) {
            return
        }
        lastTextSendAtMs = now
        
        val requestGeneration = chatGeneration
        viewModelScope.launch {
            if (chatGeneration != requestGeneration) return@launch
            try {
                val typeText = when (contentType) {
                    3 -> "Markdown"
                    8 -> "HTML"
                    else -> "文本"
                }
                val mentionInfo = if (!mentionedIds.isNullOrEmpty()) " (@${mentionedIds.size}人)" else ""
                val quoteMediaInfo = when {
                    !quoteImageUrl.isNullOrEmpty() -> " (引用图片)"
                    !quoteVideoUrl.isNullOrEmpty() -> " (引用视频)"
                    !quoteMsgId.isNullOrEmpty() -> " (引用消息)"
                    else -> ""
                }
                
                val result = messageRepository.sendMessage(
                    chatId = currentChatId,
                    chatType = currentChatType,
                    text = text,
                    contentType = contentType,
                    quoteMsgId = quoteMsgId,
                    quoteMsgText = quoteMsgText,
                    quoteImageUrl = quoteImageUrl,
                    quoteImageName = quoteImageName,
                    quoteVideoUrl = quoteVideoUrl,
                    quoteVideoTime = quoteVideoTime,
                    commandId = commandId,
                    mentionedIds = mentionedIds
                )

                if (!isActive || chatGeneration != requestGeneration) return@launch
                result.fold(
                    onSuccess = { success ->
                        if (success) {
                            requestPostSendRefresh()
                            onSuccess()
                        } else {
                            Log.e(tag, "Failed to send $typeText message")
                            _uiState.value = _uiState.value.copy(error = "发送失败")
                            onError("发送失败")
                        }
                    },
                    onFailure = { error ->
                        Log.e(tag, "Error sending $typeText message", error)
                        _uiState.value = _uiState.value.copy(error = "发送失败: ${error.message}")
                        onError(error.message ?: "发送失败")
                    }
                )

            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                if (!isActive || chatGeneration != requestGeneration) return@launch
                Log.e(tag, "Error sending message", e)
                _uiState.value = _uiState.value.copy(
                    error = e.message ?: "发送消息失败"
                )
            }
        }
    }
    
    /**
     * 发送表情消息（从表情选择器选择）
     */
    fun sendExpressionMessage(
        expression: com.yhchat.canary.data.model.Expression,
        quoteMsgId: String? = null,
        quoteMsgText: String? = null,
        quoteImageUrl: String? = null,
        quoteImageName: String? = null,
        quoteVideoUrl: String? = null,
        quoteVideoTime: Long? = null
    ) {
        if (currentChatId.isEmpty()) {
            Log.w(tag, "Chat not initialized")
            return
        }
        
        val requestGeneration = chatGeneration
        viewModelScope.launch {
            if (chatGeneration != requestGeneration) return@launch
            try {
                
                val result = messageRepository.sendMessage(
                    chatId = currentChatId,
                    chatType = currentChatType,
                    payload = SendMessagePayload(
                        contentType = 7,
                        expressionId = expression.id.toString(),
                        imageKey = expression.url,
                        quoteMsgId = quoteMsgId,
                        quoteMsgText = quoteMsgText,
                        quoteImageUrl = quoteImageUrl,
                        quoteImageName = quoteImageName,
                        quoteVideoUrl = quoteVideoUrl,
                        quoteVideoTime = quoteVideoTime
                    )
                )
                
                if (!isActive || chatGeneration != requestGeneration) return@launch
                result.fold(
                    onSuccess = { success ->
                        if (success) {
                            requestPostSendRefresh()
                        }
                    },
                    onFailure = { exception ->
                        Log.e(tag, "Failed to send expression message", exception)
                        _uiState.value = _uiState.value.copy(
                            error = exception.message ?: "发送表情失败"
                        )
                    }
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                if (!isActive || chatGeneration != requestGeneration) return@launch
                Log.e(tag, "Error sending expression message", e)
                _uiState.value = _uiState.value.copy(
                    error = e.message ?: "发送表情失败"
                )
            }
        }
    }
    
    /**
     * 发送表情包贴纸消息
     */
    fun sendStickerMessage(
        stickerItem: com.yhchat.canary.data.model.StickerItem,
        quoteMsgId: String? = null,
        quoteMsgText: String? = null,
        quoteImageUrl: String? = null,
        quoteImageName: String? = null,
        quoteVideoUrl: String? = null,
        quoteVideoTime: Long? = null
    ) {
        if (currentChatId.isEmpty()) {
            Log.w(tag, "Chat not initialized")
            return
        }
        
        val requestGeneration = chatGeneration
        viewModelScope.launch {
            if (chatGeneration != requestGeneration) return@launch
            try {
                
                val result = messageRepository.sendMessage(
                    chatId = currentChatId,
                    chatType = currentChatType,
                    payload = SendMessagePayload(
                        contentType = 7,
                        imageKey = stickerItem.url,
                        stickerItemId = stickerItem.id,
                        stickerPackId = stickerItem.stickerPackId,
                        quoteMsgId = quoteMsgId,
                        quoteMsgText = quoteMsgText,
                        quoteImageUrl = quoteImageUrl,
                        quoteImageName = quoteImageName,
                        quoteVideoUrl = quoteVideoUrl,
                        quoteVideoTime = quoteVideoTime
                    )
                )
                
                if (!isActive || chatGeneration != requestGeneration) return@launch
                result.fold(
                    onSuccess = { success ->
                        if (success) {
                            requestPostSendRefresh()
                        }
                    },
                    onFailure = { exception ->
                        Log.e(tag, "Failed to send sticker message", exception)
                        _uiState.value = _uiState.value.copy(
                            error = exception.message ?: "发送表情包失败"
                        )
                    }
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                if (!isActive || chatGeneration != requestGeneration) return@launch
                Log.e(tag, "Error sending sticker message", e)
                _uiState.value = _uiState.value.copy(
                    error = e.message ?: "发送表情包失败"
                )
            }
        }
    }
    
    /**
     * 发送草稿输入（输入框内容变化时调用）
     */
    fun sendDraftInput(inputText: String) {
        if (provider.owns(currentChatId)) return
        if (currentChatId.isNotEmpty()) {
            viewModelScope.launch {
                try {
                    // 记录发送时间，防止立即应用自己的草稿
                    lastDraftSentTime = System.currentTimeMillis()
                    
                    webSocketManager.sendDraftInput(currentChatId, inputText)
                } catch (e: Exception) {
                    Log.e(tag, "Failed to send draft input", e)
                }
            }
        }
    }
    
    /**
     * 通过URL发送图片消息（用于+1功能）
     */
    fun sendImageByUrl(imageUrl: String, width: Int, height: Int, fileSize: Long) {
        if (currentChatId.isEmpty()) {
            Log.w(tag, "Chat not initialized")
            return
        }
        
        val requestGeneration = chatGeneration
        viewModelScope.launch {
            if (chatGeneration != requestGeneration) return@launch
            try {
                
                // 从URL提取图片key（假设URL格式为 https://chat-img.jwznb.com/xxx）
                val imageKey = imageUrl.substringAfterLast("/").substringBefore("?")
                val imageSuffix = imageKey.substringAfterLast('.', "jpg").lowercase()
                val imageMime = when (imageSuffix) {
                    "png" -> "image/png"
                    "gif" -> "image/gif"
                    "webp" -> "image/webp"
                    else -> "image/jpeg"
                }
                
                val result = messageRepository.sendMessage(
                    chatId = currentChatId,
                    chatType = currentChatType,
                    payload = SendMessagePayload(
                        contentType = 2,
                        imageKey = imageKey,
                        fileSize = fileSize,
                        media = SendMessageMedia(
                            fileKey = imageKey,
                            fileType = imageMime,
                            fileSize = fileSize,
                            fileSuffix = imageSuffix,
                            imageWidth = width.toLong(),
                            imageHeight = height.toLong()
                        )
                    )
                )
                
                if (!isActive || chatGeneration != requestGeneration) return@launch
                result.fold(
                    onSuccess = { success ->
                        if (success) requestPostSendRefresh()
                    },
                    onFailure = { exception ->
                        Log.e(tag, "❌ +1图片消息发送失败", exception)
                        _uiState.value = _uiState.value.copy(error = "发送图片失败: ${exception.message}")
                    }
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                if (!isActive || chatGeneration != requestGeneration) return@launch
                Log.e(tag, "❌ +1图片消息异常", e)
                _uiState.value = _uiState.value.copy(error = "发送图片异常")
            }
        }
    }
    
    /**
     * 通过URL发送文件消息（用于+1功能）
     */
    fun sendFileByUrl(fileName: String, fileUrl: String, fileSize: Long) {
        if (currentChatId.isEmpty()) {
            Log.w(tag, "Chat not initialized")
            return
        }
        
        val requestGeneration = chatGeneration
        viewModelScope.launch {
            if (chatGeneration != requestGeneration) return@launch
            try {
                
                // 从URL提取文件key
                val fileKey = fileUrl.substringAfterLast("/").substringBefore("?")
                
                val result = messageRepository.sendMessage(
                    chatId = currentChatId,
                    chatType = currentChatType,
                    payload = SendMessagePayload(
                        contentType = 4,
                        fileName = fileName,
                        fileKey = fileKey,
                        fileSize = fileSize
                    )
                )
                
                if (!isActive || chatGeneration != requestGeneration) return@launch
                result.fold(
                    onSuccess = { success ->
                        if (success) requestPostSendRefresh()
                    },
                    onFailure = { exception ->
                        Log.e(tag, "❌ +1文件消息发送失败", exception)
                        _uiState.value = _uiState.value.copy(error = "发送文件失败: ${exception.message}")
                    }
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                if (!isActive || chatGeneration != requestGeneration) return@launch
                Log.e(tag, "❌ +1文件消息异常", e)
                _uiState.value = _uiState.value.copy(error = "发送文件异常")
            }
        }
    }
    
    /**
     * 通过URL发送视频消息（用于+1功能）
     */
    fun sendVideoByUrl(videoUrl: String) {
        if (currentChatId.isEmpty()) {
            Log.w(tag, "Chat not initialized")
            return
        }
        
        val requestGeneration = chatGeneration
        viewModelScope.launch {
            if (chatGeneration != requestGeneration) return@launch
            try {
                
                // 从URL提取视频key
                val videoKey = videoUrl.substringAfterLast("/").substringBefore("?")
                
                val videoSuffix = videoKey.substringAfterLast('.', "mp4").lowercase()
                val result = messageRepository.sendMessage(
                    chatId = currentChatId,
                    chatType = currentChatType,
                    payload = SendMessagePayload(
                        contentType = 10,
                        videoKey = videoKey,
                        media = SendMessageMedia(
                            fileKey = videoKey,
                            fileType = "video/mp4",
                            fileSuffix = videoSuffix
                        )
                    )
                )
                
                if (!isActive || chatGeneration != requestGeneration) return@launch
                result.fold(
                    onSuccess = { success ->
                        if (success) requestPostSendRefresh()
                    },
                    onFailure = { exception ->
                        Log.e(tag, "❌ +1视频消息发送失败", exception)
                        _uiState.value = _uiState.value.copy(error = "发送视频失败: ${exception.message}")
                    }
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                if (!isActive || chatGeneration != requestGeneration) return@launch
                Log.e(tag, "❌ +1视频消息异常", e)
                _uiState.value = _uiState.value.copy(error = "发送视频异常")
            }
        }
    }
    
    /**
     * 通过URL发送语音消息（用于+1功能）
     */
    fun sendAudioByUrl(audioUrl: String, audioDuration: Long) {
        if (currentChatId.isEmpty()) {
            Log.w(tag, "Chat not initialized")
            return
        }
        
        val requestGeneration = chatGeneration
        viewModelScope.launch {
            if (chatGeneration != requestGeneration) return@launch
            try {
                
                // 从URL提取音频key
                val audioKey = audioUrl.substringAfterLast("/").substringBefore("?")
                
                val audioSuffix = audioKey.substringAfterLast('.', "m4a").lowercase()
                val result = messageRepository.sendMessage(
                    chatId = currentChatId,
                    chatType = currentChatType,
                    payload = SendMessagePayload(
                        contentType = 11,
                        audioKey = audioKey,
                        audioTime = audioDuration,
                        media = SendMessageMedia(
                            fileKey = audioKey,
                            fileType = "video/mp4",
                            fileSuffix = audioSuffix
                        )
                    )
                )
                
                if (!isActive || chatGeneration != requestGeneration) return@launch
                result.fold(
                    onSuccess = { success ->
                        if (success) requestPostSendRefresh()
                    },
                    onFailure = { exception ->
                        Log.e(tag, "❌ +1语音消息发送失败", exception)
                        _uiState.value = _uiState.value.copy(error = "发送语音失败: ${exception.message}")
                    }
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                if (!isActive || chatGeneration != requestGeneration) return@launch
                Log.e(tag, "❌ +1语音消息异常", e)
                _uiState.value = _uiState.value.copy(error = "发送语音异常")
            }
        }
    }
    
    /**
     * 发送文章消息（用于+1功能）
     */
    fun sendPostMessage(postId: String, postTitle: String, postContent: String, postType: String) {
        if (currentChatId.isEmpty()) {
            Log.w(tag, "Chat not initialized")
            return
        }
        
        val requestGeneration = chatGeneration
        viewModelScope.launch {
            if (chatGeneration != requestGeneration) return@launch
            try {
                
                val result = messageRepository.sendMessage(
                    chatId = currentChatId,
                    chatType = currentChatType,
                    payload = SendMessagePayload(
                        contentType = 6,
                        postId = postId,
                        postTitle = postTitle,
                        postContent = postContent,
                        postType = postType
                    )
                )
                
                if (!isActive || chatGeneration != requestGeneration) return@launch
                result.fold(
                    onSuccess = { success ->
                        if (success) requestPostSendRefresh()
                    },
                    onFailure = { exception ->
                        Log.e(tag, "❌ +1文章消息发送失败", exception)
                        _uiState.value = _uiState.value.copy(error = "发送文章失败: ${exception.message}")
                    }
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                if (!isActive || chatGeneration != requestGeneration) return@launch
                Log.e(tag, "❌ +1文章消息异常", e)
                _uiState.value = _uiState.value.copy(error = "发送文章异常")
            }
        }
    }
    
    /**
     * 添加新收到的消息（通过WebSocket）
     */
    fun addNewMessage(message: ChatMessage) {
        
        // 检查黑名单
        viewModelScope.launch {
            val isBlocked = blocklistRepository.isUserBlocked(message.sender.chatId)
            if (isBlocked) {
                return@launch
            }
            
            // 检查消息是否已存在
            val existingIndex = _messages.indexOfFirst { it.msgId == message.msgId }
            if (existingIndex != -1) {
                // 消息已存在，更新它
                _messages[existingIndex] = message
            } else {
                // 新消息，按时间排序插入
                val insertIndex = _messages.indexOfLast { it.sendTime <= message.sendTime } + 1
                _messages.add(insertIndex, message)
            }
        }
    }
    
    /**
     * 更新消息（编辑后）
     */
    fun updateMessage(message: ChatMessage) {
        val index = _messages.indexOfFirst { it.msgId == message.msgId }
        if (index != -1) {
            _messages[index] = message
        }
    }
    
    /**
     * 删除消息（撤回）
     */
    fun removeMessage(msgId: String) {
        val index = _messages.indexOfFirst { it.msgId == msgId }
        if (index != -1) {
            _messages.removeAt(index)
        }
    }
    
    /**
     * 撤回消息
     */
    fun recallMessage(msgId: String, originalMessage: ChatMessage? = null) {
        if (provider.owns(currentChatId)) {
            val chat = currentChatId
            val generation = chatGeneration
            val source = loadedMessage(msgId) ?: originalMessage?.takeIf { it.msgId == msgId } ?: return
            if (source.msgDeleteTime != null || msgId in confirmedRecalls) return
            viewModelScope.launch {
                try {
                    provider.recall(chat, source)
                    if (generation != chatGeneration) return@launch
                    confirmedRecalls.add(msgId)
                    updateMessageOverlay(source.copy(msgDeleteTime = System.currentTimeMillis(), quoteMsgId = null,
                        content = com.yhchat.canary.data.model.MessageContent(text = "[消息已撤回]")))
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (e: Exception) {
                    if (generation == chatGeneration) _uiState.value = _uiState.value.copy(error = e.message ?: "撤回失败")
                }
            }
            return
        }
        viewModelScope.launch {
            try {
                
                val result = messageRepository.recallMessage(
                    chatId = currentChatId,
                    chatType = currentChatType,
                    msgId = msgId
                )
                
                result.fold(
                    onSuccess = {
                        val message = _messages.firstOrNull { it.msgId == msgId }
                            ?: originalMessage?.takeIf { it.msgId == msgId }
                        if (message != null) {
                            updateMessageOverlay(message.copy(msgDeleteTime = System.currentTimeMillis()))
                        } else if (msgId in loadedPagedMessageIds) {
                            activeMessagePagingSource?.invalidate()
                        }
                    },
                    onFailure = { error ->
                        Log.e(tag, "消息撤回失败: ${error.message}", error)
                        _uiState.value = _uiState.value.copy(error = error.message)
                    }
                )
            } catch (e: Exception) {
                Log.e(tag, "撤回消息异常", e)
                _uiState.value = _uiState.value.copy(error = e.message)
            }
        }
    }
    
    /**
     * 批量撤回消息
     */
    fun recallMessagesBatch(
        msgIds: List<String>,
        originalMessages: List<ChatMessage> = emptyList()
    ) {
        viewModelScope.launch {
            try {
                
                val result = messageRepository.recallMessagesBatch(
                    chatId = currentChatId,
                    chatType = currentChatType,
                    msgIds = msgIds
                )
                
                result.fold(
                    onSuccess = {
                        val currentTime = System.currentTimeMillis()
                        val messagesById = originalMessages.associateBy { it.msgId }
                        msgIds.forEach { msgId ->
                            val message = _messages.firstOrNull { it.msgId == msgId }
                                ?: messagesById[msgId]
                            if (message != null) {
                                updateMessageOverlay(message.copy(msgDeleteTime = currentTime))
                            }
                        }
                        activeMessagePagingSource?.invalidate()
                    },
                    onFailure = { error ->
                        Log.e(tag, "批量撤回失败: ${error.message}", error)
                        _uiState.value = _uiState.value.copy(error = "批量撤回失败: ${error.message}")
                    }
                )
            } catch (e: Exception) {
                Log.e(tag, "批量撤回消息异常", e)
                _uiState.value = _uiState.value.copy(error = "批量撤回异常: ${e.message}")
            }
        }
    }
    
    /**
     * 编辑消息
     */
    fun editMessage(
        chatId: String,
        chatType: Int,
        msgId: String,
        content: String,
        contentType: Int,
        quoteMsgId: String? = null,
        quoteMsgText: String? = null,
        quoteImageUrl: String? = null,
        quoteImageName: String? = null,
        quoteVideoUrl: String? = null,
        quoteVideoTime: Long? = null,
        buttons: String? = null,
        originalMessage: ChatMessage? = null,
        onFinished: (Boolean) -> Unit = {}
    ) {
        viewModelScope.launch {
            try {
                // 历史消息由 Paging 提供，可能不在实时消息覆盖列表中。
                val message = _messages.find { it.msgId == msgId }
                    ?: originalMessage?.takeIf { it.msgId == msgId }
                if (message == null) {
                    Log.e(tag, "未找到要编辑的消息: $msgId")
                    _uiState.value = _uiState.value.copy(error = "未找到要编辑的消息")
                    onFinished(false)
                    return@launch
                }
                
                val result = messageRepository.editMessage(
                    chatId = chatId,
                    chatType = chatType,
                    msgId = msgId,
                    content = content,
                    contentType = contentType,
                    quoteMsgId = quoteMsgId,
                    quoteMsgText = quoteMsgText,
                    quoteImageUrl = message.content.quoteImageUrl,
                    quoteImageName = message.content.quoteImageName,
                    quoteVideoUrl = message.content.quoteVideoUrl,
                    quoteVideoTime = message.content.quoteVideoTime,
                    buttons = buttons
                )
                
                result.fold(
                    onSuccess = { success ->
                        check(success) { "编辑消息失败" }
                        val updatedMessage = message.copy(
                            content = message.content.copy(
                                text = content,
                                quoteMsgText = quoteMsgText ?: message.content.quoteMsgText,
                                buttons = buttons ?: message.content.buttons
                            ),
                            quoteMsgId = quoteMsgId ?: message.quoteMsgId,
                            contentType = contentType,
                            editTime = System.currentTimeMillis()
                        )
                        updateMessageOverlay(updatedMessage)
                        onFinished(true)
                    },
                    onFailure = { error ->
                        Log.e(tag, "消息编辑失败: ${error.message}", error)
                        _uiState.value = _uiState.value.copy(error = error.message?.takeIf { it.isNotBlank() } ?: "编辑消息失败")
                        onFinished(false)
                    }
                )
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                Log.e(tag, "编辑消息异常", e)
                _uiState.value = _uiState.value.copy(error = e.message?.takeIf { it.isNotBlank() } ?: "编辑消息失败")
                onFinished(false)
            }
        }
    }
    
    /**
     * 清除错误状态
     */
    fun clearError() {
        _uiState.value = _uiState.value.copy(error = null)
    }
    
    /**
     * 加载机器人信息
     */
    fun loadBotInfo(botId: String) {
        viewModelScope.launch {
            botRepository.getBotInfo(botId).fold(
                onSuccess = { botInfo ->
                    _uiState.value = _uiState.value.copy(botInfo = botInfo)
                    Log.d(tag, "机器人信息加载成功: ${botInfo.data.name}")
                },
                onFailure = { error ->
                    Log.e(tag, "加载机器人信息失败", error)
                }
            )
        }
    }
    
    /**
     * 加载机器人看板
     */
    fun loadBotBoard(chatId: String, chatType: Int) {
        viewModelScope.launch {
            botRepository.getBotBoard(chatId, chatType).fold(
                onSuccess = { board ->
                    // 单个机器人私聊时，boardList应该只有一个元素
                    if (board.boardCount > 0) {
                        _uiState.value = _uiState.value.copy(botBoard = board)
                    }
                },
                onFailure = { error ->
                    _uiState.value = _uiState.value.copy(error = "加载机器人看板失败: ${error.message}")
                }
            )
        }
    }
    
    /**
     * 加载聊天背景
     */
    fun loadChatBackground(context: android.content.Context, chatId: String) {
        viewModelScope.launch {
            try {
                val chatBackgroundRepository = com.yhchat.canary.data.di.RepositoryFactory.getChatBackgroundRepository(context)
                
                // 获取背景列表
                chatBackgroundRepository.getChatBackgroundList().fold(
                    onSuccess = { backgrounds ->
                        // 查找特定聊天背景，如果没有则查找全局背景
                        val specificBg = backgrounds.find { it.chatId == chatId }
                        val globalBg = backgrounds.find { it.chatId == "all" }
                        val backgroundUrl = specificBg?.imgUrl ?: globalBg?.imgUrl
                        
                        _uiState.value = _uiState.value.copy(chatBackgroundUrl = backgroundUrl)
                        Log.d(tag, "聊天背景加载成功: $backgroundUrl")
                    },
                    onFailure = { error ->
                        Log.e(tag, "加载聊天背景失败", error)
                    }
                )
            } catch (e: Exception) {
                Log.e(tag, "加载聊天背景异常", e)
            }
        }
    }
    
    /**
     * 保存当前读取位置（退出聊天时调用）
     */
    fun saveCurrentReadPosition() {
        if (provider.owns(currentChatId)) return
        if (currentChatId.isEmpty()) return

        // 仅保留最近消息摘要，分页窗口淘汰旧页后仍能保存最新已知阅读位置。
        val latestMessage = sequenceOf(latestPagedMessage, _messages.maxByOrNull { it.sendTime })
            .filterNotNull()
            .maxByOrNull { it.sendTime }
        val msgSeq = latestMessage?.msgSeq ?: return
        readPositionStore.saveReadPosition(
            chatId = currentChatId,
            chatType = currentChatType,
            msgId = latestMessage.msgId,
            msgSeq = msgSeq
        )
    }
    
    /**
     * 获取当前会话的未读消息数
     * @return 未读消息数，如果无法计算则返回null
     */
    fun getUnreadCount(): Int? {
        if (currentChatId.isEmpty()) {
            return null
        }
        
        val readPosition = readPositionStore.getReadPosition(currentChatId, currentChatType)
        val latestMessages = sequenceOf(latestPagedMessage, _messages.maxByOrNull { it.sendTime })
            .filterNotNull()
            .toList()
        if (readPosition == null || latestMessages.isEmpty()) {
            return null
        }

        // 取最近分页页与实时覆盖层中的最大消息序列号。
        val latestMsgSeq = latestMessages.maxOfOrNull { it.msgSeq ?: 0L } ?: return null
        val lastReadMsgSeq = readPosition.second
        
        // 计算未读数
        val unreadCount = (latestMsgSeq - lastReadMsgSeq).toInt()
        return if (unreadCount > 0) unreadCount else 0
    }
    
    /** Starts a fresh Pager generation at the newest messages. */
    fun refreshMessages() = refreshLatestMessages()

    private fun requestPostSendRefresh() = refreshLatestMessages()

    /** Refresh history from the latest page; Paging load states drive the UI indicator. */
    fun refreshLatestMessages() {
        if (currentChatId.isEmpty()) {
            Log.w(tag, "Chat not initialized")
            return
        }
        activeMessagePagingSource = null
        pagingChat.value = ChatPagingRequest(
            chatId = currentChatId,
            chatType = currentChatType,
            generation = ++pagingRequestGeneration,
            initialMessages = loadedPagedMessagesSnapshot,
            fetchLatestWithInitialMessages = loadedPagedMessagesSnapshot.isNotEmpty()
        )
    }

    /**
     * 获取当前用户ID
     */
    fun getCurrentUserId(): String = currentUserId

    /**
     * 检查消息是否来自当前用户
     * 使用direction字段判断：right=自己发送，left=对方发送
     */
    fun isMyMessage(message: ChatMessage): Boolean {
        return when {
            currentUserId.isNotBlank() && message.sender.chatId.isNotBlank() -> {
                message.sender.chatId == currentUserId
            }
            else -> message.direction == "right"
        }
    }
    
    /**
     * 获取当前用户的权限等级
     */
    fun getCurrentUserPermission(): Int {
        val currentUser = _uiState.value.groupMembers[currentUserId]
        return currentUser?.permissionLevel
            ?: _uiState.value.groupInfo?.permissionLevel
            ?: 0
    }
    
    /**
     * 检查消息是否正在流式接收中
     */
    fun isMessageStreaming(msgId: String): Boolean {
        return streamingMessages.containsKey(msgId)
    }
    
    /**
     * 清除流式消息缓存（当流式消息完成时调用）
     */
    fun clearStreamingMessage(msgId: String) {
        discardPendingStreamMessage(msgId)
        streamingMessages.remove(msgId)
        streamingMessageSenders.remove(msgId)
        streamingMessageContentTypes.remove(msgId)
    }

    private fun normalizeMessageOwnership(message: ChatMessage): ChatMessage {
        if (currentUserId.isBlank() || message.sender.chatId.isBlank()) {
            return message
        }
        val normalizedDirection = if (message.sender.chatId == currentUserId) "right" else "left"
        return if (message.direction == normalizedDirection) {
            message
        } else {
            message.copy(direction = normalizedDirection)
        }
    }

    private fun resolveMessageChatId(message: ChatMessage): String? {
        val chatId = message.chatId?.takeIf { it.isNotBlank() }
        if (message.chatType != 1) {
            return chatId
        }

        if (currentUserId.isNotBlank()) {
            if (message.sender.chatId == currentUserId) {
                return message.recvId?.takeIf { it.isNotBlank() } ?: chatId
            }
            if (message.sender.chatId.isNotBlank()) {
                return message.sender.chatId
            }
        }

        return chatId ?: message.recvId?.takeIf { it.isNotBlank() }
    }

    private fun refreshEditedMessageFromApi(
        patchMessage: ChatMessage,
        fallbackMessage: ChatMessage
    ) {
        val resolvedChatId = fallbackMessage.chatId
            ?.takeIf { it.isNotBlank() }
            ?: patchMessage.chatId?.takeIf { it.isNotBlank() }
            ?: resolveMessageChatId(fallbackMessage)
            ?: resolveMessageChatId(patchMessage)
        val resolvedChatType = fallbackMessage.chatType
            ?.takeIf { it > 0 }
            ?: patchMessage.chatType?.takeIf { it > 0 }
            ?: currentChatType.takeIf { resolvedChatId == currentChatId }

        if (resolvedChatId.isNullOrBlank() || resolvedChatType == null || resolvedChatType <= 0) {
            Log.w(
                tag,
                "Skip refreshing edited message from API: msgId=${patchMessage.msgId}, " +
                    "chatId=$resolvedChatId, chatType=$resolvedChatType"
            )
            return
        }

        viewModelScope.launch {
            val latestMessage = messageRepository.getMessageByIdFromApi(
                messageId = patchMessage.msgId,
                chatId = resolvedChatId,
                chatType = resolvedChatType
            )

            if (latestMessage == null) {
                Log.w(
                    tag,
                    "Edited message refresh from API returned null: msgId=${patchMessage.msgId}, " +
                        "chatId=$resolvedChatId, chatType=$resolvedChatType"
                )
                return@launch
            }

            val normalizedLatestMessage = normalizeMessageOwnership(latestMessage)
            val latestIndex = _messages.indexOfFirst { it.msgId == normalizedLatestMessage.msgId }
            if (latestIndex == -1) {
                if (normalizedLatestMessage.msgId in loadedPagedMessageIds) {
                    val insertIndex = _messages.indexOfLast { it.sendTime <= normalizedLatestMessage.sendTime } + 1
                    _messages.add(insertIndex, normalizedLatestMessage)
                }
                return@launch
            }

            _messages[latestIndex] = normalizedLatestMessage
            streamingMessages.remove(normalizedLatestMessage.msgId)
            streamingMessageSenders.remove(normalizedLatestMessage.msgId)
            streamingMessageContentTypes.remove(normalizedLatestMessage.msgId)
            Log.d(
                tag,
                "Replaced edited message with API payload: msgId=${normalizedLatestMessage.msgId}, " +
                    "text=${normalizedLatestMessage.content.text?.take(80)}, " +
                    "contentType=${normalizedLatestMessage.contentType}, " +
                    "editTime=${normalizedLatestMessage.editTime}"
            )
        }
    }
    
    /**
     * 上报按钮点击事件
     */
    fun reportButtonClick(
        chatId: String,
        chatType: Int,
        msgId: String,
        senderId: String,
        buttonValue: String
    ) {
        viewModelScope.launch {
            try {
                messageRepository.reportButtonClick(
                    chatId = chatId,
                    chatType = chatType,
                    msgId = msgId,
                    senderId = senderId,
                    buttonValue = buttonValue
                )
            } catch (e: Exception) {
                Log.e(tag, "Failed to report button click", e)
            }
        }
    }
    
    /**
     * 屏蔽用户
     */
    fun blockUser(userId: String, userName: String, avatarUrl: String?) {
        viewModelScope.launch {
            try {
                blocklistRepository.setBlocklistEnabled(true)

                blocklistRepository.blockUser(
                    userId = userId,
                    userName = userName,
                    avatarUrl = avatarUrl
                )
                
                // 从当前消息列表中移除该用户的所有消息
                val beforeSize = _messages.size
                _messages.removeAll { it.sender.chatId == userId }
                val removedCount = beforeSize - _messages.size
                if (removedCount > 0) {
                }
                activeMessagePagingSource?.invalidate()
            } catch (e: Exception) {
                Log.e(tag, "Failed to block user", e)
                _uiState.value = _uiState.value.copy(error = "屏蔽用户失败: ${e.message}")
            }
        }
    }
    
    /**
     * ViewModel被清理时保存读取位置
     */
    override fun onCleared() {
        chatPrefs.unregisterOnSharedPreferenceChangeListener(chatPrefsListener)
        super.onCleared()
        // 保存当前读取位置，防止用户从后台直接结束应用
        saveCurrentReadPosition()
    }
}

private fun ChatMessage.mergeEditedMessage(edited: ChatMessage): ChatMessage {
    return copy(
        sender = sender.mergeEditedSender(edited.sender),
        direction = edited.direction.takeIf { it.isNotBlank() && edited.sender.chatId.isNotBlank() } ?: direction,
        contentType = edited.contentType.takeIf { it != 0 } ?: contentType,
        content = content.mergeEditedContent(edited.content),
        sendTime = edited.sendTime.takeIf { it > 0 } ?: sendTime,
        cmd = edited.cmd ?: cmd,
        msgDeleteTime = edited.msgDeleteTime ?: msgDeleteTime,
        quoteMsgId = edited.quoteMsgId.orExistingIfBlank(quoteMsgId),
        msgSeq = edited.msgSeq.orExistingIfNonPositive(msgSeq),
        editTime = edited.editTime.orExistingIfNonPositive(editTime),
        chatId = edited.chatId.orExistingIfBlank(chatId),
        chatType = edited.chatType.orExistingIfNonPositive(chatType),
        recvId = edited.recvId.orExistingIfBlank(recvId)
    )
}

private fun com.yhchat.canary.data.model.MessageContent.mergeEditedContent(
    edited: com.yhchat.canary.data.model.MessageContent
): com.yhchat.canary.data.model.MessageContent {
    return copy(
        text = edited.text.orExistingIfBlank(text),
        buttons = edited.buttons.orExistingIfBlank(buttons),
        imageUrl = edited.imageUrl.orExistingIfBlank(imageUrl),
        fileName = edited.fileName.orExistingIfBlank(fileName),
        fileUrl = edited.fileUrl.orExistingIfBlank(fileUrl),
        form = edited.form.orExistingIfBlank(form),
        quoteMsgText = edited.quoteMsgText.orExistingIfBlank(quoteMsgText),
        quoteImageUrl = edited.quoteImageUrl.orExistingIfBlank(quoteImageUrl),
        quoteImageName = edited.quoteImageName.orExistingIfBlank(quoteImageName),
        quoteVideoUrl = edited.quoteVideoUrl.orExistingIfBlank(quoteVideoUrl),
        quoteVideoTime = edited.quoteVideoTime.orExistingIfNonPositive(quoteVideoTime),
        stickerUrl = edited.stickerUrl.orExistingIfBlank(stickerUrl),
        postId = edited.postId.orExistingIfBlank(postId),
        postTitle = edited.postTitle.orExistingIfBlank(postTitle),
        postContent = edited.postContent.orExistingIfBlank(postContent),
        postContentType = edited.postContentType.orExistingIfBlank(postContentType),
        expressionId = edited.expressionId.orExistingIfBlank(expressionId),
        fileSize = edited.fileSize.orExistingIfNonPositive(fileSize),
        videoUrl = edited.videoUrl.orExistingIfBlank(videoUrl),
        audioUrl = edited.audioUrl.orExistingIfBlank(audioUrl),
        audioTime = edited.audioTime.orExistingIfNonPositive(audioTime),
        stickerItemId = edited.stickerItemId.orExistingIfNonPositive(stickerItemId),
        stickerPackId = edited.stickerPackId.orExistingIfNonPositive(stickerPackId),
        callText = edited.callText.orExistingIfBlank(callText),
        callStatusText = edited.callStatusText.orExistingIfBlank(callStatusText),
        width = edited.width.orExistingIfNonPositive(width),
        height = edited.height.orExistingIfNonPositive(height)
    )
}

private fun com.yhchat.canary.data.model.MessageSender.mergeEditedSender(
    edited: com.yhchat.canary.data.model.MessageSender
): com.yhchat.canary.data.model.MessageSender {
    if (edited.chatId.isBlank()) {
        return this
    }

    return copy(
        chatId = edited.chatId,
        chatType = edited.chatType.takeIf { it > 0 } ?: chatType,
        name = edited.name.orExistingIfBlank(name) ?: name,
        avatarUrl = edited.avatarUrl.orExistingIfBlank(avatarUrl) ?: avatarUrl,
        tagOld = edited.tagOld.takeUnless { it.isNullOrEmpty() } ?: tagOld,
        tag = edited.tag.takeUnless { it.isNullOrEmpty() } ?: tag
    )
}

private fun String?.orExistingIfBlank(existing: String?): String? {
    return this?.takeIf { it.isNotBlank() } ?: existing
}

private fun Int?.orExistingIfNonPositive(existing: Int?): Int? {
    return this?.takeIf { it > 0 } ?: existing
}

private fun Long?.orExistingIfNonPositive(existing: Long?): Long? {
    return this?.takeIf { it > 0 } ?: existing
}
