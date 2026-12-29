package com.yhchat.canary.data.endpoint.conversation

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.model.ApiStatus
import com.yhchat.canary.data.model.RemoveConversationRequest
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag

/** POST v1/conversation/remove */
internal class RemoveConversation(private val client: YhClient) {
    internal interface Api {
        @POST("v1/conversation/remove")
        suspend fun call(@Tag session: AccountSession, @Body body: RemoveConversationRequest): Response<ApiStatus>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(chatId: String, userId: String): Result<Boolean> =
        client.authenticated(userId, { api.call(it, RemoveConversationRequest(chatId = chatId)) }) { response ->
            check(response.code == 1) { response.message ?: "删除会话失败" }
            true
        }
}
