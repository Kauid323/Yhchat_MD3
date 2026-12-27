package com.yhchat.canary.data.repository

import com.yhchat.canary.data.api.LakesideApiClient
import com.yhchat.canary.data.api.LakesideCard
import com.yhchat.canary.data.api.LakesideListRequest
import com.yhchat.canary.data.api.LakesidePage
import kotlinx.coroutines.flow.first

/** Authenticated read-only access to the Lakeside discovery endpoints. */
class LakesideRepository(
    private val tokenRepository: TokenRepository
) {
    suspend fun list(request: LakesideListRequest): LakesidePage =
        LakesideApiClient.list(requireToken(), request)

    suspend fun detail(id: String): LakesideCard =
        LakesideApiClient.detail(requireToken(), id)

    private suspend fun requireToken(): String = tokenRepository.getToken().first()?.token
        ?.takeIf(String::isNotBlank)
        ?: throw IllegalStateException("请先登录后查看湖畔内容")
}
