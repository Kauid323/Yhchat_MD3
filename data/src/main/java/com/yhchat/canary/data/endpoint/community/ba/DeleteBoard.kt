package com.yhchat.canary.data.endpoint.community.ba

import com.yhchat.canary.data.api.DeleteBoardRequest
import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.ApiStatus
import javax.inject.Inject
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag

class DeleteBoard @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal interface Api {
        @POST("v1/community/ba/delete")
        suspend fun call(@Tag session: AccountSession, @Body request: DeleteBoardRequest): Response<ApiStatus>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(baId: Int): Result<ApiStatus> =
        client.authenticated(owner, { session ->
            api.call(session, DeleteBoardRequest(baId = baId))
        }) { body ->
            requireSuccess(body.code, body.message, "删除分区失败")
            body
        }
}
