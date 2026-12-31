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
import com.yhchat.canary.data.model.PurchaseProductRequest
import com.yhchat.canary.data.model.PurchaseProductResponse

class PurchaseProduct @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal interface Api {
        @POST("v1/coin/shop/order-create")
        suspend fun call(@Tag session: AccountSession, @Body request: PurchaseProductRequest): Response<PurchaseProductResponse>
    }
    private val api = client.endpoint(Api::class.java)
    suspend operator fun invoke(productId: Int, price: Int) =
        client.authenticated(owner, { session -> api.call(session, PurchaseProductRequest(productId, price)) }) { body ->
            requireSuccess(body.code, body.msg, "购买失败")
            body.data.id
        }
}
