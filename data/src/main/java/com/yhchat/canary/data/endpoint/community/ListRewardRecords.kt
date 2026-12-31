package com.yhchat.canary.data.endpoint.community

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import javax.inject.Inject
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag
import com.yhchat.canary.data.model.RewardRecordRequest
import com.yhchat.canary.data.model.RewardRecordResponse

class ListRewardRecords @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal interface Api {
        @POST("v1/community/reward-record")
        suspend fun call(@Tag session: AccountSession, @Body request: RewardRecordRequest): Response<RewardRecordResponse>
    }
    private val api = client.endpoint(Api::class.java)
    suspend operator fun invoke(type: String, size: Int = 20, page: Int = 1) =
        client.authenticated(owner, { session -> api.call(session, RewardRecordRequest(type, size, page)) }) { body ->
            requireSuccess(body.code, body.msg, "获取打赏记录失败")
            body.data.rewards
        }
}
