package com.yhchat.canary.data.endpoint.expression

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.Expression
import com.yhchat.canary.data.model.ExpressionListResponse
import javax.inject.Inject
import retrofit2.Response
import retrofit2.http.POST
import retrofit2.http.Tag

class ListExpressions @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal interface Api {
        @POST("v1/expression/list")
        suspend fun call(@Tag session: AccountSession): Response<ExpressionListResponse>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(): Result<List<Expression>> =
        client.authenticated(owner, { api.call(it) }) { body ->
            requireSuccess(body.code, body.msg, "获取表情列表失败")
            body.data?.expression.orEmpty()
        }
}
