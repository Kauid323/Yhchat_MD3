package com.yhchat.canary.data.endpoint.sticky

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.ApiStatus
import com.yhchat.canary.data.model.StickyOperationRequest
import javax.inject.Inject
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag

class AddSticky @Inject constructor(private val client: YhClient) {
    internal interface Api {
        @POST("v1/sticky/add")
        suspend fun call(@Tag session: AccountSession, @Body body: StickyOperationRequest): Response<ApiStatus>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(owner: SessionOwner, chatId: String, chatType: Int): Result<Unit> =
        client.command(owner, "添加置顶会话失败") { session ->
            api.call(session, StickyOperationRequest(chatId = chatId, chatType = chatType))
        }
}
