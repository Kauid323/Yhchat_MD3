package com.yhchat.oldchat.api

import com.yhchat.oldchat.Rpc
import com.yhchat.oldchat.RpcException
import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom

class Session(val token: String, val userId: Long, val name: String) {
    internal val links = MediaLinks()
    @Volatile internal var friendSnapshot: Pair<Long, List<Friend>>? = null
}

data class Dialog(
    val id: Long, val title: String, val group: Boolean = false, val avatar: String = "",
    val preview: String = "", val activityMs: Long = 0, val unread: Int = 0,
    val mentioned: Boolean = false, val pinned: Boolean = false, val muted: Boolean = false,
    val memberCount: Int = 0, val folded: Boolean = false, val topSeq: Long = 0, val peer: Long = 0
)

data class Friend(val id: Long, val name: String, val avatar: String, val chatId: Long,
                  val title: String = "", val color: String = "")

data class Quote(val seq: Long?, val senderId: Long, val name: String, val text: String, val kind: String = "text")

// OldChat v2 quotes are embedded in the body of an ordinary text message.
private fun String.quoteBody(): JSONObject? {
    if (!trimStart().startsWith('{') || !contains("\"quote\"")) return null
    return runCatching { JSONObject(this) }.getOrNull()?.takeIf {
        it.optJSONObject("quote") != null && it.opt("text") is String
    }
}

private fun JSONObject.parseQuote(chatId: Long): Quote {
    val kind = text("type").ifBlank { text("media_kind") }
    val recalled = optBoolean("recalled") || kind == "recall" || text("text").trim() in setOf("消息已撤回", "原消息已撤回")
    val seq = text("id").removePrefix("$chatId:").toLongOrNull()?.takeIf {
        !recalled && it > 0 && text("id") == "$chatId:$it"
    }
    val preview = if (recalled) "原消息已撤回" else text("text").ifBlank {
        when (kind) {
            "image" -> "[图片]"
            "voice" -> "[语音]"
            "video" -> "[视频]"
            "file", "resource" -> "[文件]"
            "red_packet" -> "[红包]"
            "card" -> "[名片]"
            "miniapp" -> "[小程序]"
            else -> "[原消息]"
        }
    }
    return Quote(seq, optLong("from_uid"), text("from_name").ifBlank { text("from_uid") }, preview, kind.ifBlank { "text" })
}

data class Message(
    val seq: Long, val senderId: Long, val name: String, val avatar: String,
    val createdMs: Long, val type: Int, val body: String, val deleted: Boolean,
    val quote: Quote? = null, val media: Media? = null,
    val title: String = "", val titleColor: String = ""
) {
    val displayText: String get() = if (deleted) "[消息已撤回]" else when (type) {
        1, 6 -> body
        2 -> "[图片]"
        3 -> "[语音]"
        4 -> "[文件]"
        5 -> "[红包]"
        7 -> "[名片]"
        8 -> "[小程序]"
        9 -> "[视频]"
        else -> "[暂不支持的消息]"
    }
}

internal fun JSONObject.text(key: String) = if (isNull(key)) "" else optString(key)
internal fun JSONObject.name() = text("nickname").ifBlank { text("display_name") }.ifBlank { text("username") }
internal fun JSONObject.avatarRef() = text("avatar_url").ifBlank { text("avatar") }.ifBlank {
    optLong("avatar_media_id").takeIf { it > 0 }?.let { "ocmedia://pub/$it/orig" }.orEmpty()
}
internal fun JSONObject.rows(key: String): List<JSONObject> {
    val array = optJSONArray(key) ?: return emptyList()
    return (0 until array.length()).mapNotNull { array.optJSONObject(it) }
}

class OldChatApi(internal val rpc: Rpc) {
    private val random = SecureRandom()
    val social = SocialApi(rpc)

    fun uploadPhoto(session: Session, file: java.io.File, image: Upload, checkActive: () -> Unit): Long {
        require(image.kind == MediaKind.IMAGE)
        return rpc.uploadMedia(session, file, image) { checkActive() }
    }

    fun login(identifier: String, password: String, model: String, os: String): Session {
        val result = rpc.call("auth.login", JSONObject().put("username", identifier.trim())
            .put("password", password).put("model", model).put("os_version", os)
            .put("client_version", "1.0.0-ocnext"), null)
        val token = result.text("token").ifBlank { result.text("access_token") }
        val user = result.optJSONObject("user") ?: result
        val id = user.optLong("user_id", user.optLong("uid"))
        if (token.isBlank() || id <= 0) throw RpcException("BAD_LOGIN", "旧聊登录响应缺少账号或凭据")
        return Session(token, id, user.name().ifBlank { identifier.trim() })
    }

    fun avatars(session: Session, values: List<String>) = session.links.avatars(rpc, session, values)

    fun createGroup(session: Session, name: String, isPublic: Boolean): Long? {
        require(name.isNotBlank()) { "请输入群聊名称" }
        val params = JSONObject().put("title", name.trim()).put("member_ids", JSONArray())
        if (isPublic) params.put("discoverable", true)
        val result = rpc.call("chats.createGroup", params, session.token)
        // Some servers only acknowledge creation. Never retry or guess by non-unique title.
        return (result.optJSONObject("chat") ?: result).optLong("chat_id").takeIf { it > 0 }
    }

    fun dialogs(session: Session): List<Dialog> = rpc.call("dialogs.get",
        JSONObject().put("since_ms", 0).put("limit", 200), session.token
    ).rows("dialogs").mapNotNull { row ->
        val id = row.optLong("chat_id").takeIf { it > 0 } ?: return@mapNotNull null
        val preview = row.text("last_preview")
        Dialog(id, row.text("title").ifBlank { id.toString() }, row.optInt("type") == 2,
            row.avatarRef(), preview.quoteBody()?.text("text") ?: preview, row.optLong("activity_ms"),
            row.optInt("unread").coerceIn(0, 9999), row.optInt("mentions") > 0,
            row.optBoolean("pinned"), row.optBoolean("muted"), row.optInt("member_count"),
            row.optBoolean("folded"), row.optLong("top_seq"), row.optLong("peer_user_id"))
    }.distinctBy { it.id }.sortedWith(compareByDescending<Dialog> { it.pinned }.thenByDescending { it.activityMs })

    fun friends(session: Session): List<Friend> = rpc.call("friends.list", JSONObject(), session.token)
        .rows("friends").mapNotNull { row ->
            val user = row.optJSONObject("user") ?: row
            val id = user.optLong("user_id", user.optLong("uid")).takeIf { it > 0 } ?: return@mapNotNull null
            val name = row.text("remark").ifBlank { user.name() }.ifBlank { id.toString() }
            Friend(id, name, user.avatarRef(), row.optLong("chat_id"), user.text("title").ifBlank { user.text("user_title") }, user.text("title_color"))
        }.distinctBy { it.id }

        .also { session.friendSnapshot = System.nanoTime() to it }

    fun dialogFriends(session: Session): List<Friend> {
        val previous = session.friendSnapshot
        if (previous != null && System.nanoTime() - previous.first < 120_000_000_000L) return previous.second
        return try { friends(session) } catch (e: RpcException) {
            if (e.code == "UNAUTHORIZED") throw e
            previous?.second.orEmpty()
        } catch (_: java.io.IOException) { previous?.second.orEmpty() }
    }

    fun openDirect(session: Session, friend: Friend): Dialog {
        val id = if (friend.chatId > 0) friend.chatId else rpc.call("chats.openDirect",
            JSONObject().put("peer_user_id", friend.id), session.token).getJSONObject("chat").getLong("chat_id")
        if (id <= 0) throw RpcException("BAD_CHAT", "无法打开旧聊会话")
        return Dialog(id, friend.name, avatar = friend.avatar)
    }

    fun history(session: Session, chatId: Long, before: Long = 0): List<Message> {
        val params = JSONObject().put("chat_id", chatId).put("dir", "before").put("limit", PAGE_SIZE)
        if (before > 0) params.put("anchor_seq", before)
        val result = rpc.call("messages.getHistory", params, session.token)
        return parsePage(session, chatId, result)
    }

    internal fun search(session: Session, chatId: Long, keyword: String, before: Long): List<Message> {
        val params = JSONObject().put("chat_id", chatId).put("keyword", keyword)
            .put("before_seq", before).put("limit", 30).put("link_only", false)
        return parsePage(session, chatId, rpc.call("messages.search", params, session.token))
    }

    private fun parsePage(session: Session, chatId: Long, result: JSONObject): List<Message> {
        val users = result.rows("users").associateBy { it.optLong("user_id") }
        val members = result.rows("members").associateBy { it.optLong("user_id") }
        val messages = result.rows("messages").mapNotNull { row ->
            val item = row.optJSONObject("message") ?: row
            val seq = item.optLong("seq")
            if (seq <= 0 || item.optLong("chat_id", chatId) != chatId) return@mapNotNull null
            val sender = item.optLong("sender_id")
            val user = users[sender] ?: row.optJSONObject("sender") ?: item.optJSONObject("sender")
            val name = members[sender]?.text("group_nick").orEmpty().ifBlank { user?.name().orEmpty() }.ifBlank { if (sender == session.userId) session.name else sender.toString() }
            val time = item.optLong("created_at")
            val deleted = item.optBoolean("deleted")
            val type = item.optInt("type", 1)
            val raw = if (deleted) "" else item.text("body")
            val envelope = if (type == 1) raw.quoteBody() else null
            Message(seq, sender, name, user?.avatarRef().orEmpty(),
                if (time in 1..9999999999L) time * 1000 else time, type,
                envelope?.text("text") ?: raw, deleted, envelope?.optJSONObject("quote")?.parseQuote(chatId),
                if (deleted) null else item.parseMedia(type, raw),
                members[sender]?.text("group_title").orEmpty().ifBlank { user?.text("title").orEmpty() }
                    .ifBlank { item.text("sender_title") }.ifBlank { item.text("from_title") },
                user?.text("title_color").orEmpty().ifBlank { item.text("title_color") }.ifBlank { item.text("sender_title_color") })
        }.distinctBy { it.seq }.sortedByDescending { it.seq }
        session.links.retain(chatId, messages)
        return session.links.resolve(rpc, session, chatId, messages)
    }

    fun refreshMedia(session: Session, chatId: Long, sequences: List<Long>): List<Message> {
        val visible = session.links.visible(chatId, sequences)
        return session.links.resolve(rpc, session, chatId, visible).filter { it.media?.url != null }
    }

    fun sendMedia(session: Session, chatId: Long, file: java.io.File, media: Upload, progress: (Float) -> Unit) {
        require(chatId > 0)
        val id = rpc.uploadMedia(session, file, media, progress)
        progress(0.98f)
        val params = media.messageParams(chatId, id, file.length())
            .put("random_id", (random.nextLong() and Long.MAX_VALUE).coerceAtLeast(1))
        rpc.call("messages.send", params, session.token)
        progress(1f)
    }

    fun send(session: Session, chatId: Long, text: String, quote: Quote? = null, mentions: List<Long> = emptyList()) {
        require(chatId > 0 && text.isNotBlank())
        require(mentions.all { it > 0 })
        val body = if (quote == null) text else {
            val seq = requireNotNull(quote.seq)
            require(seq > 0 && quote.senderId > 0)
            val ref = JSONObject().put("id", "$chatId:$seq").put("from_uid", quote.senderId.toString())
                .put("from_name", quote.name).put("type", quote.kind).put("text", quote.text)
            JSONObject().put("v", 2).put("text", text).put("quote", ref).toString()
        }
        val id = (random.nextLong() and Long.MAX_VALUE).coerceAtLeast(1)
        val params = JSONObject().put("chat_id", chatId).put("random_id", id).put("type", 1).put("body", body)
        if (mentions.isNotEmpty()) params.put("mentions", JSONArray(mentions.distinct()))
        rpc.call("messages.send", params, session.token)
    }

    fun recall(session: Session, chatId: Long, seq: Long) {
        require(chatId > 0 && seq > 0)
        rpc.call("messages.delete", JSONObject().put("chat_id", chatId).put("seq", seq), session.token)
    }

    fun setMuted(session: Session, dialog: Dialog, muted: Boolean) {
        require(dialog.id > 0)
        rpc.call("dialogs.setSettings", JSONObject().put("chat_id", dialog.id).put("muted", muted)
            .put("mute_until", 0L).put("folded", dialog.folded), session.token)
    }

    fun read(session: Session, chatId: Long, seq: Long) {
        rpc.call("messages.read", JSONObject().put("chat_id", chatId).put("max_seq", seq), session.token)
    }

    fun logout(session: Session) {
        rpc.call("auth.logout", JSONObject(), session.token)
    }

    companion object { const val PAGE_SIZE = 30 }
}
