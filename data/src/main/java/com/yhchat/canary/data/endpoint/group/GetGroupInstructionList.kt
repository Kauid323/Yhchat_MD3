package com.yhchat.canary.data.endpoint.group

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.model.GroupIdRequest
import com.yhchat.canary.data.model.Instruction
import com.yhchat.canary.data.model.InstructionListResponse
import javax.inject.Inject
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag

/** POST /v1/group/instruction-list */
class GetGroupInstructionList @Inject constructor(private val client: YhClient) {
    internal interface Api {
        @POST("v1/group/instruction-list")
        suspend fun call(
            @Tag session: AccountSession,
            @Body request: GroupIdRequest
        ): Response<InstructionListResponse>
    }

    private val api = client.endpoint(Api::class.java)
    private val version = client.sessionVersion()

    suspend operator fun invoke(groupId: String): Result<List<Instruction>> =
        client.authenticated(null, { session ->
            check(session.version == version) { "当前账号已切换，请重新打开页面" }
            api.call(session, GroupIdRequest(groupId))
        }) { response ->
            requireSuccess(response.code, response.msg, "获取群指令失败")
            response.data?.instructions.orEmpty()
        }
}
