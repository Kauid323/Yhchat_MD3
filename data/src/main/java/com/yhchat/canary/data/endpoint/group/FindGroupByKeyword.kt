package com.yhchat.canary.data.endpoint.group

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.protobufBody
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.GroupDetail
import com.yhchat.canary.proto.yh.CodeStatus
import com.yhchat.canary.proto.yh.Group
import com.yhchat.canary.proto.yh.InfoAddFriendRequest
import com.yhchat.canary.proto.yh.InfoAddFriendResponse
import okhttp3.RequestBody
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag
import javax.inject.Inject

class FindGroupByKeyword @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal interface Api {
        @POST("v1/group/info-add-friend")
        suspend fun call(@Tag session: AccountSession, @Body body: RequestBody): Response<ResponseBody>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(keyword: String): Result<GroupDetail> {
        val trimmed = keyword.trim()
        if (trimmed.isEmpty()) return Result.failure(IllegalArgumentException("请输入群口令"))
        return client.protobuf(owner, { session ->
            val request = InfoAddFriendRequest.newBuilder().setKeyword(trimmed).build()
            api.call(session, request.protobufBody())
        }, InfoAddFriendResponse.parser()) { response ->
            check(response.header.code == CodeStatus.CS_SUCCESS && response.hasData()) {
                response.header.message.ifBlank { "未找到对应的群聊" }
            }
            response.data.toGroupDetail()
        }
    }
}

internal fun Group.toGroupDetail() = GroupDetail(
    groupId = groupId,
    name = name,
    avatarUrl = avatarUrl,
    introduction = introduction,
    memberCount = headcount.toInt(),
    createBy = createBy,
    directJoin = alwaysAgree == 1L,
    permissionLevel = myLevel.toInt(),
    historyMsgEnabled = readHistory == 1L,
    categoryName = category,
    categoryId = categoryId,
    isPrivate = getPrivate() == 1,
    doNotDisturb = noNotify == 1,
    hideGroupMembers = hideMember == 1L,
    denyMembersUploadToGroupDisk = stopMemberUploadGroupFile == 1L,
    communityId = baId,
    communityName = baName,
    isTop = isSticky == 1L,
    adminIds = adminsList,
    ownerId = masterId,
    limitedMsgType = msgTypeLimit,
    avatarId = avatarId,
    recommendation = isRecommend.toInt(),
    myGroupNickname = myGroupNickname.ifEmpty { null },
    groupCode = keyword.ifEmpty { null },
    autoDeleteMessage = autoDeleteMessage,
    unbanTimestamp = banEndTime.takeIf { it > 0 },
    banReason = banReason.takeIf { it.isNotBlank() }
)
