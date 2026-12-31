package com.yhchat.canary.data.core.session

import com.yhchat.canary.data.core.network.YhClient
import javax.inject.Inject

/** Unscoped: each consumer is pinned to the login that created it, without retaining a token. */
class SessionOwner @Inject constructor(private val client: YhClient) {
    internal val version = client.sessionVersion()
    private val userId = client.currentUserId()?.takeIf { it.isNotBlank() }

    fun currentUserId(): String? = userId?.takeIf { client.sessionVersion() == version }
}
