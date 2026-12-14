package com.yhchat.canary.messaging

import android.content.Context
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Environment
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import com.yhchat.oldchat.api.MediaKind
import com.yhchat.oldchat.api.Upload
import java.io.File

/** Snapshot picker content once, so the bytes hashed and uploaded are identical even for cloud documents. */
internal fun withUploadFile(
    context: Context, uri: Uri, kind: AttachmentKind, checkActive: () -> Unit,
    send: (File, Upload) -> Unit
) {
    val resolver = context.contentResolver
    val media = when (kind) {
        AttachmentKind.FILE -> MediaKind.FILE
        AttachmentKind.IMAGE -> MediaKind.IMAGE
        AttachmentKind.VOICE -> MediaKind.VOICE
        AttachmentKind.VIDEO -> MediaKind.VIDEO
    }
    val recording = if (uri.scheme == "file" && kind == AttachmentKind.VOICE) {
        val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_MUSIC), "voice").canonicalFile
        File(requireNotNull(uri.path)).canonicalFile.also {
            require(it.parentFile == dir && it.name.matches(Regex("voice_[0-9]+\\.m4a"))) { "无效的录音文件" }
        }
    } else null
    require(recording != null || uri.scheme == "content") { "请选择可读取的附件" }
    val name = recording?.name ?: runCatching {
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    }.getOrNull()?.takeIf { it.isNotBlank() } ?: "attachment"
    val mime = if (recording != null) "audio/mp4" else resolver.getType(uri)?.takeIf { it.isNotBlank() }
        ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase())
        ?: "application/octet-stream"
    val file = recording ?: File.createTempFile("attachment-", ".tmp", context.cacheDir)
    try {
        if (recording == null) {
            val source = resolver.openInputStream(uri) ?: error("无法读取附件")
            source.use { input ->
                file.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        checkActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                    }
                }
            }
        }
        checkActive()
        val upload = Upload(media, name, mime)
        val info = when (kind) {
            AttachmentKind.FILE -> upload
            AttachmentKind.IMAGE -> {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.path, bounds)
                check(bounds.outWidth > 0 && bounds.outHeight > 0) { "无法读取图片，请改用文件发送" }
                upload.copy(width = bounds.outWidth, height = bounds.outHeight, mime = bounds.outMimeType ?: mime)
            }
            AttachmentKind.VOICE, AttachmentKind.VIDEO -> {
                val reader = MediaMetadataRetriever()
                try {
                    reader.setDataSource(file.path)
                    val duration = reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                    check(duration > 0) { "无法读取媒体时长，请改用文件发送" }
                    upload.copy(durationMs = duration,
                        width = reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0,
                        height = reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0)
                } finally {
                    reader.release()
                }
            }
        }
        send(file, info)
    } finally {
        // Picker originals always stay behind their content URI. The only other input
        // is the app's own validated voice_<timestamp>.m4a recording above.
        file.delete()
    }
}
