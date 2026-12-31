package com.yhchat.canary.data.endpoint.user

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.ApiStatus
import com.yhchat.canary.data.model.RemarkExtraEntry
import com.yhchat.canary.data.model.RemarkInfo
import com.yhchat.canary.data.model.RemarkInfoJsonAdapter
import com.yhchat.canary.data.model.SaveUserRemarkRequest
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag
import javax.inject.Inject

class SaveUserRemarks @Inject constructor(private val client: YhClient, private val owner: SessionOwner) {
    internal interface Api {
        @POST("v1/user/save-user-remarks")
        suspend fun call(@Tag session: AccountSession, @Body body: SaveUserRemarkRequest): Response<ApiStatus>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(
        friendId: String,
        name: String,
        phone: String,
        others: List<RemarkExtraEntry>
    ): Result<RemarkInfo> {
        val entries = others.toList()
        val encoded = RemarkInfoJsonAdapter.encode(entries)
        return client.command(owner, "备注保存失败") { session ->
            api.call(session, SaveUserRemarkRequest(friendId, name, phone, encoded))
        }.map { RemarkInfo(name, phone, encoded, entries) }
    }
}
