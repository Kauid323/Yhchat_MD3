package com.yhchat.canary.data.endpoint.friend

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.protobufBody
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.FriendRequestPage
import com.yhchat.canary.data.model.FriendRequestRecord
import com.yhchat.canary.proto.yh.FriendRequestListRequest
import com.yhchat.canary.proto.yh.FriendRequestListResponse
import okhttp3.RequestBody
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag
import javax.inject.Inject

class ListFriendRequests @Inject constructor(private val client: YhClient) {
    internal interface Api {
        @POST("v1/friend/request-list")
        suspend fun call(@Tag session: AccountSession, @Body body: RequestBody): Response<ResponseBody>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(owner: SessionOwner): Result<FriendRequestPage> =
        client.protobuf(owner, { session ->
            // Keep server-default pagination until the UI supports loading additional pages.
            api.call(session, FriendRequestListRequest.getDefaultInstance().protobufBody())
        }, FriendRequestListResponse.parser()) { response ->
            requireSuccess(response.header.codeValue, response.header.message, "获取申请列表失败")
            FriendRequestPage(
                requests = response.friendRequestsList.filterNot {
                    it.agree == 0L && it.ignore == 1L
                }.map { item ->
                    FriendRequestRecord(
                        requestId = item.requestId,
                        receiverName = item.recvNickname,
                        receiverAvatar = item.recvAvatarUrl,
                        name = item.senderNickname,
                        avatar = item.senderAvatarUrl,
                        groupName = item.groupName,
                        groupAvatar = item.groupAvatarUrl,
                        inviterId = item.senderId.ifBlank { item.userId },
                        sourceType = item.chatTypeValue,
                        targetType = item.typ.toInt(),
                        targetId = item.chatId,
                        receiverId = item.recvId,
                        result = item.agree.toInt(),
                        processedAt = item.agreeTime,
                        inviteAt = item.createTime,
                        inviteAtStr = item.createTimeText,
                        botName = item.botName,
                        botAvatar = item.botAvatarUrl,
                        processorName = item.operatorNickname,
                        note = item.remark
                    )
                },
                total = response.total.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt(),
                pending = response.nothandleTotal.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
            )
        }
}
