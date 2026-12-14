package com.yhchat.oldchat.api

import com.yhchat.oldchat.Rpc
import org.json.JSONArray
import org.json.JSONObject

data class SocialProfile(
    val id: Long, val name: String, val username: String, val code: String,
    val avatar: String, val cover: String, val title: String, val bio: String, val friend: Boolean,
    val streak: Int = 0, val titleColor: String = ""
)

data class MomentComment(val userId: Long, val name: String, val replyTo: String, val body: String)

data class Moment(
    val id: Long, val authorId: Long, val name: String, val avatar: String,
    val body: String, val images: List<String>, val timeMs: Long, val visibility: Int,
    val liked: Boolean, val likes: Int, val commentCount: Int, val comments: List<MomentComment>
)

class SocialApi internal constructor(private val rpc: Rpc) {
    fun profile(session: Session, target: Long): SocialProfile {
        require(target > 0)
        val result = if (target == session.userId) rpc.call("users.me", JSONObject(), session.token)
            else rpc.call("users.profile", JSONObject().put("user_id", target), session.token)
        val user = result.optJSONObject("user") ?: result
        check(user.optLong("user_id", user.optLong("uid", target)) == target) { "旧聊资料不匹配" }
        val avatar = user.avatarRef().ifBlank { result.avatarRef() }
        val cover = user.text("cover_url").ifBlank { result.text("cover_url") }
        val urls = session.links.avatars(rpc, session, listOf(avatar, cover))
        return SocialProfile(target, user.name().ifBlank { target.toString() }, user.text("username"),
            user.text("uid_code").ifBlank { user.text("ncuid") }, urls[avatar].orEmpty(), urls[cover].orEmpty(),
            user.text("title").ifBlank { user.text("user_title") }, user.text("bio").ifBlank { user.text("signature") },
            result.optBoolean("is_friend", user.optBoolean("is_friend")),
            result.optInt("checkin_streak", user.optInt("checkin_streak")).coerceAtLeast(0), user.text("title_color"))
    }

    fun edit(session: Session, name: String?, bio: String?, avatar: Long?) {
        val params = JSONObject()
        if (name != null) {
            require(name.isNotBlank()) { "昵称不能为空" }
            params.put("nickname", name.trim())
        }
        if (bio != null) params.put("bio", bio)
        if (avatar != null) params.put("avatar_url", "ocmedia://pub/$avatar/orig")
        rpc.call("users.updateProfile", params, session.token)
    }

    fun moments(session: Session, target: Long?, before: Long?, friendsOnly: Boolean): List<Moment> {
        val params = JSONObject().put("limit", 20)
        if (target != null) params.put("user_id", target) else if (friendsOnly) params.put("scope", "friends")
        if (before != null) params.put("before_id", before)
        val method = if (target == null) "moments.feed" else "moments.user"
        val rows = rpc.call(method, params, session.token).rows("moments").mapNotNull { row ->
            val id = row.optLong("id").takeIf { it > 0 && (before == null || it < before) } ?: return@mapNotNull null
            val author = row.optJSONObject("author") ?: row
            val uid = author.optLong("user_id", row.optLong("user_id"))
            val time = row.optLong("created_at")
            val comments = row.rows("comments").map { comment ->
                val from = comment.optJSONObject("author") ?: comment
                MomentComment(from.optLong("user_id"), from.name().ifBlank { comment.text("author_name").ifBlank { "用户" } },
                    comment.text("reply_to_name"), comment.text("body"))
            }
            val photos = row.optJSONArray("media_urls")
            val ids = row.optJSONArray("media_ids")
            val images = if (photos != null && photos.length() > 0) {
                List(photos.length()) { photos.optString(it) }
            } else if (ids != null) {
                List(ids.length()) { "ocmedia://pub/${ids.optLong(it)}/orig" }
            } else emptyList()
            val body = row.text("body").ifBlank {
                when {
                    row.has("video") -> "[视频]"
                    row.has("miniapp") -> "[小程序]"
                    else -> ""
                }
            }
            Moment(id, uid, author.name().ifBlank { row.text("author_name").ifBlank { uid.toString() } },
                author.avatarRef(), body, images, if (time in 1..9999999999L) time * 1000 else time,
                row.optInt("visibility"), row.optBoolean("liked"), row.optInt("like_count"),
                row.optInt("comment_count", comments.size), comments)
        }.distinctBy { it.id }
        val urls = session.links.avatars(rpc, session, rows.flatMap { it.images + it.avatar })
        return rows.map { row -> row.copy(avatar = urls[row.avatar].orEmpty(),
            images = row.images.mapNotNull { urls[it]?.takeIf(String::isNotBlank) }) }
    }

    fun post(session: Session, body: String, images: List<Long>, visibility: Int) {
        require(body.isNotBlank() || images.isNotEmpty()) { "请输入内容或选择图片" }
        require(visibility in 0..2 && images.size <= 9)
        val params = JSONObject().put("body", body.trim()).put("visibility", visibility)
        if (images.isNotEmpty()) params.put("media_ids", JSONArray(images))
        rpc.call("moments.create", params, session.token)
    }

    fun like(session: Session, moment: Moment): Moment {
        val result = rpc.call("moments.like", JSONObject().put("moment_id", moment.id), session.token)
        val liked = result.optBoolean("liked", !moment.liked)
        val delta = if (liked == moment.liked) 0 else if (liked) 1 else -1
        return moment.copy(liked = liked, likes = result.optInt("like_count", moment.likes + delta).coerceAtLeast(0))
    }

    fun comment(session: Session, id: Long, body: String, replyTo: Long?) {
        require(id > 0 && body.isNotBlank())
        val params = JSONObject().put("moment_id", id).put("body", body.trim())
        if (replyTo != null && replyTo > 0) params.put("reply_to_user_id", replyTo)
        rpc.call("moments.comment", params, session.token)
    }

    fun remove(session: Session, moment: Moment) {
        require(moment.authorId == session.userId) { "只能删除自己的动态" }
        rpc.call("moments.delete", JSONObject().put("moment_id", moment.id), session.token)
    }
}
