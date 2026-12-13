package com.yhchat.canary.messaging

import com.yhchat.canary.data.model.ChatMessage
import com.yhchat.canary.data.model.Conversation
import com.yhchat.canary.ui.contacts.Contact
import kotlinx.coroutines.flow.StateFlow

enum class AttachmentKind { IMAGE, VIDEO, VOICE, FILE }

/** Safe for quotes and clipboard actions: never include temporary download URLs. */
internal fun ChatMessage.attachmentPreview(): String = when (contentType) {
    2 -> "[图片]"
    4 -> "[文件] ${content.fileName.orEmpty()}".trimEnd()
    10 -> "[视频]"
    11 -> "[语音]"
    else -> content.text.orEmpty()
}

/** A secondary service owns its credentials and exposes only display models to the app. */
interface ChatProvider {
    val account: StateFlow<String?>
    fun owns(id: String): Boolean
    suspend fun restore()
    suspend fun login(identifier: String, password: String)
    suspend fun logout()
    suspend fun conversations(user: String): List<Conversation>
    suspend fun contacts(user: String): List<Contact>
    suspend fun resolveChat(user: String, contact: Contact): String
    suspend fun history(chat: String, type: Int, before: String?): List<ChatMessage>
    suspend fun refreshAttachments(chat: String, type: Int, sequences: List<Long>): List<ChatMessage>
    suspend fun findMessage(chat: String, type: Int, messageId: String): ChatMessage?
    suspend fun send(chat: String, text: String, quote: ChatMessage? = null, mentions: List<String> = emptyList())
    suspend fun sendAttachment(chat: String, uri: android.net.Uri, kind: AttachmentKind, progress: (Float) -> Unit)
    suspend fun recall(chat: String, message: ChatMessage)
    suspend fun setMuted(chat: String, muted: Boolean)
    suspend fun markConversationRead(chat: String)
    suspend fun markRead(chat: String, sequence: Long)
}
