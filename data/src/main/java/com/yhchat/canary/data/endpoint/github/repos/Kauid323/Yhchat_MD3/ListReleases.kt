package com.yhchat.canary.data.endpoint.github.repos.kauid323.yhchat_md3

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.githubEndpoint
import com.yhchat.canary.data.model.GitHubRelease
import javax.inject.Inject
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Headers

class ListReleases @Inject constructor(private val client: YhClient) {
    internal interface Api {
        @Headers("User-Agent: Yhchat-MD3", "Accept: application/vnd.github+json")
        @GET("repos/Kauid323/Yhchat_MD3/releases")
        suspend fun call(): Response<List<GitHubRelease>>
    }

    private val api = client.githubEndpoint(Api::class.java)

    suspend operator fun invoke(): Result<List<GitHubRelease>> = client.publicWeb(api::call) { it }
}
