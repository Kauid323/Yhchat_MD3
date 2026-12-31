package com.yhchat.canary.data.sync

import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.endpoint.bot.console.ListMyBots
import com.yhchat.canary.data.endpoint.bot.ResetBotToken
import javax.inject.Inject

/** Display-only bot credentials, never the signed-in user's authentication header. */
class BotConnection internal constructor(private val owner: SessionOwner, private val value: String) {
    fun displayValue(): String = if (owner.currentUserId() != null) value else ""
    override fun toString(): String = "BotConnection(redacted)"
}

class BotSettingsSync @Inject constructor(
    private val owner: SessionOwner,
    private val listMyBots: ListMyBots,
    private val reset: ResetBotToken
) {
    class Settings internal constructor(val connection: BotConnection, val link: String)

    suspend fun load(botId: String): Result<Settings> {
        val bots = listMyBots.fetch().getOrElse { return Result.failure(it) }
        val bot = bots.firstOrNull { it.botId == botId }
            ?: return Result.failure(IllegalStateException("未找到当前账号管理的机器人"))
        return Result.success(Settings(BotConnection(owner, bot.token.orEmpty()), bot.link.orEmpty()))
    }

    suspend fun rotate(botId: String): Result<BotConnection> =
        reset(botId).map { BotConnection(owner, it) }
}
