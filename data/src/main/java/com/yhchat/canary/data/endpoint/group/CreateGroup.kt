package com.yhchat.canary.data.endpoint.group

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.protobufBody
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.proto.group.create_group_send
import com.yhchat.canary.proto.yh.CreateGroupResponse
import javax.inject.Inject
import okhttp3.RequestBody
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag

class CreateGroup @Inject constructor(private val client: YhClient) {
    internal interface Api {
        @POST("v1/group/create-group")
        suspend fun call(@Tag session: AccountSession, @Body body: RequestBody): Response<ResponseBody>
    }

    private val api = client.endpoint(Api::class.java)
    private val version = client.sessionVersion()

    suspend operator fun invoke(
        name: String, introduction: String, avatarUrl: String, category: String, categoryId: Int
    ): Result<String> = client.protobuf(null, { session ->
        check(session.version == version) { "当前账号已切换，请重新打开页面" }
        // 兼容请求保留 full.proto 暂未定义的分类字段 5 和 6。
        val request = create_group_send.newBuilder()
            .setName(name)
            .setIntroduction(introduction)
            .setAvatarUrl(avatarUrl)
            .setCategory(category)
            .setCategoryId(categoryId)
            .build()
        api.call(session, request.protobufBody())
    }, CreateGroupResponse.parser()) { response ->
        requireSuccess(response.header.codeValue, response.header.message, "创建群聊失败")
        response.groupId
    }
}
