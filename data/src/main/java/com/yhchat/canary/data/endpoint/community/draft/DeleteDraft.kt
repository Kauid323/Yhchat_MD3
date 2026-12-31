package com.yhchat.canary.data.endpoint.community.draft

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.BaseResponse
import com.yhchat.canary.data.model.DeleteDraftRequest
import javax.inject.Inject
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag

class DeleteDraft @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal interface Api {
        @POST("v1/community/draft/delete")
        suspend fun call(@Tag session: AccountSession, @Body request: DeleteDraftRequest): Response<BaseResponse>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(draftId: String): Result<BaseResponse> =
        client.authenticated(owner, { session ->
            api.call(session, DeleteDraftRequest(draftId = draftId))
        }) { body ->
            requireSuccess(body.code, body.message, "删除草稿失败")
            body
        }
}
