package com.yhchat.canary.data.endpoint.group

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.protobufBody
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.GroupMemberInfo
import com.yhchat.canary.proto.yh.GroupMemberListRequest
import com.yhchat.canary.proto.yh.GroupMemberListResponse
import com.yhchat.canary.proto.yh.RequestPagination
import okhttp3.RequestBody
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag
import javax.inject.Inject

class ListGroupMembers @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal interface Api {
        @POST("v1/group/list-member")
        suspend fun call(@Tag session: AccountSession, @Body body: RequestBody): Response<ResponseBody>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(
        groupId: String,
        size: Int = 50,
        page: Int = 1,
        keywords: String = ""
    ): Result<List<GroupMemberInfo>> = client.protobuf(owner, { session ->
        val request = GroupMemberListRequest.newBuilder()
            .setPagination(RequestPagination.newBuilder().setSize(size).setPage(page))
            .setGroupId(groupId)
            .setMemberName(keywords)
            .build()
        api.call(session, request.protobufBody())
    }, GroupMemberListResponse.parser()) { response ->
        requireSuccess(response.header.codeValue, response.header.message, "获取群成员失败")
        response.membersList.map { member ->
            GroupMemberInfo(
                userId = member.user.userId,
                name = member.user.nickname,
                avatarUrl = member.user.avatarUrl,
                isVip = member.user.isVip == 1L,
                permissionLevel = member.userLevel,
                gagTime = member.gag,
                isGag = member.isGagging == 1L
            )
        }
    }
}
