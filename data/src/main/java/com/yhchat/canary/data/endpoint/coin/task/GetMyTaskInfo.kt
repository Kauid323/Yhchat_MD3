package com.yhchat.canary.data.endpoint.coin.task

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import javax.inject.Inject
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag
import com.yhchat.canary.data.model.MyTaskInfoResponse

class GetMyTaskInfo @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal interface Api {
        @POST("v1/coin/task/my-task-info")
        suspend fun call(@Tag session: AccountSession): Response<MyTaskInfoResponse>
    }
    private val api = client.endpoint(Api::class.java)
    suspend operator fun invoke() =
        client.authenticated(owner, api::call) { body ->
            requireSuccess(body.code, body.msg, "获取金币任务信息失败")
            body.data
        }
}
