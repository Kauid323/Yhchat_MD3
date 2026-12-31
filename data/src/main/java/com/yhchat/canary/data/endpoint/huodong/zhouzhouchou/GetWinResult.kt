package com.yhchat.canary.data.endpoint.huodong.zhouzhouchou

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import javax.inject.Inject
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Tag

class GetWinResult @Inject constructor(private val client: YhClient, private val owner: SessionOwner) {
    internal interface Api {
        @GET("zhouzhouchou/win-result")
        suspend fun call(@Tag session: AccountSession): Response<ResponseBody>
    }

    private val api = client.weeklyDrawEndpoint(Api::class.java)
    suspend operator fun invoke(): Result<String> = client.weeklyDrawText(owner, api::call)
}
