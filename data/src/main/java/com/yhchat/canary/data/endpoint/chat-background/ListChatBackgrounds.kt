package com.yhchat.canary.data.endpoint.chatbackground

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.ChatBackground
import com.yhchat.canary.data.model.ChatBackgroundListResponse
import javax.inject.Inject
import retrofit2.Response
import retrofit2.http.POST
import retrofit2.http.Tag

class ListChatBackgrounds @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal interface Api {
        @POST("v1/chat-background/list")
        suspend fun call(@Tag session: AccountSession): Response<ChatBackgroundListResponse>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(): Result<List<ChatBackground>> =
        client.authenticated(owner, { api.call(it) }) { body ->
            if (body.code != 200) requireSuccess(body.code, body.msg, "获取背景列表失败")
            body.data?.list.orEmpty()
        }
}
