package com.yhchat.canary.data.endpoint.instruction

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.protobufBody
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.model.Instruction
import com.yhchat.canary.proto.instruction.instruction_list
import com.yhchat.canary.proto.yh.GetBotInstructionRequest
import javax.inject.Inject
import okhttp3.RequestBody
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag

/** POST /v1/instruction/list */
class GetBotInstructionList @Inject constructor(private val client: YhClient) {
    internal interface Api {
        @POST("v1/instruction/list")
        suspend fun call(
            @Tag session: AccountSession,
            @Body body: RequestBody
        ): Response<ResponseBody>
    }

    private val api = client.endpoint(Api::class.java)
    private val version = client.sessionVersion()

    // full.proto 的响应只定义了单个 data，兼容定义保留重复项和指令描述。
    suspend operator fun invoke(botId: String): Result<List<Instruction>> =
        client.protobuf(null, { session ->
            check(session.version == version) { "当前账号已切换，请重新打开页面" }
            val request = GetBotInstructionRequest.newBuilder().setBotId(botId).build()
            api.call(session, request.protobufBody())
        }, instruction_list.parser()) { response ->
            requireSuccess(response.status.code.toInt(), response.status.msg, "获取机器人指令失败")
            response.dataList.map { item ->
                Instruction(
                    botId = item.botId,
                    botName = "",
                    name = item.commandName,
                    desc = item.commandDescription,
                    id = item.commandId,
                    type = item.instructionType.toInt(),
                    defaultText = item.defaultText,
                    form = item.botSettingsJson
                )
            }
        }
}
