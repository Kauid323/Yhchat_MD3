package com.yhchat.canary.data.endpoint.user

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.model.DeviceInfo
import com.yhchat.canary.proto.yh.ClientsResponse
import javax.inject.Inject
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Tag

class GetOnlineDevices @Inject constructor(private val client: YhClient) {
    internal interface Api {
        @GET("v1/user/clients")
        suspend fun call(@Tag session: AccountSession): Response<ResponseBody>
    }

    private val api = client.endpoint(Api::class.java)

    internal suspend operator fun invoke(owner: AccountSession): Result<List<DeviceInfo>> =
        client.protobuf(
            owner.userId,
            { session ->
                check(session.version == owner.version) { "当前账号已切换" }
                api.call(session)
            },
            ClientsResponse.parser()
        ) { body ->
            requireSuccess(body.header.codeValue, body.header.message, "获取在线设备失败")
            body.devicesList.map { device ->
                check(device.userId.isBlank() || device.userId == owner.userId) { "设备账号不匹配" }
                DeviceInfo(
                    userId = owner.userId,
                    platform = device.platform,
                    deviceId = device.deviceId,
                    loginTimestamp = device.loginTimestamp
                )
            }
        }
}
