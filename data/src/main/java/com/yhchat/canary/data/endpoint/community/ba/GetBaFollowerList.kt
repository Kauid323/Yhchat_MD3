package com.yhchat.canary.data.endpoint.community.ba

import com.yhchat.canary.data.api.BaFollowerListRequest
import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.BaFollowerListResponse
import javax.inject.Inject
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag

class GetBaFollowerList @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal interface Api {
        @POST("v1/community/ba/follower-list")
        suspend fun call(
            @Tag session: AccountSession,
            @Body request: BaFollowerListRequest
        ): Response<BaFollowerListResponse>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(
        baId: Int,
        size: Int = 20,
        page: Int = 1,
        memberName: String = ""
    ): Result<BaFollowerListResponse> =
        client.authenticated(owner, { session ->
            api.call(session, BaFollowerListRequest(id = baId, size = size, page = page, memberName = memberName))
        }) { body ->
            requireSuccess(body.code, body.msg, "获取分区关注者失败")
            val data = checkNotNull(body.data) { "获取分区关注者失败：缺少数据" }
            body.copy(data = data.copy(followers = data.followers.orEmpty()), msg = body.msg.orEmpty())
        }
}
