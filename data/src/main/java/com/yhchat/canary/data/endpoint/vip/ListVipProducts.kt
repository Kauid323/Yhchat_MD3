package com.yhchat.canary.data.endpoint.vip

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.VipProductListData
import com.yhchat.canary.data.model.VipProductListRequest
import com.yhchat.canary.data.model.VipProductListResponse
import javax.inject.Inject
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag

class ListVipProducts @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal interface Api {
        @POST("v1/vip/vip-product-list")
        suspend fun call(@Tag session: AccountSession, @Body body: VipProductListRequest): Response<VipProductListResponse>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(platform: String = "android"): Result<VipProductListData> =
        client.authenticated(owner, { api.call(it, VipProductListRequest(platform = platform)) }) { response ->
            requireSuccess(response.code, response.msg, "获取VIP价格列表失败")
            requireNotNull(response.data) { "获取VIP价格列表失败：响应数据为空" }
        }
}
