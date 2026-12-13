package com.yhchat.canary.messaging

import android.content.Context
import android.os.Build
import com.yhchat.canary.data.model.ChatMessage
import com.yhchat.canary.data.model.Conversation
import com.yhchat.canary.data.model.MessageContent
import com.yhchat.canary.data.model.MessageSender
import com.yhchat.canary.ui.contacts.Contact
import com.yhchat.oldchat.RpcException
import com.yhchat.oldchat.api.Friend
import com.yhchat.oldchat.api.OldChatApi
import com.yhchat.oldchat.api.Session
import com.yhchat.oldchat.api.Quote
import com.yhchat.oldchat.api.Message
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import com.yhchat.oldchat.wire.OldChatTransport
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object MessagingModule {
    @Provides @Singleton
    fun provideChatProvider(@ApplicationContext context: Context): ChatProvider =
        OldChatProvider(OldChatApi(OldChatTransport()), OldChatSessionStore(context), context)
}

internal class OldChatProvider(
    private val api: OldChatApi,
    private val store: OldChatSessionStore,
    private val context: Context
) : ChatProvider {
    private val active = MutableStateFlow<String?>(null)
    override val account = active.asStateFlow()
    private val lock = Mutex()
    @Volatile private var session: Session? = null
    private val Session.key get() = "oldchat:$userId"
    override fun owns(id: String) = id.startsWith("oldchat:")

    private fun publish(value: Session?) {
        session = value
        active.value = value?.key
    }

    override suspend fun restore() = withContext(Dispatchers.IO) {
        lock.withLock {
            if (session == null) publish(runCatching { store.load() }.getOrNull())
        }
    }

    override suspend fun login(identifier: String, password: String) = withContext(Dispatchers.IO) {
        lock.withLock {
            val result = api.login(identifier, password, Build.MODEL, "Android ${Build.VERSION.RELEASE}")
            store.save(result)
            publish(result)
        }
    }

    override suspend fun logout() = withContext(Dispatchers.IO) {
        val previous = lock.withLock {
            val old = session
            store.clear()
            publish(null)
            old
        }
        if (previous != null) runCatching { api.logout(previous) }
        Unit
    }

    // Chat keys include the owning account. A restored activity must never use another login.
    private suspend fun <T> request(id: String, call: (Session) -> T): T = withContext(Dispatchers.IO) {
        val current = lock.withLock { session } ?: throw IllegalStateException("请先登录旧聊")
        check(id == current.key || (id.startsWith("${current.key}:") &&
            id.removePrefix("${current.key}:").toLongOrNull()?.let { it > 0 } == true)) { "旧聊账号或会话无效" }
        try {
            val result = call(current)
            check(lock.withLock { current === session }) { "旧聊账号已切换" }
            result
        } catch (error: RpcException) {
            if (error.code == "UNAUTHORIZED") lock.withLock {
                if (session === current) {
                    store.clear()
                    publish(null)
                }
            }
            throw error
        }
    }

    override suspend fun conversations(user: String) = request(user) { account ->
        api.dialogs(account).map { dialog ->
            Conversation(chatId = "$user:${dialog.id}", chatType = if (dialog.group) 2 else 1,
                name = dialog.title, chatContent = dialog.preview, timestampMs = dialog.activityMs,
                timestamp = dialog.activityMs / 1000, unreadMessage = dialog.unread,
                at = if (dialog.mentioned) 1 else 0, avatarUrl = dialog.avatar.httpAvatar(),
                doNotDisturb = if (dialog.muted) 1 else 0)
        }
    }

    override suspend fun contacts(user: String) = request(user) { account ->
        val friends = api.friends(account).map {
            val target = if (it.chatId > 0) "$user:${it.chatId}" else "$user:peer:${it.id}"
            Contact(target, it.name, it.avatar.httpAvatar())
        }
        friends + api.dialogs(account).filter { it.group }.map {
            Contact("$user:${it.id}", it.title, it.avatar.httpAvatar(), chatType = 2)
        }
    }

    override suspend fun resolveChat(user: String, contact: Contact) = request(user) { account ->
        if (!contact.chatId.startsWith("$user:peer:")) contact.chatId else {
            val friend = Friend(contact.chatId.numericId(), contact.name, contact.avatarUrl, 0)
            "$user:${api.openDirect(account, friend).id}"
        }
    }

    private fun Message.toChatMessage(chat: String, chatType: Int, account: Session): ChatMessage {
        val preview = quote?.let { if (it.name.isBlank()) it.text else "${it.name}：${it.text}" }
        val attachment = media
        val url = attachment?.url
        val content = when {
            attachment == null || url == null -> MessageContent(text = displayText, quoteMsgText = preview)
            type == 2 -> MessageContent(imageUrl = url, width = attachment.width.toLong(), height = attachment.height.toLong())
            type == 3 -> MessageContent(audioUrl = url, audioTime = (attachment.durationMs + 999L) / 1000L)
            type == 4 -> MessageContent(fileUrl = url, fileName = attachment.fileName, fileSize = attachment.size)
            type == 9 -> MessageContent(videoUrl = url, audioTime = attachment.durationMs)
            else -> MessageContent(text = displayText)
        }
        val displayType = when {
            type == 1 -> 1
            url == null -> 0
            type == 3 -> 11
            type == 9 -> 10
            else -> type
        }
        return ChatMessage(msgId = "$chat:$seq", chatId = chat, chatType = chatType, msgSeq = seq,
            sender = MessageSender("oldchat:$senderId", 1, name, avatar.httpAvatar()),
            direction = if (senderId == account.userId) "right" else "left", sendTime = createdMs,
            msgDeleteTime = if (deleted) 0L else null, quoteMsgId = quote?.seq?.let { "$chat:$it" },
            contentType = displayType, content = content)
    }

    private fun String.sequenceIn(chat: String): Long {
        val seq = numericId()
        require(seq > 0 && this == "$chat:$seq") { "消息不属于当前会话" }
        return seq
    }

    override suspend fun history(chat: String, type: Int, before: String?) = request(chat) { account ->
        val anchor = before?.sequenceIn(chat) ?: 0L
        api.history(account, chat.numericId(), anchor).filter { anchor == 0L || it.seq < anchor }
            .map { it.toChatMessage(chat, type, account) }
    }

    override suspend fun refreshAttachments(chat: String, type: Int, sequences: List<Long>) = request(chat) { account ->
        api.refreshMedia(account, chat.numericId(), sequences).map { it.toChatMessage(chat, type, account) }
    }

    override suspend fun findMessage(chat: String, type: Int, messageId: String) = request(chat) { account ->
        val seq = messageId.sequenceIn(chat)
        require(seq < Long.MAX_VALUE)
        api.history(account, chat.numericId(), seq + 1).firstOrNull { it.seq == seq }
            ?.toChatMessage(chat, type, account)
    }

    override suspend fun send(chat: String, text: String, quote: ChatMessage?, mentions: List<String>) = request(chat) { account ->
        val ref = quote?.let {
            require(it.chatId == chat && it.msgDeleteTime == null) { "原消息不可引用" }
            val kind = when (it.contentType) {
                1 -> "text"
                2 -> "image"
                4 -> "resource"
                10 -> "video"
                11 -> "voice"
                else -> error("原消息不可引用")
            }
            Quote(it.msgId.sequenceIn(chat), it.sender.chatId.sequenceIn("oldchat"), it.sender.name,
                it.attachmentPreview(), kind)
        }
        api.send(account, chat.numericId(), text, ref, mentions.map { it.sequenceIn("oldchat") })
    }

    override suspend fun sendAttachment(chat: String, uri: android.net.Uri, kind: AttachmentKind, progress: (Float) -> Unit) {
        val job = currentCoroutineContext()
        request(chat) { account ->
            fun checkActive() {
                job.ensureActive()
                check(session === account) { "旧聊账号已切换" }
            }
            withUploadFile(context, uri, kind, ::checkActive) { file, upload ->
                checkActive()
                api.sendMedia(account, chat.numericId(), file, upload) { fraction ->
                    checkActive()
                    progress(fraction)
                }
            }
        }
    }

    override suspend fun recall(chat: String, message: ChatMessage) = request(chat) { account ->
        require(message.chatId == chat && message.sender.chatId == account.key && message.msgDeleteTime == null) {
            "只能撤回自己在当前会话发送的消息"
        }
        api.recall(account, chat.numericId(), message.msgId.sequenceIn(chat))
    }

    override suspend fun setMuted(chat: String, muted: Boolean) = request(chat) { account ->
        // setSettings writes folded too. Preserve the current setting from the server.
        val dialog = api.dialogs(account).firstOrNull { it.id == chat.numericId() } ?: error("会话不存在")
        api.setMuted(account, dialog, muted)
    }

    override suspend fun markConversationRead(chat: String) = request(chat) { account ->
        val id = chat.numericId()
        val top = api.dialogs(account).firstOrNull { it.id == id }?.topSeq?.takeIf { it > 0 }
            ?: api.history(account, id).firstOrNull()?.seq ?: error("未找到可读消息")
        api.read(account, id, top)
    }

    override suspend fun markRead(chat: String, sequence: Long) = request(chat) { api.read(it, chat.numericId(), sequence) }

    private fun String.numericId() = substringAfterLast(':').toLong()
    private fun String.httpAvatar() = takeIf { startsWith("https://") || startsWith("http://") }.orEmpty()
}
