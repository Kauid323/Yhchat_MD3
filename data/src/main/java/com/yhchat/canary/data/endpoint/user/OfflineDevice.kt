package com.yhchat.canary.data.endpoint.user

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.model.ApiStatus
import com.yhchat.canary.data.model.DeviceOfflineRequest
import javax.inject.Inject
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag

class OfflineDevice @Inject constructor(private val client: YhClient) {
    internal interface Api {
        @POST("v1/user/device-offline")
        suspend fun call(
            @Tag session: AccountSession,
            @Body request: DeviceOfflineRequest
        ): Response<ApiStatus>
    }

    private val api = client.endpoint(Api::class.java)

    internal suspend operator fun invoke(owner: AccountSession, deviceId: String): Result<Unit> {
        if (deviceId.isBlank()) return Result.failure(IllegalArgumentException("设备ID为空"))
        return client.command(owner.userId, "下线失败") { session ->
            check(session.version == owner.version) { "当前账号已切换" }
            api.call(session, DeviceOfflineRequest(deviceId))
        }
    }
}
