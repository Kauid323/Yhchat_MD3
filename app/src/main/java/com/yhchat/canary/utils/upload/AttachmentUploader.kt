package com.yhchat.canary.utils.upload

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.yhchat.canary.data.api.QiniuUploadResponse
import com.yhchat.canary.data.model.SendMessagePayload
import com.yhchat.canary.data.model.SplitUploadProgress
import com.yhchat.canary.data.sync.UploadSync
import com.yhchat.canary.utils.AudioUtils
import com.yhchat.canary.utils.splitfile.RickkobeSplitUploader
import com.yhchat.canary.utils.splitfile.SplitFileSettings
import com.yhchat.canary.utils.splitfile.SplitFileUploader
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class UploadedAudio(
    val response: QiniuUploadResponse,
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
    suspend fun image(uri: Uri, onProgress: (Float) -> Unit = {}) = uploads.image(uri, onProgress)

    suspend fun image(uri: Uri, originalGif: Boolean, onProgress: (Float) -> Unit) =
        uploads.image(uri, originalGif, onProgress)

    suspend fun video(uri: Uri, onProgress: (Float) -> Unit = {}) = uploads.video(uri, onProgress)

    suspend fun file(uri: Uri, onProgress: (Float) -> Unit = {}) = uploads.file(uri, onProgress)

    suspend fun audio(file: File, onProgress: (Float) -> Unit = {}) = uploads.audio(file, onProgress)

    suspend fun audio(uri: Uri, onProgress: (Float) -> Unit = {}): Result<UploadedAudio> = try {
        withContext(Dispatchers.IO) {
            val file = File.createTempFile("temp_audio_", ".wav", context.cacheDir)
            try {
                AudioUtils.copyAudio(context, uri, file)
                val duration = AudioUtils.getAudioDuration(file)
                uploads.audio(file, onProgress).map { UploadedAudio(it, duration) }
            } finally {
                file.delete()
            }
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        Result.failure(failure)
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
    ): Result<SplitAttachmentResult> = uploads.fileBatch { batch ->
        val name = displayName(uri)
        val chunkSize = SplitFileSettings.chunkSizeBytes(context)
        if (SplitFileSettings.uploadProtocol(context) == SplitFileSettings.RICKKOBE) {
            RickkobeSplitUploader.upload(
                context = context,
                uri = uri,
                name = name,
                batch = batch,
                chunkSize = chunkSize,
                send = send,
                onProgress = onProgress
            )
            SplitAttachmentResult.Sent
        } else {
            SplitFileUploader.splitAndUpload(
                context = context,
                fileUri = uri,
                batch = batch,
                chunkSize = chunkSize,
                originalName = name,
                onProgress = onProgress
            )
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
