package com.yhchat.canary.data.endpoint.instruction

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.model.BaseResponse
import com.yhchat.canary.data.model.EditInstructionRequest
import javax.inject.Inject
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag

class EditInstruction @Inject constructor(private val client: YhClient) {
    internal interface Api {
        @POST("v1/instruction/edit")
        suspend fun call(
            @Tag session: AccountSession,
            @Body request: EditInstructionRequest
        ): Response<BaseResponse>
    }

    private val api = client.endpoint(Api::class.java)
    private val version = client.sessionVersion()

    suspend operator fun invoke(request: EditInstructionRequest): Result<Unit> =
        client.authenticated(null, { session ->
            check(session.version == version) { "当前账号已切换，请重新打开页面" }
            api.call(session, request)
        }) { body ->
            val failure = if (request.delFlag == 1) "删除机器人指令失败" else "编辑机器人指令失败"
            requireSuccess(body.code, body.message, failure)
        }
}
