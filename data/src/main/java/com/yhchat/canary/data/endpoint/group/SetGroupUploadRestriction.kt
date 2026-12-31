package com.yhchat.canary.data.endpoint.group

import com.google.gson.annotations.SerializedName
import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.ApiStatus
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag
import javax.inject.Inject

class SetGroupUploadRestriction @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal data class Request(
        @SerializedName("groupId") val groupId: String,
        @SerializedName("stopMemberUploadGroupFile") val deny: Int
    )

    internal interface Api {
        @POST("v1/group/edit-stop-member-upload-group-file")
        suspend fun call(@Tag session: AccountSession, @Body body: Request): Response<ApiStatus>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(groupId: String, deny: Boolean): Result<Unit> =
        client.command(owner, "设置群云盘上传权限失败") { session ->
            api.call(session, Request(groupId, if (deny) 1 else 0))
        }
}
