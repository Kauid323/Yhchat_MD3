package com.yhchat.canary.data.endpoint.sticky

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.StickyData
import com.yhchat.canary.data.model.StickyResponse
import javax.inject.Inject
import retrofit2.Response
import retrofit2.http.POST
import retrofit2.http.Tag

class ListSticky @Inject constructor(private val client: YhClient) {
    internal interface Api {
        @POST("v1/sticky/list")
        suspend fun call(@Tag session: AccountSession): Response<StickyResponse>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(owner: SessionOwner): Result<StickyData> =
        client.authenticated(owner, api::call) { response ->
            requireSuccess(response.code, response.message, "获取置顶会话失败")
            val data = requireNotNull(response.data) { "获取置顶会话失败：响应数据为空" }
            requireNotNull(data.sticky) { "获取置顶会话失败：缺少列表" }
            data
        }
}
