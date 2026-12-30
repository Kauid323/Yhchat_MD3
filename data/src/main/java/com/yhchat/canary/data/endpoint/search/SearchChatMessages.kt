package com.yhchat.canary.data.endpoint.search

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.model.ChatSearchRequest
import com.yhchat.canary.data.model.ChatSearchResponse
import com.yhchat.canary.data.model.ChatMessage
import com.yhchat.canary.data.model.toChatMessage
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag
import javax.inject.Inject

/** POST /v1/search/chat-search */
class SearchChatMessages @Inject constructor(private val client: YhClient) {
    internal interface Api {
        @POST("v1/search/chat-search")
        suspend fun call(
            @Tag session: AccountSession,
            @Body body: ChatSearchRequest
        ): Response<ChatSearchResponse>
    }

    private val api = client.endpoint(Api::class.java)
    private val version = client.sessionVersion()

    suspend operator fun invoke(request: ChatSearchRequest): Result<List<ChatMessage>> =
        client.authenticated(null, { session ->
            check(session.version == version) { "当前账号已切换，请重新打开页面" }
            api.call(session, request)
        }) { body ->
            requireSuccess(body.code, body.msg, "搜索聊天记录失败")
            body.data?.list.orEmpty().map { it.toChatMessage() }
        }
}
