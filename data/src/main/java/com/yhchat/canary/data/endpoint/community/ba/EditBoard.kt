package com.yhchat.canary.data.endpoint.community.ba

import com.yhchat.canary.data.api.EditBoardRequest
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

class EditBoard @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal interface Api {
        @POST("v1/community/ba/edit")
        suspend fun call(@Tag session: AccountSession, @Body request: EditBoardRequest): Response<ApiStatus>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(baId: Int, name: String, avatar: String): Result<ApiStatus> =
        client.authenticated(owner, { session ->
            api.call(session, EditBoardRequest(baId = baId, name = name, avatar = avatar))
        }) { body ->
            requireSuccess(body.code, body.message, "修改分区失败")
            body
        }
}
