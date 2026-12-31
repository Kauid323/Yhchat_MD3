package com.yhchat.canary.data.api

import com.google.gson.annotations.SerializedName

/**
 * 编辑机器人群权限请求。
 * 新版接口只传要改的那几项：`permissions: { "allowXxx": true }`，未传的项保持不变。
 */
data class BotGroupPermissionEditRequest(
    @SerializedName("botId")
    val botId: String,
    @SerializedName("groupId")
    val groupId: String,
    @SerializedName("permissions")
    val permissions: Map<String, Boolean>
)

data class BotGroupPermissionGetRequest(
    @SerializedName("botId")
    val botId: String,
    @SerializedName("groupId")
    val groupId: String
)

/**
 * 读取机器人设置。注意请求里叫 chatId，提交时叫 groupId —— 这是服务端的命名不一致，
 * 不是笔误，两边都按文档来。
 */
data class BotUserSettingsGetRequest(
    @SerializedName("botId")
    val botId: String,
    @SerializedName("chatId")
    val chatId: String
)

data class BotGroupPermissionGetResponse(
    @SerializedName("code")
    val code: Int,
    @SerializedName("data")
    val data: BotGroupPermissionData?,
    @SerializedName("msg")
    val msg: String
)

data class BotGroupPermissionData(
    // 顶层仍保留四个 0/1 字段（部分客户端还在读），真正驱动界面的是 permissions 列表
    @SerializedName("allowEditGroupInfo")
    val allowEditGroupInfo: Int = 0,
    @SerializedName("allowGagMember")
    val allowGagMember: Int = 0,
    @SerializedName("allowRemoveMember")
    val allowRemoveMember: Int = 0,
    @SerializedName("allowGroupTagManage")
    val allowGroupTagManage: Int = 0,
    @SerializedName("allowGetGroupMembers")
    val allowGetGroupMembers: Int = 0,
    @SerializedName("permissions")
    val permissions: List<BotGroupPermissionItem>? = null
)

/**
 * 群权限列表里的一项。name/description 由服务端下发，界面直接用，不在本地硬编码文案。
 */
data class BotGroupPermissionItem(
    @SerializedName("key")
    val key: String,
    @SerializedName("name")
    val name: String = "",
    @SerializedName("description")
    val description: String = "",
    @SerializedName("enabled")
    val enabled: Boolean = false
)
