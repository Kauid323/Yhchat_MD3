package com.yhchat.canary.data.endpoint.community.ba

import com.yhchat.canary.data.api.BoardInfoRequest
import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.BoardInfoResponse
import javax.inject.Inject
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag

class GetBoardInfo @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal interface Api {
        @POST("v1/community/ba/info")
        suspend fun call(@Tag session: AccountSession, @Body request: BoardInfoRequest): Response<BoardInfoResponse>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(boardId: Int): Result<BoardInfoResponse> =
        client.authenticated(owner, { session ->
            api.call(session, BoardInfoRequest(id = boardId))
        }) { body ->
            requireSuccess(body.code, body.msg, "获取分区信息失败")
            val data = checkNotNull(body.data) { "未获取到分区资料" }
            checkNotNull(data.board) { "未获取到分区信息" }
            body.copy(data = data.copy(managers = data.managers.orEmpty()), msg = body.msg.orEmpty())
        }
}
