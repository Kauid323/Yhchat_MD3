package com.yhchat.canary.data.endpoint.group

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.model.GroupInfoResponse
import com.yhchat.canary.data.model.GroupInfoResponseGroupData
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import javax.inject.Inject

class GetPublicGroupInfo @Inject constructor(private val client: YhClient) {
    internal interface Api {
        @POST("v1/group/group-info")
        suspend fun call(@Body body: Map<String, String>): Response<GroupInfoResponse>
    }

    private val api = client.publicWebEndpoint(Api::class.java)

    suspend operator fun invoke(groupId: String): Result<GroupInfoResponseGroupData> =
        client.publicWeb({ api.call(mapOf("groupId" to groupId)) }) { reply ->
            requireSuccess(reply.code, reply.msg, "获取群聊信息失败")
            requireNotNull(reply.data?.group) { "未返回群聊信息" }
        }
}
