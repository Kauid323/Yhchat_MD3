package com.yhchat.canary.data.endpoint.user

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.protobufBody
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.proto.user.edit_avatar
import com.yhchat.canary.proto.user.edit_avatar_send
import okhttp3.RequestBody
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag
import javax.inject.Inject

class EditAvatar @Inject constructor(private val client: YhClient) {
    internal interface Api {
        @POST("v1/user/edit-avatar")
        suspend fun call(@Tag session: AccountSession, @Body body: RequestBody): Response<ResponseBody>
    }

    private val api = client.endpoint(Api::class.java)

    internal suspend operator fun invoke(owner: AccountSession, url: String): Result<Unit> =
        client.protobuf(owner.userId, { session ->
            // Reject even a switch away and back while the image was uploading.
            check(session.version == owner.version) { "当前账号已切换" }
            val request = edit_avatar_send.newBuilder().setUrl(url).build()
            api.call(session, request.protobufBody())
        }, edit_avatar.parser()) { response ->
            requireSuccess(response.status.code, response.status.msg, "修改头像失败")
        }
}
