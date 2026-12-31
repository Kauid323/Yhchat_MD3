package com.yhchat.canary.data.endpoint.community

import com.yhchat.canary.data.api.SetBlackListRequest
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

class SetBlackList @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal interface Api {
        @POST("v1/community/set-black-list")
        suspend fun call(@Tag session: AccountSession, @Body request: SetBlackListRequest): Response<ApiStatus>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(authorId: String, isAdd: Int): Result<ApiStatus> =
        client.authenticated(owner, { session ->
            api.call(session, SetBlackListRequest(isAdd = isAdd, authorId = authorId))
        }) { body ->
            requireSuccess(body.code, body.message, "修改屏蔽设置失败")
            body
        }
}
