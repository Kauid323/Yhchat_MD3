package com.yhchat.canary.data.endpoint.user

import com.yhchat.canary.data.core.network.PendingLogin
import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.readProtobuf
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.UserProfile
import com.yhchat.canary.proto.yh.UserInfoResponse
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Tag
import javax.inject.Inject

class GetUserInfo @Inject constructor(private val client: YhClient) {
    internal interface Api {
        @GET("v1/user/info")
        suspend fun call(@Tag session: AccountSession): Response<ResponseBody>
    }

    internal interface LoginApi {
        @GET("v1/user/info")
        suspend fun call(@Tag pending: PendingLogin): Response<ResponseBody>
    }

    private val api = client.endpoint(Api::class.java)
    private val loginApi by lazy { client.loginEndpoint(LoginApi::class.java) }

    internal suspend fun verify(pending: PendingLogin): Result<UserProfile> =
        client.beforeLogin({ loginApi.call(pending) }) { body ->
            body.readProtobuf(UserInfoResponse.parser()).toUserProfile()
        }

    internal suspend operator fun invoke(owner: SessionOwner): Result<UserProfile> =
        client.protobuf(owner, api::call, UserInfoResponse.parser()) { response ->
            response.toUserProfile().also { check(it.userId == owner.currentUserId()) { "用户资料与当前账号不匹配" } }
        }
}

// Initial sign-in still needs this decoder before an account session exists.
private fun UserInfoResponse.toUserProfile(): UserProfile {
    requireSuccess(header.codeValue, header.message, "获取用户资料失败")
    check(hasUser() && user.userId.isNotBlank()) { "响应缺少用户 ID" }
    return UserProfile(
        userId = user.userId,
        nickname = user.nickname,
        avatarUrl = user.avatarUrl.ifEmpty { null },
        registerTime = 0L,
        registerTimeText = "",
        onLineDay = 0,
        continuousOnLineDay = 0,
        medals = emptyList(),
        isVip = user.isVip.toInt(),
        phone = user.phone.ifEmpty { null },
        email = user.email.ifEmpty { null },
        coin = user.goldCoinAmount.takeUnless { it == 0.0 },
        vipExpiredTime = user.vipEndTime.takeUnless { it == 0L },
        invitationCode = user.inviteCode.ifEmpty { null }
    )
}
