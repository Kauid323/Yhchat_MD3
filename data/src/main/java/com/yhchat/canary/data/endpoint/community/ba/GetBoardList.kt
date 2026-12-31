package com.yhchat.canary.data.endpoint.community.ba

import com.yhchat.canary.data.api.BoardListRequest
import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.BoardListResponse
import com.yhchat.canary.data.model.LakesideSourceResponse
import com.yhchat.canary.data.model.LakesideSources
import javax.inject.Inject
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Tag

class GetBoardList @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal interface Api {
        @POST("v1/community/ba/following-ba-list")
        suspend fun call(
            @Tag session: AccountSession,
            @Body request: BoardListRequest,
            @Header("User-Agent") userAgent: String? = null
        ): Response<ResponseBody>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(typ: Int = 2, size: Int = 20, page: Int = 1): Result<BoardListResponse> =
        client.authenticated(owner, { session ->
            api.call(session, BoardListRequest(typ = typ, size = size, page = page))
        }) { wire ->
            val body = client.decodeJson(wire, BoardListResponse::class.java)
            requireSuccess(body.code, body.msg, "获取分区列表失败")
            val data = checkNotNull(body.data) { "获取分区列表失败：缺少数据" }
            body.copy(data = data.copy(boards = data.boards.orEmpty()), msg = body.msg.orEmpty())
        }

    // The same route also serves the source picker, whose IDs can be strings and lists have aliases.
    internal suspend fun lakesideSources(page: Int): Result<LakesideSources> =
        client.authenticated(owner, { session ->
            api.call(session, BoardListRequest(typ = 3, size = 12, page = page), "android 1.6.41")
        }) { wire ->
            val body = client.decodeJson(wire, LakesideSourceResponse::class.java)
            requireSuccess(body.code, body.message, "获取湖畔分享来源失败")
            checkNotNull(body.data) { "未返回湖畔分享来源" }
        }
}
