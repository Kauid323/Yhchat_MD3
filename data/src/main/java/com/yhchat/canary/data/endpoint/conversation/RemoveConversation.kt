package com.yhchat.canary.data.endpoint.conversation

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.model.RemoveConversationRequest

/** POST v1/conversation/remove */
internal class RemoveConversation(private val client: YhClient) {
    suspend operator fun invoke(chatId: String, userId: String): Result<Boolean> =
        client.authenticated(userId, { removeConversation(it, RemoveConversationRequest(chatId = chatId)) }) { response ->
            check(response.code == 1) { response.message ?: "删除会话失败" }
            true
        }
}
