package com.yhchat.canary.ui.group

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yhchat.canary.data.api.ApiService
import com.yhchat.canary.data.model.ChatMessage
import com.yhchat.canary.data.model.ChatSearchMessage
import com.yhchat.canary.data.repository.MessageRepository
import com.yhchat.canary.data.repository.TokenRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import javax.inject.Inject

data class ChatSearchState(
    val isLoading: Boolean = false,
    val searchResults: List<ChatMessage> = emptyList(),
    val error: String? = null,
    val searchQuery: String = "",
    val messageTypes: Set<String> = emptySet(),
    val isLoadingMore: Boolean = false,
    val hasMoreResults: Boolean = true,
    val currentPage: Int = 0,
    val selectedMessage: ChatMessage? = null,
    val isLoadingMessageDetail: Boolean = false,
    val lastTimestamp: Long = 9999999999999L // 记录最后一条消息的时间戳
)

@HiltViewModel
class ChatSearchViewModel @Inject constructor(
    private val apiService: ApiService,
    private val tokenRepository: TokenRepository,
    private val messageRepository: MessageRepository
) : ViewModel() {
    
    private val _state = MutableStateFlow(ChatSearchState())
    val state: StateFlow<ChatSearchState> = _state.asStateFlow()
    
    companion object {
        private const val TAG = "ChatSearchViewModel"
    }
    
    private var searchJob: Job? = null

    private data class TypeSource(
        val type: String,
        var cursor: Long = 9999999999999L,
        var exhausted: Boolean = false,
        val buffer: MutableList<ChatMessage> = mutableListOf(),
        val seen: MutableSet<String> = mutableSetOf()
    )

    private var sources = emptyList<TypeSource>()
    private val resultOrder = compareByDescending<ChatMessage> { it.sendTime }
        .thenByDescending { it.msgId }

    fun updateSearchQuery(query: String) {
        if (query == _state.value.searchQuery) return
        resetSearch(query, _state.value.messageTypes)
    }

    fun toggleMessageType(type: String) {
        val selected = _state.value.messageTypes
        val updated = when {
            type == "all" -> emptySet()
            type.toIntOrNull()?.let { it in 1..11 } != true -> return
            type in selected -> selected - type
            else -> selected + type
        }
        if (updated != selected) resetSearch(_state.value.searchQuery, updated)
    }

    private fun resetSearch(query: String, types: Set<String>) {
        searchJob?.cancel()
        sources = emptyList()
        _state.value = ChatSearchState(
            searchQuery = query,
            messageTypes = types,
            isLoading = query.isNotBlank() || types.isNotEmpty()
        )
    }
    
    fun searchMessages(chatId: String, chatType: Int, query: String, isLoadMore: Boolean = false) {
        
        val messageTypes = _state.value.messageTypes
        if (query.isBlank() && messageTypes.isEmpty()) {
            _state.value = _state.value.copy(
                searchResults = emptyList(),
                currentPage = 0,
                hasMoreResults = true,
                lastTimestamp = 9999999999999L
            )
            return
        }
        
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            if (isLoadMore) {
                _state.value = _state.value.copy(isLoadingMore = true)
            } else {
                _state.value = _state.value.copy(
                    isLoading = true,
                    isLoadingMore = false,
                    searchResults = emptyList(),
                    error = null,
                    currentPage = 0,
                    hasMoreResults = true,
                    lastTimestamp = 9999999999999L
                )
            }
            
            try {
                val userToken = tokenRepository.getToken().first()
                val token = userToken?.token
                
                if (token.isNullOrBlank()) {
                    Log.w(TAG, "searchMessages: token is null or blank")
                    _state.value = _state.value.copy(
                        isLoading = false,
                        isLoadingMore = false,
                        error = "用户未登录"
                    )
                    return@launch
                }
                
                // Work on copies: cancellation or a failed type request must not consume
                // buffered messages or advance cursors before the merged page is published.
                val requestSources = if (isLoadMore) {
                    sources.map { it.copy(buffer = it.buffer.toMutableList(), seen = it.seen.toMutableSet()) }
                } else {
                    (if (messageTypes.isEmpty()) listOf("all") else messageTypes.sortedBy { it.toInt() })
                        .map { TypeSource(it) }
                }
                val currentResults = if (isLoadMore) _state.value.searchResults else emptyList()
                val emitted = mutableListOf<ChatMessage>()
                val emittedIds = currentResults.mapTo(mutableSetOf()) { it.msgId }
                while (emitted.size < 30) {
                    // Every non-exhausted type needs a known newest head before merging.
                    for (source in requestSources) {
                        if (source.buffer.isEmpty() && !source.exhausted) {
                            fetchTypePage(source, chatId, chatType, query, token)
                        }
                        ensureActive()
                    }
                    val next = requestSources.filter { it.buffer.isNotEmpty() }
                        .minWithOrNull { left, right ->
                            resultOrder.compare(left.buffer.first(), right.buffer.first())
                        } ?: break
                    val message = next.buffer.removeAt(0)
                    if (emittedIds.add(message.msgId)) emitted += message
                }
                ensureActive()
                sources = requestSources
                val finalResults = currentResults + emitted
                _state.value = _state.value.copy(
                    isLoading = false,
                    isLoadingMore = false,
                    searchResults = finalResults,
                    hasMoreResults = requestSources.any { !it.exhausted || it.buffer.isNotEmpty() },
                    lastTimestamp = finalResults.minOfOrNull { it.sendTime } ?: 9999999999999L,
                    error = null
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ensureActive()
                Log.e(TAG, "searchMessages: exception occurred", e)
                _state.value = _state.value.copy(
                    isLoading = false,
                    isLoadingMore = false,
                    error = "搜索出错: ${e.message}"
                )
            }
        }
    }
    
    private suspend fun fetchTypePage(
        source: TypeSource,
        chatId: String,
        chatType: Int,
        query: String,
        token: String
    ) {
        val json = JSONObject().apply {
            put("keyword", query)
            put("word", query)
            put("chatId", chatId)
            put("chat_id", chatId)
            put("chatType", chatType)
            put("chat_type", chatType)
            put("type", source.type)
            put("size", 30)
            put("time", source.cursor)
            put("direction", 1)
        }
        val requestBody = json.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
        val response = apiService.searchChatMessagesRaw(token, requestBody)
        val body = response.body()
        check(response.isSuccessful && body?.code == 1) {
            body?.msg ?: "网络请求失败: ${response.code()}"
        }
        val rows = body?.data?.list.orEmpty()
        val fresh = rows.filter { source.seen.add(it.id) }
        source.buffer += fresh.map(::convertSearchMessageToChatMessage).sortedWith(resultOrder)
        val nextCursor = rows.minOfOrNull { it.time }
        source.exhausted = rows.isEmpty() || fresh.isEmpty() || nextCursor == null
        if (nextCursor != null) source.cursor = nextCursor
    }

    fun loadMoreResults(chatId: String, chatType: Int, query: String) {
        if (_state.value.isLoading || _state.value.isLoadingMore || !_state.value.hasMoreResults) {
            return
        }
        // 使用当前保存的搜索词，而不是传入的参数
        val currentQuery = _state.value.searchQuery.takeIf { it.isNotBlank() } ?: query
        searchMessages(chatId, chatType, currentQuery, isLoadMore = true)
    }
    
    fun showMessageDetail(message: ChatMessage) {
        // 直接显示搜索结果中的消息，不需要重新获取
        _state.value = _state.value.copy(selectedMessage = message)
    }
    
    fun hideMessageDetail() {
        _state.value = _state.value.copy(selectedMessage = null)
    }
    
    fun getMessageDetail(chatId: String, chatType: Int, messageId: String) {
        viewModelScope.launch {
            _state.value = _state.value.copy(isLoadingMessageDetail = true)
            
            try {
                val userToken = tokenRepository.getToken().first()
                val token = userToken?.token
                
                if (token.isNullOrBlank()) {
                    Log.w(TAG, "getMessageDetail: token is null or blank")
                    _state.value = _state.value.copy(
                        isLoadingMessageDetail = false,
                        error = "用户未登录"
                    )
                    return@launch
                }
                
                // 使用API获取完整的消息详情
                val message = messageRepository.getMessageByIdFromApi(messageId, chatId, chatType)
                if (message != null) {
                    _state.value = _state.value.copy(
                        isLoadingMessageDetail = false,
                        selectedMessage = message
                    )
                } else {
                    Log.w(TAG, "getMessageDetail: message not found via API")
                    _state.value = _state.value.copy(
                        isLoadingMessageDetail = false,
                        error = "无法获取消息详情"
                    )
                }
            } catch (e: Exception) {
                Log.e(TAG, "getMessageDetail: exception occurred", e)
                _state.value = _state.value.copy(
                    isLoadingMessageDetail = false,
                    error = "获取消息详情失败: ${e.message}"
                )
            }
        }
    }
    
    fun clearError() {
        _state.value = _state.value.copy(error = null)
    }
    
    /**
     * 将ChatSearchMessage转换为ChatMessage
     */
    private fun convertSearchMessageToChatMessage(searchMessage: ChatSearchMessage): ChatMessage {
        val sender = com.yhchat.canary.data.model.MessageSender(
            chatId = searchMessage.chatId,
            chatType = searchMessage.chatType,
            name = searchMessage.name,
            avatarUrl = searchMessage.avatarUrl ?: "",
            tagOld = emptyList(),
            tag = emptyList()
        )
        
        val content = com.yhchat.canary.data.model.MessageContent(
            text = searchMessage.content.takeIf { it.isNotBlank() }
        )
        
        return ChatMessage(
            msgId = searchMessage.id,
            sender = sender,
            direction = "left", // 搜索结果默认为左侧显示
            contentType = searchMessage.type.toIntOrNull() ?: 1,
            content = content,
            sendTime = searchMessage.time,
            cmd = null,
            msgDeleteTime = null,
            quoteMsgId = null,
            msgSeq = searchMessage.sequence,
            editTime = null,
            chatId = searchMessage.chatId,
            chatType = searchMessage.chatType,
            recvId = null
        )
    }
}
