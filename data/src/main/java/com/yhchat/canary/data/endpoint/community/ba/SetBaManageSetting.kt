package com.yhchat.canary.data.endpoint.community.ba

import com.yhchat.canary.data.api.BaManageSettingRequest
import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.ApiStatus
import javax.inject.Inject
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag

class SetBaManageSetting @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal interface Api {
        @POST("v1/community/ba/manage-setting")
        suspend fun call(@Tag session: AccountSession, @Body request: BaManageSettingRequest): Response<ApiStatus>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(baId: Int, userId: String, userLevel: Int): Result<ApiStatus> =
        client.authenticated(owner, { session ->
            api.call(session, BaManageSettingRequest(baId = baId, userId = userId, userLevel = userLevel))
        }) { body ->
            requireSuccess(body.code, body.message, "设置分区管理权限失败")
            body
        }
}
