package com.yhchat.canary.data.sync.upload

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import com.yhchat.canary.data.model.UploadSource
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

private const val MAX_VIDEO_BYTES = 500L * 1024 * 1024
private val partKey = Regex("[a-zA-Z0-9_.-]{1,240}")

/** Prepare a stable snapshot even for providers that only allow the URI to be read once. */
internal suspend fun <T> withPreparedFile(
    context: Context,
    uri: Uri,
    video: Boolean,
    use: suspend (UploadSource) -> T
): T = withContext(Dispatchers.IO) {
    val resolver = context.contentResolver
    val metadata = resolver.metadata(uri)
    if (video) checkVideoSize(metadata?.size ?: 0L)
    val name = metadata?.name?.takeIf { it.isNotBlank() }
        ?: uri.lastPathSegment?.let { segment ->
            if ('/' in segment) segment.substringAfterLast('/') else segment.substringAfterLast(':')
        }?.takeIf { it.isNotBlank() }
        ?: if (video) "video_${System.currentTimeMillis()}.mp4" else "file_${System.currentTimeMillis()}"
    val extension = extensionOf(name, video)
    val mime = optionalMetadata { resolver.getType(uri) }?.takeIf { it.isNotBlank() } ?: mimeOf(extension, video)
    ensureActive()
    // Never create or delete a cache path derived from the provider's name or a shared hash.
    val snapshot = File.createTempFile("attachment_", ".tmp", context.cacheDir)
    try {
        val digest = checkNotNull(resolver.openInputStream(uri)) { "无法读取文件" }.use { input ->
            snapshot.outputStream().use { output -> input.md5(output, video) }
        }
        ensureActive()
        val key = if (video) "$digest.$extension" else "disk/$digest.$extension"
        use(UploadSource(snapshot, key, name, mime))
    } finally {
        snapshot.delete()
    }
}

/** Both split protocols own their files. Do not copy, rename or remove them here. */
internal suspend fun <T> withPreparedPart(
    file: File,
    resourceKey: String?,
    use: suspend (UploadSource) -> T
): T = withContext(Dispatchers.IO) {
    require(resourceKey == null || partKey.matches(resourceKey)) { "无效的上传资源 key" }
    check(file.isFile && file.canRead()) { "无法读取分块文件" }
    val extension = extensionOf(file.name, video = false)
    // Rickkobe uses its own SHA-256 part name; the manifest format uses ordinary disk keys.
    val key = resourceKey ?: "disk/${file.inputStream().use { it.md5() }}.$extension"
    ensureActive()
    use(UploadSource(file, key, file.name, mimeOf(extension, video = false)))
}

private data class Metadata(val name: String?, val size: Long?)

// Stream-only providers can reject column queries even when openInputStream works.
private inline fun <T> optionalMetadata(read: () -> T?): T? = try {
    read()
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (_: RuntimeException) {
    null
}

private fun ContentResolver.metadata(uri: Uri): Metadata? {
    if (uri.scheme != ContentResolver.SCHEME_CONTENT) return null
    return optionalMetadata {
        query(uri, null, null, null, null)?.use {
            if (!it.moveToFirst()) return@use null
            val name = it.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            val size = it.getColumnIndex(OpenableColumns.SIZE)
            Metadata(
                if (name >= 0) it.getString(name) else null,
                if (size >= 0 && !it.isNull(size)) it.getString(size)?.toLongOrNull() else null
            )
        }
    }
}

private fun extensionOf(name: String, video: Boolean): String =
    name.substringAfterLast('.', "").takeIf { suffix ->
        suffix.isNotBlank() && suffix.none { it.isISOControl() || it in "/\\?#" }
    } ?: if (video) "mp4" else "dat"

private fun mimeOf(extension: String, video: Boolean): String =
    MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension.lowercase())
        ?: if (video) "video/mp4" else "application/octet-stream"

private fun checkVideoSize(bytes: Long) {
    require(bytes <= MAX_VIDEO_BYTES) { "视频文件过大，请选择小于500MB的视频" }
}

private suspend fun InputStream.md5(output: OutputStream? = null, video: Boolean = false): String {
    val coroutine = currentCoroutineContext()
    val digest = MessageDigest.getInstance("MD5")
    val buffer = ByteArray(64 * 1024)
    var size = 0L
    while (true) {
        coroutine.ensureActive()
        val count = read(buffer)
        if (count < 0) break
        size += count
        if (video) checkVideoSize(size)
        digest.update(buffer, 0, count)
        output?.write(buffer, 0, count)
    }
    return digest.digest().joinToString("") { "%02x".format(it) }
}
