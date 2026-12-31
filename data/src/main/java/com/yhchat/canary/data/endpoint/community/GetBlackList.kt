package com.yhchat.canary.data.endpoint.community

import com.yhchat.canary.data.api.BlackListRequest
import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.BlockedUserListResponse
import javax.inject.Inject
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag

class GetBlackList @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal interface Api {
        @POST("v1/community/black-list")
        suspend fun call(
            @Tag session: AccountSession,
            @Body request: BlackListRequest
        ): Response<BlockedUserListResponse>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(size: Int = 20, page: Int = 1): Result<BlockedUserListResponse> =
        client.authenticated(owner, { session ->
            api.call(session, BlackListRequest(size = size, page = page))
        }) { body ->
            requireSuccess(body.code, body.msg, "获取屏蔽列表失败")
            val data = checkNotNull(body.data) { "获取屏蔽列表失败：缺少数据" }
            body.copy(data = data.copy(list = data.list.orEmpty()), msg = body.msg.orEmpty())
        }
}
