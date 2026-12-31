package com.yhchat.canary.data.endpoint.group

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.protobufBody
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.GroupDetail
import com.yhchat.canary.proto.yh.GroupEditRequest
import com.yhchat.canary.proto.yh.ThinResponse
import okhttp3.RequestBody
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag
import javax.inject.Inject

class EditGroup @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal interface Api {
        @POST("v1/group/edit-group")
        suspend fun call(@Tag session: AccountSession, @Body body: RequestBody): Response<ResponseBody>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(group: GroupDetail): Result<Unit> =
        client.protobuf(owner, { session ->
            val request = GroupEditRequest.newBuilder()
                .setChatId(group.groupId)
                .setName(group.name)
                .setIntroduction(group.introduction)
                .setAvatarUrl(group.avatarUrl)
                .setAlwaysAgree(if (group.directJoin) 1L else 0L)
                .setReadHistory(if (group.historyMsgEnabled) 1L else 0L)
                .setCategory(group.categoryName)
                .setCategoryId(group.categoryId)
                .setPrivate(if (group.isPrivate) 1 else 0)
                .setHideMember(if (group.hideGroupMembers) 1L else 0L)
                .build()
            api.call(session, request.protobufBody())
        }, ThinResponse.parser()) { response ->
            requireSuccess(response.header.codeValue, response.header.message, "编辑群信息失败")
        }
}
