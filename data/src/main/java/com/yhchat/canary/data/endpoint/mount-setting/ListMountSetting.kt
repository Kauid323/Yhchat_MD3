package com.yhchat.canary.data.endpoint.mountsetting

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.model.MountSettingRequest
import com.yhchat.canary.data.model.MountSettingResponse
import com.yhchat.canary.data.model.MountSetting
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag
import javax.inject.Inject

class ListMountSetting @Inject constructor(private val client: YhClient) {
    internal interface Api {
        @POST("v1/mount-setting/list")
        suspend fun call(@Tag session: AccountSession, @Body request: MountSettingRequest): Response<MountSettingResponse>
    }

    private val api = client.endpoint(Api::class.java)

    internal suspend operator fun invoke(owner: AccountSession, request: MountSettingRequest): Result<List<MountSetting>> =
        client.authenticated(owner.userId, { session ->
            check(session.version == owner.version) { "当前账号已切换" }
            api.call(session, request)
        }) { response ->
            requireSuccess(response.code, response.msg, "加载挂载点失败")
            response.data?.list.orEmpty()
        }
}
