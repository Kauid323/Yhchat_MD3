package com.yhchat.canary.plugin

import android.content.Context
import com.seanproctor.lua.LuaState
import com.seanproctor.lua.LuaValue
import com.yhchat.canary.data.di.EndpointAccess
import com.yhchat.canary.data.local.SecureTokenStorage
import com.yhchat.canary.data.model.ChatMessage
import com.yhchat.canary.data.model.MessageContent
import com.yhchat.canary.data.model.MessageSender
import com.yhchat.canary.data.model.SendMessagePayload
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking

internal object PluginMessageFunctions {
    fun register(
        state: LuaState,
        context: Context,
        pluginId: String,
        beforeCall: () -> Unit = {},
        resolve: (LuaValue) -> String = { value -> when (value) {
            is LuaValue.Str -> value.value
            is LuaValue.Integer -> value.value.toString()
            else -> error("消息参数必须是字符串或整数")
        } }
    ) {
        fun field(args: List<LuaValue>, name: String, position: Int): String {
            val table = args.firstOrNull() as? LuaValue.Table
            val raw = if (table != null) table[LuaValue.Str(name)] else args.getOrNull(position)
            return raw?.takeUnless { it == LuaValue.Nil }?.let(resolve).orEmpty()
        }
        for (sending in listOf(true, false)) {
            val name = if (sending) "sendMessage" else "recallMessage"
            state.registerTraced(context, pluginId, name) { args ->
                beforeCall()
                val owner = checkNotNull(PluginSession.findPlugin(pluginId)) { "插件已停用" }
                check("user_bot" in owner.manifest.permissions || "all" in owner.manifest.permissions) { "permission denied: user_bot" }
                val result = runCatching {
                    val chatId = field(args, "chatId", 0)
                    val chatType = field(args, "chatType", 1).toIntOrNull()
                    val text = field(args, if (sending) "content" else "msgId", 2)
                    val quote = field(args, "quoteMsgId", 3).takeIf { it.isNotBlank() }
                    require(chatId.isNotBlank() && chatType != null && chatType in 1..3) { "需要 chatId 和 chatType（1/2/3）" }
                    require(text.isNotBlank()) { if (sending) "content 不能为空" else "msgId 不能为空" }
                    runBlocking(Dispatchers.IO) {
                        val secure = SecureTokenStorage.getInstance(context)
                        val userId = checkNotNull(secure.getUserId()) { "请先登录" }
                        val token = checkNotNull(secure.getUserToken()) { "请先登录" }
                        beforeCall()
                        check(token.isNotBlank() && secure.getUserId() == userId && secure.getUserToken() == token && PluginSession.findPlugin(pluginId) === owner) { "账号或插件已停用" }
                        val endpoint = EndpointAccess.from(context).sendMessage()
                        val id = if (sending) endpoint.sendWithId(chatId, chatType,
                            SendMessagePayload(contentType = 1, text = text, quoteMsgId = quote)).getOrThrow()
                        else {
                            val repository = com.yhchat.canary.data.di.RepositoryFactory.getMessageRepository(context)
                            check(repository.recallMessage(chatId, chatType, text, expectedToken = token).getOrThrow()) { "撤回失败" }
                            text
                        }
                        val account = runCatching {
                            com.yhchat.canary.data.local.AppDatabase.getDatabase(context)
                                .savedAccountDao().getAccount(userId)
                        }.getOrNull()
                        if (secure.getUserId() == userId && secure.getUserToken() == token) {
                            PluginSystem.publishLocalMessage?.invoke(sending, ChatMessage(
                                msgId = id,
                                sender = MessageSender(if (sending) userId else "", 1,
                                    if (sending) account?.name.orEmpty() else "",
                                    if (sending) account?.avatarUrl.orEmpty() else ""),
                                direction = if (sending) "right" else "left", contentType = 1,
                                content = MessageContent(text = if (sending) text else ""),
                                sendTime = if (sending) System.currentTimeMillis() else 0L,
                                chatId = chatId, chatType = chatType, quoteMsgId = quote
                            ), userId)
                        }
                        id
                    }
                }
                val table = state.eval("return {}").single() as LuaValue.Table
                table[LuaValue.Str("successful")] = LuaValue.Bool(result.isSuccess)
                result.onSuccess { table[LuaValue.Str("msgId")] = LuaValue.Str(it) }.onFailure {
                    table[LuaValue.Str("error")] = LuaValue.Str(it.message ?: "消息操作失败")
                    PluginLogger.warn(context, pluginId, "$name failed: ${it.message}")
                }
                listOf(table)
            }
        }
    }
}
