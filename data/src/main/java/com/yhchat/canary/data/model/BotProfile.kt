package com.yhchat.canary.data.model

data class BotProfile(
    val botId: String,
    val name: String,
    val nameId: Long,
    val avatarUrl: String,
    val avatarId: Long,
    val introduction: String,
    val createBy: String,
    val createTime: Long,
    val headcount: Long,
    val isPrivate: Boolean,
    val stopped: Boolean,
    val alwaysAgree: Boolean,
    val doNotDisturb: Boolean,
    val pinned: Boolean,
    val groupLimit: Boolean
) {
    fun asBotInfo() = BotInfo(
        id = 0, botId = botId, nickname = name, nicknameId = nameId.toInt(),
        avatarId = avatarId.toInt(), avatarUrl = avatarUrl, introduction = introduction,
        createBy = createBy, createTime = createTime, headcount = headcount.toInt(),
        isPrivate = if (isPrivate) 1 else 0
    )
}

data class BotBoardEntry(
    val botId: String,
    val chatId: String,
    val chatType: Int,
    val content: String,
    val contentType: Int,
    val lastUpdateTime: Long,
    val botName: String
)
