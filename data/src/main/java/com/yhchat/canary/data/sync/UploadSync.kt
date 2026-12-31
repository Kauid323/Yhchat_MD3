package com.yhchat.canary.data.sync

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.endpoint.misc.GetQiniuAudioToken
import com.yhchat.canary.data.endpoint.misc.GetQiniuFileToken
import com.yhchat.canary.data.endpoint.misc.GetQiniuImageToken
import com.yhchat.canary.data.endpoint.misc.GetQiniuVideoToken
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** The storage provider gets a temporary upload ticket, never the login credential. */
class UploadSync @Inject constructor(
    private val client: YhClient,
    private val imageTicket: GetQiniuImageToken,
    private val videoTicket: GetQiniuVideoToken,
    private val fileTicket: GetQiniuFileToken,
    private val audioTicket: GetQiniuAudioToken
) {
    private val version = client.sessionVersion()
    private val ownerId = client.currentUserId().orEmpty()

    suspend fun <T> image(upload: suspend (String) -> T) = execute(imageTicket::invoke, upload)
    suspend fun <T> video(upload: suspend (String) -> T) = execute(videoTicket::invoke, upload)
    suspend fun <T> file(upload: suspend (String) -> T) = execute(fileTicket::invoke, upload)
    suspend fun <T> audio(upload: suspend (String) -> T) = execute(audioTicket::invoke, upload)

    private suspend fun <T> execute(
        getTicket: suspend (String) -> Result<String>, upload: suspend (String) -> T
    ): Result<T> = try {
        checkCurrent()
        val ticket = getTicket(ownerId).getOrThrow()
        checkCurrent()
        val result = upload(ticket)
        checkCurrent()
        Result.success(result)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        Result.failure(error)
    }

    suspend fun checkCurrent() {
        currentCoroutineContext().ensureActive()
        check(client.sessionVersion() == version) { "当前账号已切换，请重新打开页面" }
    }
}
