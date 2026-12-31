package com.yhchat.canary.data.endpoint.chatbackground

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.BaseResponse
import com.yhchat.canary.data.model.SetChatBackgroundRequest
import javax.inject.Inject
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag

class EditChatBackground @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal interface Api {
        @POST("v1/chat-background/edit")
        suspend fun call(@Tag session: AccountSession, @Body request: SetChatBackgroundRequest): Response<BaseResponse>
    }

    private val api = client.endpoint(Api::class.java)

    suspend fun set(chatId: String, key: String): Result<Unit> {
        if (key.isBlank()) return Result.failure(IllegalArgumentException("背景图片地址为空"))
        return edit(chatId, key)
    }

    // Only an explicit clear may send the empty deletion marker.
    suspend fun clear(chatId: String): Result<Unit> = edit(chatId, "")

    private suspend fun edit(chatId: String, key: String): Result<Unit> =
        client.authenticated(owner, { session ->
            api.call(session, SetChatBackgroundRequest(session.userId, chatId, key))
        }) { body ->
            if (body.code != 200) requireSuccess(body.code, body.message, "设置背景失败")
            Unit
        }
}
