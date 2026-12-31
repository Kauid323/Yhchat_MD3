package com.yhchat.canary.data.model

data class BotUsagePage<T>(val items: List<T>, val total: Int)

data class BotUsageUser(
    val userId: String,
    val name: String,
    val avatarUrl: String,
    val isVip: Boolean
)

data class BotUsageGroup(
    val groupId: String,
    val name: String,
    val avatarUrl: String
)
