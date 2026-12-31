package com.yhchat.canary.utils.upload

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.yhchat.canary.data.api.QiniuUploadResponse
import com.yhchat.canary.data.model.SendMessagePayload
import com.yhchat.canary.data.model.SplitUploadProgress
import com.yhchat.canary.data.sync.UploadSync
import com.yhchat.canary.utils.AudioUtils
import com.yhchat.canary.utils.FileUploadUtil
import com.yhchat.canary.utils.ImageUploadUtil
import com.yhchat.canary.utils.VideoUploadUtil
import com.yhchat.canary.utils.splitfile.RickkobeSplitUploader
import com.yhchat.canary.utils.splitfile.SplitFileSettings
import com.yhchat.canary.utils.splitfile.SplitFileUploader
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

data class UploadedAudio(
    val response: com.yhchat.canary.data.model.QiniuUploadResponse,
    val duration: Long
)

sealed interface SplitAttachmentResult {
    object Sent : SplitAttachmentResult
    data class Manifest(val name: String, val upload: QiniuUploadResponse) : SplitAttachmentResult
}

/** Upload orchestration keeps temporary provider credentials out of UI state holders. */
class AttachmentUploader @Inject constructor(
    @ApplicationContext private val context: Context,
    private val uploads: UploadSync
) {
    suspend fun image(uri: Uri, onProgress: (Float) -> Unit = {}) = uploads.image { ticket ->
        ImageUploadUtil.uploadImage(context, uri, ticket, onProgress).getOrThrow()
    }

    suspend fun video(uri: Uri, onProgress: (Float) -> Unit = {}) = uploads.video { ticket ->
        VideoUploadUtil.uploadVideo(context, uri, ticket, onProgress).getOrThrow()
    }

    suspend fun file(uri: Uri, onProgress: (Float) -> Unit = {}) = uploads.file { ticket ->
        FileUploadUtil.uploadFile(context, uri, ticket, onProgress = onProgress).getOrThrow()
    }

    suspend fun audio(file: File, onProgress: (Float) -> Unit = {}) = uploads.audio { ticket ->
        uploadAudio(file, ticket, onProgress)
    }

    suspend fun audio(uri: Uri, onProgress: (Float) -> Unit = {}): Result<UploadedAudio> = uploads.audio { ticket ->
        withContext(Dispatchers.IO) {
            val file = File.createTempFile("temp_audio_", ".wav", context.cacheDir)
            try {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    file.outputStream().use { output -> input.copyTo(output) }
                }
                ensureActive()
                check(file.length() > 0) { "无法读取音频文件" }
                val duration = AudioUtils.getAudioDuration(file)
                UploadedAudio(uploadAudio(file, ticket, onProgress), duration)
            } finally {
                file.delete()
            }
        }
    }

    private suspend fun uploadAudio(
        file: File,
        ticket: String,
        onProgress: (Float) -> Unit
    ): com.yhchat.canary.data.model.QiniuUploadResponse {
        val accessKey = ticket.substringBefore(':').takeIf { it.isNotEmpty() }
            ?: error("上传凭证格式错误")
        val uploadDomain = AudioUtils.getQiniuUploadDomain(accessKey)
            ?: error("获取上传域名失败")
        uploads.checkCurrent()
        return AudioUtils.uploadAudioToQiniu(file, ticket, uploadDomain, onProgress)
            ?: error("文件上传失败")
    }

    suspend fun shouldSplitFile(uri: Uri): Boolean {
        if (!com.yhchat.canary.ui.settings.isSplitUploadEnabled(context)) return false
        return withContext(Dispatchers.IO) { queryFileSize(uri) > SplitFileSettings.SPLIT_THRESHOLD_BYTES }
    }

    /** Rickkobe sends each part; the other protocol returns a manifest for the caller to send. */
    suspend fun splitFile(
        uri: Uri,
        send: suspend (SendMessagePayload) -> Unit,
        onProgress: (SplitUploadProgress) -> Unit
    ): Result<SplitAttachmentResult> = uploads.file { ticket ->
        val name = displayName(uri)
        val chunkSize = SplitFileSettings.chunkSizeBytes(context)
        if (SplitFileSettings.uploadProtocol(context) == SplitFileSettings.RICKKOBE) {
            RickkobeSplitUploader.upload(
                context = context,
                uri = uri,
                name = name,
                token = ticket,
                chunkSize = chunkSize,
                send = send,
                checkCurrent = { uploads.checkCurrent() },
                onProgress = onProgress
            )
            SplitAttachmentResult.Sent
        } else {
            val manifestDir = File(context.cacheDir, "split_manifest_${java.util.UUID.randomUUID()}")
            check(manifestDir.mkdir()) { "无法创建分块清单缓存" }
            try {
                val manifestFile = SplitFileUploader.splitAndUpload(
                    context = context,
                    fileUri = uri,
                    uploadToken = ticket,
                    manifestDirectory = manifestDir,
                    chunkSize = chunkSize,
                    originalName = name,
                    checkCurrent = { uploads.checkCurrent() },
                    onProgress = onProgress
                ).getOrThrow()
                uploads.checkCurrent()
                SplitAttachmentResult.Manifest(
                    manifestFile.name,
                    FileUploadUtil.uploadFile(context, Uri.fromFile(manifestFile), ticket).getOrThrow()
                )
            } finally {
                runCatching { manifestDir.deleteRecursively() }
            }
        }
    }

    private fun queryFileSize(uri: Uri): Long = runCatching {
        context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length }?.takeIf { it >= 0 }
            ?: context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val index = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (cursor.moveToFirst() && index >= 0) cursor.getLong(index) else -1L
            }
    }.getOrNull() ?: -1L

    suspend fun displayName(uri: Uri): String = withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (cursor.moveToFirst() && index >= 0) cursor.getString(index) else null
            }
        }.getOrNull()?.takeIf { it.isNotBlank() }
            ?: uri.lastPathSegment?.substringAfterLast('/')?.substringAfterLast(':')?.takeIf { it.isNotBlank() }
            ?: "file_${System.currentTimeMillis()}"
    }
}
