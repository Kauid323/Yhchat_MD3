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
import com.yhchat.canary.data.model.ProductDetailRequest
import com.yhchat.canary.data.model.ProductDetailResponse

class GetProductDetail @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal interface Api {
        @POST("v1/coin/shop/product-detail")
        suspend fun call(@Tag session: AccountSession, @Body request: ProductDetailRequest): Response<ProductDetailResponse>
    }
    private val api = client.endpoint(Api::class.java)
    suspend operator fun invoke(productId: Long) =
        client.authenticated(owner, { session -> api.call(session, ProductDetailRequest(productId)) }) { body ->
            requireSuccess(body.code, body.msg, "获取商品详情失败")
            body.data.product
        }
}
