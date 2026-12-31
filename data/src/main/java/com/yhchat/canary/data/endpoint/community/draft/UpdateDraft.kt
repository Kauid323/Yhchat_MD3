package com.yhchat.canary.data.endpoint.community.draft

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.Draft
import com.yhchat.canary.data.model.DraftResponse
import com.yhchat.canary.data.model.UpdateDraftRequest
import javax.inject.Inject
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag

class UpdateDraft @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal interface Api {
        @POST("v1/community/draft/update")
        suspend fun call(@Tag session: AccountSession, @Body request: UpdateDraftRequest): Response<DraftResponse>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(
        draftId: String,
        boardId: Int,
        boardName: String,
        title: String,
        content: String,
        contentType: Int
    ): Result<Draft> =
        client.authenticated(owner, { session ->
            val request = UpdateDraftRequest(
                draftId = draftId,
                boardId = boardId,
                boardName = boardName.takeIf { it.isNotBlank() },
                title = title,
                content = content,
                contentType = contentType
            )
            api.call(session, request)
        }) { body ->
            requireSuccess(body.code, body.msg, "更新草稿失败")
            body.data?.toDraft() ?: Draft(
                id = draftId,
                title = title,
                content = content,
                boardId = boardId,
                boardName = boardName.ifBlank { "分区 $boardId" },
                isMarkdownMode = contentType == 2,
                createTime = System.currentTimeMillis(),
                updateTime = System.currentTimeMillis()
            )
        }
}
