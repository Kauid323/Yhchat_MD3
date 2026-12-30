package com.yhchat.canary.data.endpoint.user

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.model.ApiStatus
import com.yhchat.canary.data.model.ChangeInviteCodeRequest
import javax.inject.Inject
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag

class ChangeInviteCode @Inject constructor(private val client: YhClient) {
    internal interface Api {
        @POST("v1/user/invite/change-user-invite-code")
        suspend fun call(@Tag session: AccountSession, @Body body: ChangeInviteCodeRequest): Response<ApiStatus>
    }

    private val api = client.endpoint(Api::class.java)
    private val ownerId = client.currentUserId().orEmpty()

    suspend operator fun invoke(code: String): Result<Unit> =
        client.command(ownerId, "修改邀请码失败") { session ->
            api.call(session, ChangeInviteCodeRequest(code = code))
        }
}
