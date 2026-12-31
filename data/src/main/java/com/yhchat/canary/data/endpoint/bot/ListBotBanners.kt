package com.yhchat.canary.data.endpoint.bot

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.BotBanner
import com.yhchat.canary.data.model.BotBannerResponse
import javax.inject.Inject
import retrofit2.Response
import retrofit2.http.POST
import retrofit2.http.Tag

class ListBotBanners @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal interface Api {
        @POST("v1/bot/banner")
        suspend fun call(@Tag session: AccountSession): Response<BotBannerResponse>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(): Result<List<BotBanner>> =
        client.authenticated(owner, { session ->
            api.call(session)
        }) { response ->
            requireSuccess(response.code, response.msg, "获取机器人横幅失败")
            response.data?.banners.orEmpty()
        }
}
