package com.yhchat.canary.data.model

import com.google.gson.annotations.SerializedName

/**
 * 删除好友/群聊/机器人请求
 */
data class DeleteFriendRequest(
    @SerializedName("chatId")
    val chatId: String,  // 目标对象ID
    
    @SerializedName("chatType")
    val chatType: Int  // 目标对象类别，1-用户，2-群聊，3-机器人
)

/**
 * 处理好友申请请求
 */
data class AgreeApplyRequest(
    @SerializedName("id")
    val id: Long,  // 申请ID
    
    @SerializedName("agree")
    val agree: Int  // 1-通过请求，2-拒绝请求，3-显示请求过期，4-显示已解散
)

data class FriendRequestRecord(
    val requestId: Long,
    val receiverName: String,
    val receiverAvatar: String,
    val name: String,
    val avatar: String,
    val groupName: String,
    val groupAvatar: String,
    val inviterId: String,
    val sourceType: Int,
    val targetType: Int,
    val targetId: String,
    val receiverId: String,
    val result: Int,
    val processedAt: Long,
    val inviteAt: Long,
    val inviteAtStr: String,
    val botName: String,
    val botAvatar: String,
    val processorName: String,
    val note: String
) {
    val usesGroupAgreeInvite: Boolean
        get() = inviterId.isNotBlank() && (
            sourceType in 2..3 || targetType in 2..3 || groupName.isNotBlank() || botName.isNotBlank()
        )
}

data class FriendRequestPage(
    val requests: List<FriendRequestRecord> = emptyList(),
    val total: Int = 0,
    val pending: Int = 0
)
