package com.yhchat.oldchat.api

import com.yhchat.oldchat.Rpc
import com.yhchat.oldchat.RpcException
import com.yhchat.oldchat.wire.OLDCHAT_ORIGIN
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import kotlin.io.encoding.Base64

/** Only media IDs from the authenticated message are resolved. The body is display metadata. */
data class Media(
    val id: Long, val fileName: String, val size: Long?, val durationMs: Long,
    val width: Int, val height: Int, val url: String? = null
)

enum class MediaKind(val code: Int) { IMAGE(2), VOICE(3), FILE(4), VIDEO(9) }

data class Upload(
    val kind: MediaKind, val name: String, val mime: String,
    val width: Int = 0, val height: Int = 0, val durationMs: Long = 0
)

private fun String.safeName() = substringAfterLast('/').substringAfterLast('\\')
    .filterNot { it.isISOControl() }.trim().take(160).takeUnless { it.isBlank() || it == "." || it == ".." } ?: "文件"

internal fun JSONObject.parseMedia(type: Int, body: String): Media? {
    if (type !in setOf(2, 3, 4, 9)) return null
    val id = optLong("media_id").takeIf { it > 0 } ?: return null
    val extra = optJSONObject("ext")?.optJSONObject("extra") ?: optJSONObject("extra")
    val parsed = if (body.trimStart().startsWith('{')) runCatching { JSONObject(body) }.getOrNull() else null
    val meta = parsed?.optJSONObject("video") ?: parsed
    val name = meta?.optString("file_name").orEmpty().ifBlank { meta?.optString("name").orEmpty() }
        .ifBlank { body.lineSequence().map { it.trim() }.firstOrNull { it.startsWith("文件:") || it.startsWith("文件：") }?.drop(3).orEmpty() }
    val size = meta?.optLong("size_bytes", meta.optLong("size"))?.takeIf { it > 0 }
    val duration = extra?.optLong("duration_ms")?.takeIf { it > 0 } ?: meta?.optLong("duration_ms") ?: 0L
    fun dimension(key: String, fallback: String) = (extra?.optInt(key)?.takeIf { it > 0 }
        ?: meta?.optInt(fallback) ?: 0).takeIf { it in 1..20000 } ?: 0
    return Media(id, name.safeName(), size, duration.coerceIn(0L, Int.MAX_VALUE.toLong()),
        dimension("w", "width"), dimension("h", "height"))
}

private data class MediaKey(val chat: Long, val id: Long, val kind: String = "orig")

private fun String.avatarKey(): MediaKey? {
    toLongOrNull()?.takeIf { it > 0 }?.let { return MediaKey(0, it) }
    if (!startsWith("ocmedia://")) return null
    val parts = removePrefix("ocmedia://").split('/')
    val chat = if (parts[0] == "pub" || parts[0] == "id") 0L else parts[0].toLongOrNull()?.takeIf { it >= 0 } ?: return null
    val id = parts.getOrNull(1)?.toLongOrNull()?.takeIf { it > 0 } ?: return null
    val kind = parts.getOrNull(2).orEmpty().ifBlank { "orig" }
    return MediaKey(chat, id, kind)
}

private fun String.avatarUrl(): String {
    val path = removePrefix("/")
    val url = when (path.substringBefore('/')) {
        "avatars", "media", "covers", "uploads", "oss", "v1" -> {
            val key = when {
                path.startsWith("v1/uploads/") -> path.removePrefix("v1/uploads/")
                path.startsWith("uploads/") -> path.removePrefix("uploads/")
                path.startsWith("oss/") -> path.removePrefix("oss/")
                path.startsWith("v1/") -> return (OLDCHAT_ORIGIN + "/" + path).toHttpUrlOrNull()?.toString().orEmpty()
                else -> path
            }
            "https://ocf.oss-cn-shanghai.aliyuncs.com/$key"
        }
        else -> if (startsWith('/') && !startsWith("//")) OLDCHAT_ORIGIN + this else this
    }
    return url.toHttpUrlOrNull()?.takeIf { it.username.isEmpty() && it.password.isEmpty() }?.toString().orEmpty()
}

private class Link(val url: String?, val expiry: Long)

/** One bounded cache per login. Ignore incomplete URL results without losing the text history. */
internal class MediaLinks {
    private val cache = linkedMapOf<MediaKey, Link>()

    // Older pages can outlive the signed links. Keep only attachment metadata, never message bodies.
    private val attachments = linkedMapOf<Pair<Long, Long>, Message>()

    fun retain(chat: Long, rows: List<Message>) = synchronized(attachments) {
        for (row in rows) {
            val key = chat to row.seq
            if (row.media == null || row.deleted) attachments.remove(key)
            else attachments[key] = row.copy(body = "", quote = null)
        }
        while (attachments.size > 1024) attachments.remove(attachments.keys.first())
    }

    fun visible(chat: Long, sequences: List<Long>): List<Message> = synchronized(attachments) {
        sequences.mapNotNull { attachments[chat to it] }
    }

    fun resolve(rpc: Rpc, account: Session, chat: Long, rows: List<Message>): List<Message> {
        val keys = rows.mapNotNull { it.media?.let { media -> MediaKey(chat, media.id) } }
        val links = fetch(rpc, account, keys)
        return rows.map { row ->
            val media = row.media ?: return@map row
            row.copy(media = media.copy(url = links[MediaKey(chat, media.id)]))
        }
    }

    fun avatars(rpc: Rpc, account: Session, values: List<String>): Map<String, String> {
        val keys = values.distinct().associateWith { it.trim().avatarKey() }
        val urls = fetch(rpc, account, keys.values.filterNotNull())
        return keys.mapValues { (raw, key) -> if (key == null) raw.trim().avatarUrl() else urls[key].orEmpty() }
    }

    private fun fetch(rpc: Rpc, account: Session, keys: List<MediaKey>): Map<MediaKey, String?> {
        if (keys.isEmpty()) return emptyMap()
        val now = System.currentTimeMillis()
        val results = synchronized(cache) {
            keys.distinct().filter { (cache[it]?.expiry ?: 0L) > now }.associateWith { cache[it]?.url }.toMutableMap()
        }
        val groups = keys.distinct().filterNot { it in results }.groupBy { it.chat to it.kind }
        for ((scope, group) in groups) for (batch in group.chunked(50)) {
            val (chat, kind) = scope
            val missing = batch.map { it.id }
            val items = JSONArray()
            missing.forEach { items.put(JSONObject().put("media_id", it).put("kind", kind)) }
            val links = try {
                rpc.call("media.getUrls", JSONObject().put("chat_id", chat).put("items", items), account.token)
                    .optJSONArray("urls")
            } catch (e: RpcException) {
                if (e.code == "UNAUTHORIZED") throw e
                null
            } catch (_: java.io.IOException) { null }
            if (links != null) for (index in 0 until links.length()) {
                val row = links.optJSONObject(index) ?: continue
                val id = row.optLong("media_id", missing.singleOrNull() ?: 0L)
                if (id !in missing || row.optString("kind").ifBlank { kind } != kind) continue
                val url = sequenceOf("url", "fallback_url").mapNotNull { key ->
                    val raw = row.optString(key).trim()
                    val absolute = if (raw.startsWith('/') && !raw.startsWith("//")) OLDCHAT_ORIGIN + raw else raw
                    absolute.toHttpUrlOrNull()?.takeIf { it.username.isEmpty() && it.password.isEmpty() }
                }.firstOrNull()?.toString() ?: continue
                val ttl = row.optLong("ttl_ms").takeIf { it > 0 } ?: row.optLong("expires_at", now + 240_000L) - now
                val expiry = now + ttl.coerceIn(0L, 3_600_000L)
                synchronized(cache) {
                    cache[MediaKey(chat, id, kind)] = Link(url, expiry - minOf(30_000L, ttl.coerceAtLeast(0L) / 4))
                }
            }
            synchronized(cache) {
                for (id in missing) {
                    if ((cache[MediaKey(chat, id, kind)]?.expiry ?: 0L) <= now) {
                        cache[MediaKey(chat, id, kind)] = Link(null, now + 30_000L)
                    }
                }
                batch.forEach { results[it] = cache[it]?.url }
                while (cache.size > 512) cache.remove(cache.keys.first())
            }
        }
        return results
    }
}

/** Proxy mode keeps all chunks inside the same encrypted RPC transport as messages. */
internal fun Rpc.uploadMedia(session: Session, file: File, upload: Upload, progress: (Float) -> Unit): Long {
    val size = file.length()
    require(size > 0) { "无法发送空文件" }
    val md5 = MessageDigest.getInstance("MD5")
    val sha = MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(512 * 1024)
    file.inputStream().use { input ->
        var read = 0L
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            md5.update(buffer, 0, count)
            sha.update(buffer, 0, count)
            read += count
            progress(0.1f * read / size)
        }
    }
    fun MessageDigest.hex() = digest().joinToString("") { (it.toInt() and 255).toString(16).padStart(2, '0') }
    val params = JSONObject().put("md5", md5.hex()).put("sha256", sha.hex()).put("size", size)
        .put("filename", upload.name.safeName()).put("mime", upload.mime).put("transport", "proxy")
    val init = call("media.uploadInit", params, session.token)
    if (init.optBoolean("exists") && init.optLong("media_id") > 0) return init.getLong("media_id")
    val id = init.optString("upload_id")
    check(id.isNotBlank() && id != "null" && init.optString("mode", "proxy") == "proxy") { "旧聊未提供分片上传通道" }
    java.io.DataInputStream(file.inputStream()).use { input ->
        var offset = 0L
        while (offset < size) {
            val length = minOf(buffer.size.toLong(), size - offset).toInt()
            input.readFully(buffer, 0, length)
            progress(0.1f + 0.85f * offset / size)
            val chunk = JSONObject().put("upload_id", id).put("offset", offset)
                .put("data_b64", Base64.encode(buffer, 0, length))
            call("media.uploadChunk", chunk, session.token)
            offset += length
        }
    }
    progress(0.95f)
    return call("media.uploadComplete", JSONObject().put("upload_id", id), session.token)
        .optLong("media_id").takeIf { it > 0 } ?: error("旧聊未返回媒体编号")
}

internal fun Upload.messageParams(chat: Long, id: Long, size: Long): JSONObject {
    val extra = JSONObject()
    if (width > 0 && height > 0) extra.put("w", width).put("h", height)
    if (durationMs > 0) extra.put("duration_ms", durationMs)
    val filename = name.safeName()
    val body = when (kind) {
        MediaKind.IMAGE, MediaKind.VOICE -> ""
        MediaKind.FILE -> JSONObject().put("file_name", filename).put("size_bytes", size).toString()
        MediaKind.VIDEO -> JSONObject().put("text", "[视频] $filename").put("video", JSONObject()
            .put("media_id", id).put("duration_ms", durationMs).put("width", width).put("height", height)
            .put("size", size).put("file_name", filename).put("mime", mime)).toString()
    }
    return JSONObject().put("chat_id", chat).put("type", kind.code).put("media_id", id).put("body", body)
        .also { if (extra.length() > 0) it.put("extra", extra) }
}
