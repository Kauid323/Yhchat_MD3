package com.yhchat.canary.data.endpoint.friend

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.ApiStatus
import com.yhchat.canary.data.model.DeleteFriendRequest
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag
import javax.inject.Inject

class DeleteFriend @Inject constructor(private val client: YhClient) {
    internal interface Api {
        @POST("v1/friend/delete-friend")
        suspend fun call(@Tag session: AccountSession, @Body body: DeleteFriendRequest): Response<ApiStatus>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(chatId: String, chatType: Int, owner: SessionOwner): Result<Unit> =
        client.command(owner, if (chatType == 2) "退出群聊失败" else "删除失败") { session ->
            api.call(session, DeleteFriendRequest(chatId, chatType))
        }
}
