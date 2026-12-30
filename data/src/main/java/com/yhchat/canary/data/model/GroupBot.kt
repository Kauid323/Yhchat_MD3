package com.yhchat.canary.data.model

/** 群机器人列表中供界面使用的稳定模型，隔离 protobuf wire 类型。 */
data class GroupBot(
    val botId: String,
    val name: String,
    val avatarUrl: String,
    val introduction: String,
    val headcount: Long,
    val hasSettings: Boolean
)
