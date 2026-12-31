package com.yhchat.canary.data.endpoint.coin.shop

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import javax.inject.Inject
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag
import com.yhchat.canary.data.model.ProductListRequest
import com.yhchat.canary.data.model.ProductListResponse

class ListProducts @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal interface Api {
        @POST("v1/coin/shop/product-recommend")
        suspend fun call(@Tag session: AccountSession, @Body request: ProductListRequest): Response<ProductListResponse>
    }
    private val api = client.endpoint(Api::class.java)
    suspend operator fun invoke(size: Int = 100, page: Int = 1) =
        client.authenticated(owner, { session -> api.call(session, ProductListRequest(size, page)) }) { body ->
            requireSuccess(body.code, body.msg, "获取商品列表失败")
            body.data
        }
}
