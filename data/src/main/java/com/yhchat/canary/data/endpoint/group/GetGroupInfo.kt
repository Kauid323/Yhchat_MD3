package com.yhchat.canary.data.endpoint.group

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.protobufBody
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.GroupDetail
import com.yhchat.canary.proto.yh.GroupInfoRequest
import com.yhchat.canary.proto.yh.GroupInfoResponse
import okhttp3.RequestBody
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag
import javax.inject.Inject

class GetGroupInfo @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal interface Api {
        @POST("v1/group/info")
        suspend fun call(@Tag session: AccountSession, @Body body: RequestBody): Response<ResponseBody>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(groupId: String): Result<GroupDetail> =
        client.protobuf(owner, { session ->
            val request = GroupInfoRequest.newBuilder().setGroupId(groupId).build()
            api.call(session, request.protobufBody())
        }, GroupInfoResponse.parser()) { response ->
            requireSuccess(response.header.codeValue, response.header.message, "获取群详情失败")
            check(response.hasGroup() && response.group.groupId == groupId) { "群详情与请求不匹配" }
            response.group.toGroupDetail()
        }
}
