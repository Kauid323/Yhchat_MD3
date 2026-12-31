package com.yhchat.canary.data.endpoint.expression

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.BaseResponse
import com.yhchat.canary.data.model.ExpressionActionRequest
import javax.inject.Inject
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag

class CreateExpression @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal interface Api {
        @POST("v1/expression/create")
        suspend fun call(@Tag session: AccountSession, @Body request: ExpressionActionRequest): Response<BaseResponse>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(imageUrl: String): Result<Unit> =
        client.authenticated(owner, { session ->
            api.call(session, ExpressionActionRequest(url = imageUrl))
        }) { body ->
            if (body.code != 200) requireSuccess(body.code, body.message, "添加图片到收藏失败")
            Unit
        }
}
