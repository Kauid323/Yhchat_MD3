package com.yhchat.canary.data.endpoint.mountsetting

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.model.MountSettingCreateRequest
import com.yhchat.canary.data.model.ApiStatus
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag
import javax.inject.Inject

class CreateMountSetting @Inject constructor(private val client: YhClient) {
    internal interface Api {
        @POST("v1/mount-setting/create")
        suspend fun call(@Tag session: AccountSession, @Body request: MountSettingCreateRequest): Response<ApiStatus>
    }

    private val api = client.endpoint(Api::class.java)

    internal suspend operator fun invoke(owner: AccountSession, request: MountSettingCreateRequest): Result<Unit> =
        client.command(owner.userId, "创建挂载点失败") { session ->
            check(session.version == owner.version) { "当前账号已切换" }
            api.call(session, request)
        }
}
