package com.yhchat.canary.data.endpoint.stickercatalog.api.v1.users

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.stickerCatalogEndpoint
import com.yhchat.canary.data.model.StickerCatalogPack
import com.yhchat.canary.data.model.StickerCatalogResponse
import javax.inject.Inject
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Headers
import retrofit2.http.Path

class ListPacksByAuthor @Inject constructor(private val client: YhClient) {
    internal interface Api {
        @Headers("Accept: application/json", "User-Agent: YhchatCanary/Android")
        @GET("api/v1/users/{user_id}/packs")
        suspend fun call(@Path("user_id") userId: String): Response<StickerCatalogResponse>
    }

    private val api = client.stickerCatalogEndpoint(Api::class.java)
    private val authorId = Regex("[A-Za-z0-9_~.-]+")

    suspend operator fun invoke(userId: String): Result<List<StickerCatalogPack>> = client.publicWeb({
        require(userId != "." && userId != ".." && authorId.matches(userId)) { "无效的作者 ID" }
        api.call(userId)
    }) { response ->
        // The community index sometimes omits fields or returns explicit JSON nulls.
        response.data.orEmpty().filterNotNull().map { pack ->
            pack.copy(
                name = pack.name.orEmpty(),
                createdAt = pack.createdAt.orEmpty(),
                author = pack.author?.let { it.copy(name = it.name.orEmpty(), userId = it.userId.orEmpty()) }
            )
        }
    }
}
