package com.yhchat.canary.data.endpoint.group

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.protobufBody
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.model.GroupBot
import com.yhchat.canary.data.model.Instruction
import com.yhchat.canary.data.model.MenuButton
import com.yhchat.canary.proto.yh.BotListRequest
import com.yhchat.canary.proto.yh.GroupBotResponse
import okhttp3.RequestBody
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag
import javax.inject.Inject

/** POST /v1/group/bot-list */
class ListGroupBots @Inject constructor(private val client: YhClient) {
    internal interface Api {
        @POST("v1/group/bot-list")
        suspend fun call(@Tag session: AccountSession, @Body body: RequestBody): Response<ResponseBody>
    }

    private val api = client.endpoint(Api::class.java)
    private val version = client.sessionVersion()

    private suspend fun <T> fetch(groupId: String, decode: (GroupBotResponse) -> T): Result<T> =
        client.protobuf(null, { session ->
            check(session.version == version) { "当前账号已切换，请重新打开页面" }
            val request = BotListRequest.newBuilder().setGroupId(groupId).build()
            api.call(session, request.protobufBody())
        }, GroupBotResponse.parser()) { response ->
            requireSuccess(response.header.codeValue, response.header.message, "获取群机器人列表失败")
            decode(response)
        }

    suspend operator fun invoke(groupId: String): Result<List<GroupBot>> =
        fetch(groupId) { it.bots() }

    private fun GroupBotResponse.bots() = botList.map { bot ->
        GroupBot(
            botId = bot.botId,
            name = bot.botName,
            avatarUrl = bot.botAvatar,
            introduction = bot.botDescription,
            headcount = bot.headcount,
            hasSettings = bot.settingJson.isNotBlank()
        )
    }

    data class ChatControls(val bots: List<GroupBot>, val buttons: List<MenuButton>)

    suspend fun chatControls(groupId: String): Result<ChatControls> =
        fetch(groupId) { response ->
            val buttons = response.menuList.map { menu ->
                MenuButton(
                    id = menu.id,
                    botId = menu.botId,
                    name = menu.name,
                    content = menu.param,
                    menuType = menu.menuType,
                    createTime = menu.createTime,
                    menuAction = menu.menuAction,
                    select = menu.status
                )
            }
            ChatControls(response.bots(), buttons)
        }

    internal suspend fun instructions(groupId: String): Result<List<Instruction>> =
        fetch(groupId) { response ->
            response.instructionList.map { instruction ->
                Instruction(
                    botId = instruction.botId,
                    botName = instruction.botName,
                    name = instruction.name,
                    desc = instruction.desc,
                    id = instruction.id,
                    sort = instruction.sort.toInt(),
                    type = instruction.instructionType,
                    hintText = instruction.hintText,
                    defaultText = instruction.defaultText,
                    form = instruction.customJson
                )
            }
        }
}
