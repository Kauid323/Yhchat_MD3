package com.yhchat.canary.data.sync

import android.content.Context
import android.net.Uri
import com.yhchat.canary.data.api.QiniuUploadResponse
import com.yhchat.canary.data.core.network.UploadTicket
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.endpoint.misc.GetQiniuAudioToken
import com.yhchat.canary.data.endpoint.misc.GetQiniuFileToken
import com.yhchat.canary.data.endpoint.misc.GetQiniuImageToken
import com.yhchat.canary.data.endpoint.misc.GetQiniuVideoToken
import com.yhchat.canary.data.endpoint.qiniu.UploadObject
import com.yhchat.canary.data.endpoint.qiniu.v4.QueryUploadHost
import com.yhchat.canary.data.model.UploadSource
import com.yhchat.canary.data.sync.upload.withPreparedFile
import com.yhchat.canary.data.sync.upload.withPreparedImage
import com.yhchat.canary.data.sync.upload.withPreparedPart
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** One login owns preparation, ticket acquisition, region lookup and transfer. */
class UploadSync @Inject constructor(
    @ApplicationContext private val context: Context,
    private val owner: SessionOwner,
    private val imageTicket: GetQiniuImageToken,
    private val videoTicket: GetQiniuVideoToken,
    private val fileTicket: GetQiniuFileToken,
    private val audioTicket: GetQiniuAudioToken,
    private val queryHost: QueryUploadHost,
    private val uploadObject: UploadObject
) {
    private enum class Bucket(val id: String, val fallback: String?) {
        IMAGE("chat68", "upload-z2.qiniup.com"),
        VIDEO("chat68-video", "upload-cn-east-2.qiniup.com"),
        FILE("chat68-file", "upload-z2.qiniup.com"),
        AUDIO("chat68-audio", null)
    }

    private inner class Destination(val ticket: UploadTicket, val host: String) {
        suspend fun send(source: UploadSource, onProgress: (Float) -> Unit): QiniuUploadResponse {
            checkOwner()
            return uploadObject(owner, host, ticket, source, onProgress).getOrThrow()
        }
    }

    private suspend fun destination(bucket: Bucket): Destination {
        checkOwner()
        val ticket = when (bucket) {
            Bucket.IMAGE -> imageTicket.forSession(owner)
            Bucket.VIDEO -> videoTicket.forSession(owner)
            Bucket.FILE -> fileTicket.forSession(owner)
            Bucket.AUDIO -> audioTicket.forSession(owner)
        }.getOrThrow()
        val host = queryHost(owner, ticket.accessKey, bucket.id).getOrElse { bucket.fallback ?: throw it }
        checkOwner()
        return Destination(ticket, host)
    }

    suspend fun image(uri: Uri, onProgress: (Float) -> Unit = {}) = image(uri, false, onProgress)

    suspend fun image(uri: Uri, originalGif: Boolean, onProgress: (Float) -> Unit): Result<QiniuUploadResponse> = execute {
        withPreparedImage(context, uri, originalGif) { destination(Bucket.IMAGE).send(it, onProgress) }
    }

    suspend fun avatar(uri: Uri): Result<String> = image(uri).map { "https://chat-img.jwznb.com/${it.key}" }

    suspend fun video(uri: Uri, onProgress: (Float) -> Unit = {}): Result<QiniuUploadResponse> = execute {
        withPreparedFile(context, uri, video = true) { destination(Bucket.VIDEO).send(it, onProgress) }
    }

    suspend fun file(uri: Uri, onProgress: (Float) -> Unit = {}): Result<QiniuUploadResponse> = execute {
        withPreparedFile(context, uri, video = false) { destination(Bucket.FILE).send(it, onProgress) }
    }

    suspend fun audio(file: File, onProgress: (Float) -> Unit = {}): Result<QiniuUploadResponse> = execute {
        withContext(Dispatchers.IO) {
            check(file.isFile && file.length() > 0) { "无法读取音频文件" }
            destination(Bucket.AUDIO).send(UploadSource(file, file.name, file.name, "audio/*"), onProgress)
        }
    }

    /** Both split protocols share one ticket and region per logical file, never a global ticket cache. */
    interface FileBatch {
        suspend fun checkCurrent()
        suspend fun upload(
            file: File, resourceKey: String? = null, onProgress: (Float) -> Unit = {}
        ): Result<QiniuUploadResponse>
    }

    suspend fun <T> fileBatch(action: suspend (FileBatch) -> T): Result<T> = execute {
        var target: Destination? = destination(Bucket.FILE)
        val batch = object : FileBatch {
            override suspend fun checkCurrent() {
                checkOwner()
                check(target != null) { "分块上传已结束" }
            }

            override suspend fun upload(file: File, resourceKey: String?, onProgress: (Float) -> Unit) = execute {
                withPreparedPart(file, resourceKey) { source ->
                    checkNotNull(target) { "分块上传已结束" }.send(source, onProgress)
                }
            }
        }
        try {
            action(batch)
        } finally {
            target = null
        }
    }

    private suspend fun <T> execute(action: suspend () -> T): Result<T> = try {
        checkOwner()
        val result = action()
        checkOwner()
        Result.success(result)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        Result.failure(error)
    }

    private suspend fun checkOwner() {
        currentCoroutineContext().ensureActive()
        check(owner.currentUserId() != null) { "当前账号已切换，请重新打开页面" }
    }
}
