package com.yhchat.canary.data.endpoint.community.ba

import com.yhchat.canary.data.api.CreateBoardRequest
import com.yhchat.canary.data.api.CreateBoardResponse
import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import javax.inject.Inject
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag

class CreateBoard @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal interface Api {
        @POST("v1/community/ba/create")
        suspend fun call(
            @Tag session: AccountSession,
            @Body request: CreateBoardRequest
        ): Response<CreateBoardResponse>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(name: String, avatar: String): Result<CreateBoardResponse> =
        client.authenticated(owner, { session ->
            api.call(session, CreateBoardRequest(name = name, avatar = avatar))
        }) { body ->
            requireSuccess(body.code, body.msg, "创建分区失败")
            checkNotNull(body.data) { "创建分区未返回数据" }
            body
        }
}
