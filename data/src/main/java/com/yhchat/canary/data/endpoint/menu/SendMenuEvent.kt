package com.yhchat.canary.data.endpoint.menu

import com.google.gson.annotations.SerializedName
import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.model.ApiStatus
import javax.inject.Inject
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag

class SendMenuEvent @Inject constructor(private val client: YhClient) {
    internal data class Request(
        @SerializedName("id") val id: Long,
        @SerializedName("chatId") val chatId: String,
        @SerializedName("chatType") val chatType: Int,
        @SerializedName("value") val value: String
    )

    internal interface Api {
        @POST("v1/menu/event")
        suspend fun call(@Tag session: AccountSession, @Body body: Request): Response<ApiStatus>
    }

    private val api = client.endpoint(Api::class.java)
    private val version = client.sessionVersion()

    suspend operator fun invoke(buttonId: Long, chatId: String, chatType: Int, value: String): Result<Unit> =
        client.command(null, "点击菜单按钮失败") { session ->
            check(session.version == version) { "当前账号已切换，请重新打开页面" }
            api.call(session, Request(buttonId, chatId, chatType, value))
        }
}
