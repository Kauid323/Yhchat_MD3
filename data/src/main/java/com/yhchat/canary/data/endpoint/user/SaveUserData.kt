package com.yhchat.canary.data.endpoint.user

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.model.ApiStatus
import com.yhchat.canary.data.model.SaveUserDataRequest
import javax.inject.Inject
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag

class SaveUserData @Inject constructor(private val client: YhClient) {
    internal interface Api {
        @POST("v1/user/save-user-data")
        suspend fun call(@Tag session: AccountSession, @Body body: SaveUserDataRequest): Response<ApiStatus>
    }

    private val api = client.endpoint(Api::class.java)
    private val ownerId = client.currentUserId().orEmpty()

    suspend operator fun invoke(request: SaveUserDataRequest): Result<Unit> =
        client.command(ownerId, "保存个人信息失败") { session ->
            api.call(session, request)
        }
}
