package com.yhchat.canary.data.endpoint.conversation

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.model.DismissNotificationRequest

/** POST v1/conversation/dismiss-notification */
internal class DismissNotification(private val client: YhClient) {
    suspend operator fun invoke(chatId: String, userId: String): Result<Boolean> =
        client.authenticated(userId, { dismissNotification(it, DismissNotificationRequest(chatId = chatId)) }) { response ->
            check(response.code == 1) { response.message ?: "设置已读失败" }
            true
        }
}
