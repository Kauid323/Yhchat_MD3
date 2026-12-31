package com.yhchat.canary.data.endpoint.grouptag

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.protobufBody
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.GroupMemberInfo
import com.yhchat.canary.data.model.TagMembersData
import com.yhchat.canary.proto.group.tag_member
import com.yhchat.canary.proto.yh.TagMemberRequest
import javax.inject.Inject
import okhttp3.RequestBody
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag

class ListTagMembers @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal interface Api {
        @POST("v1/group-tag/members")
        suspend fun call(@Tag session: AccountSession, @Body request: RequestBody): Response<ResponseBody>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(groupId: String, tagId: Long, page: Int = 1, size: Int = 50): Result<TagMembersData> =
        client.protobuf(owner, { session ->
            val request = TagMemberRequest.newBuilder()
                .setData(TagMemberRequest.Data.newBuilder().setSize(size).setPage(page))
                .setGroupId(groupId).setTagId(tagId).build()
            api.call(session, request.protobufBody())
        }, tag_member.parser()) { response ->
            requireSuccess(response.status.code, response.status.msg, "获取标签成员失败")
            val members = response.userList.map { user ->
                GroupMemberInfo(
                    userId = user.userInfo.userId,
                    name = user.userInfo.name,
                    avatarUrl = user.userInfo.avatarUrl,
                    isVip = user.userInfo.isVip == 1,
                    permissionLevel = user.permissionLevel,
                    gagTime = user.gagTime,
                    isGag = user.isGag == 1
                )
            }
            TagMembersData(members, response.total)
        }
}
