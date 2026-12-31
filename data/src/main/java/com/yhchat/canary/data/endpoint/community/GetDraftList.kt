package com.yhchat.canary.data.endpoint.community

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.Draft
import com.yhchat.canary.data.model.DraftListResponse
import javax.inject.Inject
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Tag

class GetDraftList @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal interface Api {
        @GET("v1/community/drafts")
        suspend fun call(@Tag session: AccountSession): Response<DraftListResponse>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(): Result<List<Draft>> =
        client.authenticated(owner, api::call) { body ->
            requireSuccess(body.code, body.msg, "获取草稿列表失败")
            checkNotNull(body.data) { "未获取到草稿数据" }.drafts.orEmpty().map { it.toDraft() }
        }
}
