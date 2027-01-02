package com.yhchat.canary.ui.group

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yhchat.canary.data.model.ChatMessage
import android.content.Context
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.local.AppDatabase
import com.yhchat.canary.data.model.GroupMemberInfo
import com.yhchat.canary.data.model.MessageContent
import com.yhchat.canary.data.model.MessageSender
import dagger.hilt.android.qualifiers.ApplicationContext
import com.yhchat.canary.data.endpoint.msg.GetMessageById
import com.yhchat.canary.data.endpoint.search.SearchChatMessages
import com.yhchat.canary.data.model.ChatSearchRequest
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ChatSearchState(
    val isLoading: Boolean = false,
    val searchResults: List<ChatMessage> = emptyList(),
    val error: String? = null,
    val searchQuery: String = "",
    val messageTypes: Set<String> = emptySet(),
    val member: GroupMemberInfo? = null,
    val isLoadingMore: Boolean = false,
    val hasMoreResults: Boolean = true,
    val currentPage: Int = 0,
    val selectedMessage: ChatMessage? = null,
    val isLoadingMessageDetail: Boolean = false,
    val lastTimestamp: Long = 9999999999999L // 记录最后一条消息的时间戳
)

@HiltViewModel
class ChatSearchViewModel @Inject constructor(
    private val searchChatMessages: SearchChatMessages,
    private val getMessageById: GetMessageById,
    @ApplicationContext private val context: Context,
    private val owner: SessionOwner
) : ViewModel() {
    
    private val _state = MutableStateFlow(ChatSearchState())
    val state: StateFlow<ChatSearchState> = _state.asStateFlow()
    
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

    fun selectMember(member: GroupMemberInfo?) {
        val current = _state.value
        if (current.searchQuery.isBlank() && current.messageTypes.isEmpty()) {
            resetSearch(current.searchQuery, current.messageTypes, member)
        } else {
            // Keep the original pages and cursors when switching senders.
            _state.value = current.copy(member = member)
        }
    }

    private fun resetSearch(query: String, types: Set<String>, member: GroupMemberInfo? = _state.value.member) {
        searchJob?.cancel()
        sources = emptyList()
        _state.value = ChatSearchState(
            searchQuery = query,
            messageTypes = types,
            member = member,
            isLoading = query.isNotBlank() || types.isNotEmpty() || member != null
        )
    }
    
    fun searchMessages(chatId: String, chatType: Int, query: String, isLoadMore: Boolean = false) {
        
        val messageTypes = _state.value.messageTypes
        val localMember = _state.value.member?.takeIf { query.isBlank() && messageTypes.isEmpty() }
        if (query.isBlank() && messageTypes.isEmpty() && localMember == null) {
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
                if (localMember != null) {
                    val account = checkNotNull(owner.currentUserId()) { "请重新打开搜索页面" }
                    val previous = _state.value.searchResults
                    val last = previous.lastOrNull()
                    val rows = AppDatabase.getDatabase(context, account).cachedMessageDao().senderPage(
                        chatId, chatType, localMember.userId, last?.sendTime ?: Long.MAX_VALUE, last?.msgId.orEmpty()
                    )
                    ensureActive()
                    check(owner.currentUserId() == account) { "账号已切换，请重新打开搜索页面" }
                    val page = rows.take(30).map { row ->
                        ChatMessage(
                            msgId = row.msgId, chatId = chatId, chatType = chatType,
                            sender = MessageSender(row.senderChatId, 1, row.senderName, row.senderAvatarUrl),
                            direction = row.direction, contentType = row.contentType,
                            content = MessageContent(text = row.contentText, imageUrl = row.contentImageUrl,
                                fileName = row.contentFileName, fileUrl = row.contentFileUrl,
                                quoteMsgText = row.quoteMsgText, quoteImageUrl = row.quoteImageUrl),
                            sendTime = row.sendTime, msgSeq = row.msgSeq, editTime = row.editTime, quoteMsgId = row.quoteMsgId
                        )
                    }
                    _state.value = _state.value.copy(isLoading = false, isLoadingMore = false,
                        searchResults = previous + page, hasMoreResults = rows.size > 30,
                        lastTimestamp = page.lastOrNull()?.sendTime ?: 0L, error = null)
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
                            fetchTypePage(source, chatId, chatType, query)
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
        query: String
    ) {
        val result = searchChatMessages(
            ChatSearchRequest(
                keyword = query,
                chatId = chatId,
                chatType = chatType,
                type = source.type,
                size = 30,
                time = source.cursor,
                direction = 1
            )
        ).getOrThrow()
        val fresh = result.filter { source.seen.add(it.msgId) }
        source.buffer += fresh.sortedWith(resultOrder)
        val nextCursor = result.minOfOrNull { it.sendTime }
        source.exhausted = result.isEmpty() || fresh.isEmpty() || nextCursor == null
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
                val message = getMessageById(chatId, chatType, messageId).getOrThrow()
                if (message != null) {
                    _state.value = _state.value.copy(
                        isLoadingMessageDetail = false,
                        selectedMessage = message
                    )
                } else {
                    _state.value = _state.value.copy(
                        isLoadingMessageDetail = false,
                        error = "无法获取消息详情"
                    )
                }
            } catch (e: Exception) {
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
    
}
