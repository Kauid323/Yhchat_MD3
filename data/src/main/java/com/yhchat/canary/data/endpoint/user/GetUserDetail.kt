package com.yhchat.canary.data.endpoint.user

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.protobufBody
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.MedalInfo
import com.yhchat.canary.data.model.ProfileInfo
import com.yhchat.canary.data.model.RemarkInfo
import com.yhchat.canary.data.model.RemarkInfoJsonAdapter
import com.yhchat.canary.data.model.UserDetail
import com.yhchat.canary.proto.yh.UserGetRequest
import com.yhchat.canary.proto.yh.UserGetResponse
import okhttp3.RequestBody
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag
import javax.inject.Inject

class GetUserDetail @Inject constructor(private val client: YhClient, private val owner: SessionOwner) {
    internal interface Api {
        @POST("v1/user/get-user")
        suspend fun call(@Tag session: AccountSession, @Body body: RequestBody): Response<ResponseBody>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(userId: String): Result<UserDetail> =
        client.protobuf(owner, { session ->
            val request = UserGetRequest.newBuilder().setUserId(userId).build()
            api.call(session, request.protobufBody())
        }, UserGetResponse.parser()) { response ->
            requireSuccess(response.header.codeValue, response.header.message, "获取用户详情失败")
            check(response.hasUser()) { "响应缺少用户信息" }
            val user = response.user
            UserDetail(
                id = user.userId,
                name = user.nickname,
                nameId = user.nicknameId,
                avatarUrl = user.avatarUrl,
                avatarId = user.avatarId,
                medalList = user.medalsList.map { MedalInfo(it.id, it.name, it.sort) },
                registerTime = user.registerTimeText,
                banTime = user.banEndTime,
                onlineDay = user.onLineDay.toInt(),
                continuousOnlineDay = user.continuousOnLineDay.toInt(),
                isVip = user.isVip.toInt(),
                vipExpiredTime = user.vipEndTime,
                remarkInfo = if (user.hasRemarks()) user.remarks.run {
                    RemarkInfo(name, phone, other, RemarkInfoJsonAdapter.parse(other))
                } else null,
                profileInfo = if (user.hasAttr()) user.attr.run {
                    ProfileInfo(
                        lastActiveTime = lastLoginTimeText,
                        introduction = introduction,
                        gender = gender.toInt(),
                        birthday = birthday,
                        province = province,
                        city = city,
                        district = district
                    )
                } else null,
                ipGeo = user.country
            )
        }
}
