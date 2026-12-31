package com.yhchat.canary.data.sync

import android.content.Context
import android.net.Uri
import com.yhchat.canary.data.core.network.UploadTicket
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.endpoint.misc.GetQiniuExpressionToken
import com.yhchat.canary.data.endpoint.misc.GetQiniuImageToken
import com.yhchat.canary.data.endpoint.misc.GetQiniuStickerToken
import com.yhchat.canary.data.endpoint.qiniu.UploadObject
import com.yhchat.canary.data.endpoint.qiniu.v4.QueryUploadHost
import com.yhchat.canary.data.endpoint.sticker.AddSticker
import com.yhchat.canary.data.model.UploadSource
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** The same login owns ticket acquisition, byte transfer and registration. */
class StickerUploadSync @Inject constructor(
    @ApplicationContext private val context: Context,
    private val owner: SessionOwner,
    private val stickerTicket: GetQiniuStickerToken,
    private val expressionTicket: GetQiniuExpressionToken,
    private val imageTicket: GetQiniuImageToken,
    private val queryHost: QueryUploadHost,
    private val upload: UploadObject,
    private val addSticker: AddSticker
) {
    // Older servers may only issue expression or generic image tickets.
    private fun Result<UploadTicket>.orFallback(): UploadTicket? {
        val failure = exceptionOrNull() ?: return getOrThrow()
        if (failure is IOException || owner.currentUserId() == null) throw failure
        return null
    }

    private suspend fun ticket(): UploadTicket =
        stickerTicket.forSession(owner).orFallback()
            ?: expressionTicket.forSession(owner).orFallback()
            ?: imageTicket.forSession(owner).getOrThrow()

    suspend fun add(imageUri: Uri, packId: Long, stickerName: String?): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val ticket = ticket()
            val resolver = context.contentResolver
            val mime = resolver.getType(imageUri) ?: "image/png"
            val ext = when {
                mime.contains("webp") -> "webp"
                mime.contains("gif") -> "gif"
                mime.contains("jpeg") || mime.contains("jpg") -> "jpg"
                mime.contains("bmp") -> "bmp"
                else -> "png"
            }
            val file = File.createTempFile("sticker_upload_", ".$ext", context.cacheDir)
            try {
                val digest = MessageDigest.getInstance("MD5")
                requireNotNull(resolver.openInputStream(imageUri)) { "读取图片文件失败" }.use { input ->
                    file.outputStream().use { output ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        while (true) {
                            ensureActive()
                            val count = input.read(buffer)
                            if (count < 0) break
                            output.write(buffer, 0, count)
                            digest.update(buffer, 0, count)
                        }
                    }
                }
                require(file.length() > 0) { "图片文件为空" }
                val hash = digest.digest().joinToString("") { "%02x".format(it) }
                val key = "sticker/$hash.$ext"
                val host = queryHost(owner, ticket.accessKey, "chat68").getOrDefault("upload-z2.qiniup.com")
                upload.sticker(owner, host, ticket, UploadSource(file, key, "$hash.$ext", mime)).getOrThrow()
                ensureActive()
                val name = stickerName?.takeIf { it.isNotBlank() } ?: (System.currentTimeMillis() / 1000).toString()
                addSticker(owner, packId, name, key)
            } finally {
                file.delete()
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            Result.failure(failure)
        }
    }
}
