package com.yhchat.canary.data.endpoint.friend

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.AgreeApplyRequest
import com.yhchat.canary.data.model.ApiStatus
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag
import javax.inject.Inject

class HandleFriendRequest @Inject constructor(private val client: YhClient) {
    internal interface Api {
        @POST("v1/friend/agree-apply")
        suspend fun call(@Tag session: AccountSession, @Body body: AgreeApplyRequest): Response<ApiStatus>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(id: Long, agree: Int, owner: SessionOwner): Result<Unit> =
        client.command(owner, "处理申请失败") { session ->
            api.call(session, AgreeApplyRequest(id, agree))
        }
}
