package com.yhchat.canary.data.endpoint.grouptag

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.GroupTag
import com.yhchat.canary.data.model.GroupTagListRequest
import com.yhchat.canary.data.model.GroupTagListResponse
import javax.inject.Inject
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag

class ListGroupTags @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal interface Api {
        @POST("v1/group-tag/list")
        suspend fun call(@Tag session: AccountSession, @Body request: GroupTagListRequest): Response<GroupTagListResponse>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(groupId: String, page: Int = 1, size: Int = 50, searchTag: String = ""): Result<List<GroupTag>> =
        client.authenticated(owner, { session -> api.call(session, GroupTagListRequest(groupId, size, page, searchTag)) }) { response ->
            requireSuccess(response.code, response.msg, "获取标签列表失败")
            response.data?.list.orEmpty()
        }
}
