package com.yhchat.canary.data.endpoint.bot

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.protobufBody
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.BotBoardEntry
import com.yhchat.canary.proto.bot.board
import com.yhchat.canary.proto.yh.BoardRequest
import javax.inject.Inject
import okhttp3.RequestBody
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag

class GetBotBoard @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal interface Api {
        @POST("v1/bot/board")
        suspend fun call(@Tag session: AccountSession, @Body body: RequestBody): Response<ResponseBody>
    }

    private val api = client.endpoint(Api::class.java)

    // Groups may repeat field 2. The singular BoardResponse.data would merge their boards.
    suspend operator fun invoke(chatId: String, chatType: Int): Result<List<BotBoardEntry>> =
        client.protobuf(owner, { session ->
            val request = BoardRequest.newBuilder().setId(chatId).setChatTypeValue(chatType).build()
            api.call(session, request.protobufBody())
        }, board.parser()) { response ->
            requireSuccess(response.status.code, response.status.msg, "获取机器人看板失败")
            response.boardList.map { item ->
                BotBoardEntry(
                    botId = item.botId,
                    chatId = item.chatId,
                    chatType = item.chatType,
                    content = item.content,
                    contentType = item.contentType,
                    lastUpdateTime = item.lastUpdateTime,
                    botName = item.botName
                )
            }
        }
}
