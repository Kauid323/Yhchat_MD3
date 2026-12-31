package com.yhchat.canary.data.core.network

import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import okhttp3.ResponseBody
import retrofit2.Call
import retrofit2.awaitResponse

/** Each emission replaces the previous snapshot. Never use this for incremental-only events. */
internal fun <T> YhClient.authenticatedSnapshots(
    owner: SessionOwner,
    request: (AccountSession) -> Call<ResponseBody>,
    read: (ResponseBody, (T) -> Unit) -> Unit
): Flow<T> = channelFlow<T> {
    var cancellation: Job? = null
    try {
        authenticated(owner, { session ->
            val call = request(session)
            // Retrofit only cancels awaitResponse until headers arrive. Interrupt a blocked body read too.
            cancellation = launch(start = CoroutineStart.UNDISPATCHED) {
                try {
                    awaitCancellation()
                } finally {
                    call.cancel()
                }
            }
            call.awaitResponse()
        }) { body ->
            read(body) { snapshot ->
                ensureActive()
                check(owner.currentUserId() != null) { "当前账号已切换" }
                trySend(snapshot).getOrThrow()
            }
        }.getOrThrow()
    } finally {
        cancellation?.cancel()
    }
}.buffer(Channel.CONFLATED).onEach {
    check(owner.currentUserId() != null) { "当前账号已切换" }
}
