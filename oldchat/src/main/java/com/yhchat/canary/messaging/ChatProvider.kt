package com.yhchat.canary.messaging

import com.yhchat.canary.data.model.ChatMessage
import com.yhchat.canary.data.model.Conversation
import com.yhchat.canary.data.model.Contact
import kotlinx.coroutines.flow.StateFlow
import android.net.Uri
import com.yhchat.oldchat.api.Moment
import com.yhchat.oldchat.api.SocialProfile

enum class AttachmentKind { IMAGE, VIDEO, VOICE, FILE }

/** Safe for quotes and clipboard actions: never include temporary download URLs. */
fun ChatMessage.attachmentPreview(): String = when (contentType) {
    2 -> "[图片]"
    4 -> "[文件] ${content.fileName.orEmpty()}".trimEnd()
    10 -> "[视频]"
    11 -> "[语音]"
    else -> content.text.orEmpty()
}

/** A secondary service owns its credentials and exposes only display models to the app. */
interface ChatProvider {
    fun access(owner: String): com.yhchat.oldchat.api.OldAccess
    val account: StateFlow<String?>
    fun updates(target: String): kotlinx.coroutines.flow.Flow<Unit>
    fun owns(id: String): Boolean
    suspend fun restore()
    suspend fun login(identifier: String, password: String)
    suspend fun logout()
    suspend fun profile(user: String, target: Long): SocialProfile
    suspend fun editProfile(user: String, name: String?, bio: String?, avatar: Uri?)
    suspend fun moments(user: String, target: Long?, before: Long?, friendsOnly: Boolean): List<Moment>
    suspend fun post(user: String, body: String, photos: List<Uri>, visibility: Int)
    suspend fun like(user: String, moment: Moment): Moment
    suspend fun comment(user: String, id: Long, body: String, replyTo: Long?)
    suspend fun removeMoment(user: String, moment: Moment)
    suspend fun conversations(user: String): List<Conversation>
    suspend fun createGroup(user: String, name: String, isPublic: Boolean): String?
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
