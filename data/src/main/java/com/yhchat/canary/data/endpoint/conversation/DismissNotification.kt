package com.yhchat.canary.data.endpoint.conversation

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.model.DismissNotificationRequest
import com.yhchat.canary.data.model.DismissNotificationResponse
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag

/** POST v1/conversation/dismiss-notification */
internal class DismissNotification(private val client: YhClient) {
    internal interface Api {
        @POST("v1/conversation/dismiss-notification")
        suspend fun call(@Tag session: AccountSession, @Body body: DismissNotificationRequest): Response<DismissNotificationResponse>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(chatId: String, userId: String): Result<Unit> =
        client.authenticated(userId, { api.call(it, DismissNotificationRequest(chatId = chatId)) }) { response ->
            requireSuccess(response.code, response.message, "设置已读失败")
        }
}
