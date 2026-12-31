package com.yhchat.canary.data.endpoint.vip

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.VipBenefit
import com.yhchat.canary.data.model.VipBenefitsListResponse
import javax.inject.Inject
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Tag

class ListVipBenefits @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal interface Api {
        @GET("v1/vip/vip-benefits-list")
        suspend fun call(@Tag session: AccountSession): Response<VipBenefitsListResponse>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(): Result<List<VipBenefit>> =
        client.authenticated(owner, api::call) { response ->
            requireSuccess(response.code, response.msg, "获取VIP特权列表失败")
            requireNotNull(response.data.list) { "获取VIP特权列表失败：响应数据为空" }.sortedBy { it.sort }
        }
}
