package com.yhchat.canary.data.endpoint.user

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.protobufBody
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.proto.user.edit_nickname
import com.yhchat.canary.proto.user.edit_nickname_send
import javax.inject.Inject
import okhttp3.RequestBody
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag

class EditNickname @Inject constructor(private val client: YhClient, private val owner: SessionOwner) {
    internal interface Api {
        @POST("v1/user/edit-nickname")
        suspend fun call(@Tag session: AccountSession, @Body body: RequestBody): Response<ResponseBody>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(nickname: String): Result<Unit> =
        client.protobuf(owner, { session ->
            val request = edit_nickname_send.newBuilder().setName(nickname).build()
            api.call(session, request.protobufBody())
        }, edit_nickname.parser()) { response ->
            requireSuccess(response.status.code, response.status.msg, "修改用户名称失败")
        }
}
