package com.yhchat.canary.messaging

import android.content.Context
import android.os.Build
import android.net.Uri
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import com.yhchat.oldchat.wire.OldChatTransport
import com.yhchat.oldchat.api.Moment
import com.yhchat.canary.data.model.ChatMessage
import com.yhchat.canary.data.model.Conversation
import com.yhchat.canary.data.model.MessageContent
import com.yhchat.canary.data.model.MessageSender
import com.yhchat.canary.data.model.Contact
import com.yhchat.oldchat.RpcException
import com.yhchat.oldchat.api.Friend
import com.yhchat.oldchat.api.OldChatApi
import com.yhchat.oldchat.api.Session
import com.yhchat.oldchat.api.Quote
import com.yhchat.oldchat.api.Message
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import com.yhchat.oldchat.wire.OldChatSocket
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
    private val sessions = MutableStateFlow<Session?>(null)
    private val session get() = sessions.value
    private val socket = OldChatSocket()
    private val connected = MutableStateFlow<Session?>(null)
    private class Update(val owner: Session, val chat: Long?)

    // One connection for the foreground list and any open chat, including split screen.
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val changes = sessions.flatMapLatest { current ->
        if (current == null) emptyFlow<Update>() else flow<Update> {
            var backoff = 1_000L
            try {
                while (currentCoroutineContext().isActive && session === current) {
                    try {
                        socket.events(current.token).catch { error ->
                            if (error is RpcException && error.code == "UNAUTHORIZED") expire(current)
                            else if (error !is Exception || error is CancellationException) throw error
                        }.collect { chat ->
                            connected.value = current
                            backoff = 1_000L
                            emit(Update(current, chat))
                        }
                    } finally {
                        connected.compareAndSet(current, null)
                    }
                    delay(backoff)
                    backoff = (backoff * 2).coerceAtMost(30_000L)
                }
            } finally {
                connected.compareAndSet(current, null)
            }
        }
    }.shareIn(CoroutineScope(SupervisorJob() + Dispatchers.IO), SharingStarted.WhileSubscribed(1_500L))

    override fun updates(target: String): Flow<Unit> = channelFlow {
        val current = session ?: return@channelFlow
        val isList = target == current.key
        if (!isList && !target.startsWith("${current.key}:")) return@channelFlow
        val listener = launch {
            changes.collect { event ->
                if (event.owner === current && (isList || event.chat == null || target == "${current.key}:${event.chat}")) {
                    send(Unit)
                }
            }
        }
        send(Unit)
        val interval = if (isList) 15_000L else 4_000L
        var elapsed = 0L
        while (isActive && current === session) {
            delay(interval)
            elapsed += interval
            if (connected.value !== current || elapsed >= 60_000L) {
                send(Unit)
                elapsed = 0L
            }
        }
        listener.cancel()
    }.conflate()

    private suspend fun expire(current: Session) = lock.withLock {
        if (session === current) {
            store.clear()
            publish(null)
        }
    }
    private val Session.key get() = "oldchat:$userId"
    override fun owns(id: String) = id.startsWith("oldchat:")

    private fun publish(value: Session?) {
        sessions.value = value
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
            if (error.code == "UNAUTHORIZED") expire(current)
            throw error
        }
    }

    override fun access(owner: String) = object : com.yhchat.oldchat.api.OldAccess {
        override suspend fun <T> run(block: (OldChatApi, Session) -> T): T = request(owner) { block(api, it) }
        override suspend fun upload(uri: Uri): String {
            var id = 0L
            withPhotos(owner, listOf(uri), false) { _, ids -> id = ids.single() }
            return id.toString()
        }
    }

    override suspend fun profile(user: String, target: Long) = request(user) { api.social.profile(it, target) }

    private suspend fun withPhotos(user: String, photos: List<Uri>, avatar: Boolean,
                                   send: (Session, List<Long>) -> Unit) {
        val job = currentCoroutineContext()
        request(user) { account ->
            fun checkActive() {
                job.ensureActive()
                check(session === account) { "旧聊账号已切换" }
            }
            val ids = mutableListOf<Long>()
            for (uri in photos) {
                withUploadFile(context, uri, AttachmentKind.IMAGE, ::checkActive) { file, image ->
                    require(!avatar || file.length() <= 5L * 1024 * 1024) { "头像不能超过 5 MB" }
                    ids += api.uploadPhoto(account, file, image, ::checkActive)
                }
            }
            checkActive()
            send(account, ids)
        }
    }

    override suspend fun editProfile(user: String, name: String?, bio: String?, avatar: Uri?) =
        withPhotos(user, listOfNotNull(avatar), true) { account, ids -> api.social.edit(account, name, bio, ids.firstOrNull()) }

    override suspend fun moments(user: String, target: Long?, before: Long?, friendsOnly: Boolean) =
        request(user) { api.social.moments(it, target, before, friendsOnly) }

    override suspend fun post(user: String, body: String, photos: List<Uri>, visibility: Int) =
        withPhotos(user, photos, false) { account, ids -> api.social.post(account, body, ids, visibility) }

    override suspend fun like(user: String, moment: Moment) = request(user) { api.social.like(it, moment) }
    override suspend fun comment(user: String, id: Long, body: String, replyTo: Long?) =
        request(user) { api.social.comment(it, id, body, replyTo) }
    override suspend fun removeMoment(user: String, moment: Moment) = request(user) { api.social.remove(it, moment) }

    override suspend fun conversations(user: String) = request(user) { account ->
        val dialogs = api.dialogs(account)
        val friends = if (dialogs.any { !it.group }) api.dialogFriends(account) else emptyList()
        val byId = friends.associateBy { it.id }
        val byChat = friends.filter { it.chatId > 0 }.associateBy { it.chatId }
        val avatars = api.avatars(account, dialogs.map { it.avatar } + friends.map { it.avatar })
        dialogs.map { dialog ->
            val peer = if (dialog.group) null else byId[dialog.peer] ?: byChat[dialog.id]
            Conversation(chatId = "$user:${dialog.id}", chatType = if (dialog.group) 2 else 1,
                name = dialog.title, chatContent = dialog.preview, timestampMs = dialog.activityMs,
                timestamp = dialog.activityMs / 1000, unreadMessage = dialog.unread,
                at = if (dialog.mentioned) 1 else 0, avatarUrl = avatars[dialog.avatar].orEmpty().ifBlank { avatars[peer?.avatar.orEmpty()].orEmpty() },
                displayTag = peer?.takeIf { it.title.isNotBlank() }?.let {
                    com.yhchat.canary.data.model.MessageTag(it.id, it.title, it.color)
                },
                doNotDisturb = if (dialog.muted) 1 else 0)
        }
    }

    override suspend fun createGroup(user: String, name: String, isPublic: Boolean) = request(user) { account ->
        api.createGroup(account, name, isPublic)?.let { "$user:$it" }
    }

    override suspend fun contacts(user: String) = request(user) { account ->
        val people = api.friends(account)
        val groups = api.dialogs(account).filter { it.group }
        val avatars = api.avatars(account, people.map { it.avatar } + groups.map { it.avatar })
        val friends = people.map {
            val target = if (it.chatId > 0) "$user:${it.chatId}" else "$user:peer:${it.id}"
            Contact(target, it.name, avatars[it.avatar].orEmpty(), providerPeer = it.id)
        }
        friends + groups.map {
            Contact("$user:${it.id}", it.title, avatars[it.avatar].orEmpty(), chatType = 2)
        }
    }

    override suspend fun resolveChat(user: String, contact: Contact) = request(user) { account ->
        if (!contact.chatId.startsWith("$user:peer:")) contact.chatId else {
            val friend = Friend(contact.chatId.numericId(), contact.name, contact.avatarUrl, 0)
            "$user:${api.openDirect(account, friend).id}"
        }
    }

    private fun List<Message>.toChatMessages(chat: String, type: Int, account: Session): List<ChatMessage> {
        val avatars = api.avatars(account, map { it.avatar })
        return map { it.toChatMessage(chat, type, account.userId, avatars[it.avatar].orEmpty()) }
    }

    private fun String.sequenceIn(chat: String): Long {
        val seq = numericId()
        require(seq > 0 && this == "$chat:$seq") { "消息不属于当前会话" }
        return seq
    }

    override suspend fun history(chat: String, type: Int, before: String?) = request(chat) { account ->
        val anchor = before?.sequenceIn(chat) ?: 0L
        api.history(account, chat.numericId(), anchor).filter { anchor == 0L || it.seq < anchor }
            .toChatMessages(chat, type, account)
    }

    override suspend fun refreshAttachments(chat: String, type: Int, sequences: List<Long>) = request(chat) { account ->
        api.refreshMedia(account, chat.numericId(), sequences).toChatMessages(chat, type, account)
    }

    override suspend fun findMessage(chat: String, type: Int, messageId: String) = request(chat) { account ->
        val seq = messageId.sequenceIn(chat)
        require(seq < Long.MAX_VALUE)
        api.history(account, chat.numericId(), seq + 1).filter { it.seq == seq }
            .toChatMessages(chat, type, account).firstOrNull()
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
}

internal fun Message.toChatMessage(chat: String, chatType: Int, self: Long, avatarUrl: String = avatar): ChatMessage {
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
        sender = MessageSender("oldchat:$senderId", 1, name, avatarUrl,
            tag = title.takeIf { it.isNotBlank() }?.let {
                listOf(com.yhchat.canary.data.model.MessageTag(senderId, it, titleColor.ifBlank { "#526CAB" }))
            }),
        direction = if (senderId == self) "right" else "left", sendTime = createdMs,
        msgDeleteTime = if (deleted) 0L else null, quoteMsgId = quote?.seq?.let { "$chat:$it" },
        contentType = displayType, content = content)
}
