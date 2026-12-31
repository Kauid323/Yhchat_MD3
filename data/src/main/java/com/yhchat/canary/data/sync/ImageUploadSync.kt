package com.yhchat.canary.data.sync

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.endpoint.misc.GetQiniuImageToken
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** The storage provider gets a temporary upload ticket, never the login credential. */
class ImageUploadSync @Inject constructor(
    private val client: YhClient,
    private val getTicket: GetQiniuImageToken
) {
    private val version = client.sessionVersion()
    private val ownerId = client.currentUserId().orEmpty()

    suspend fun upload(uploadKey: suspend (String) -> String): Result<String> = try {
        checkCurrent()
        val ticket = getTicket(ownerId).getOrThrow()
        checkCurrent()
        val key = uploadKey(ticket)
        checkCurrent()
        check(key.isNotBlank()) { "上传图片失败" }
        Result.success("https://chat-img.jwznb.com/$key")
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        Result.failure(error)
    }

    private suspend fun checkCurrent() {
        currentCoroutineContext().ensureActive()
        check(client.sessionVersion() == version) { "当前账号已切换，请重新打开页面" }
    }
}
