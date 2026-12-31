package com.yhchat.canary.data.endpoint.qiniu.v4

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.YhTransport
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.QiniuHostsResponse
import javax.inject.Inject
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Query
import retrofit2.http.Tag

class QueryUploadHost @Inject constructor(private val client: YhClient) {
    internal interface Api {
        @GET("v4/query")
        suspend fun call(
            @Tag owner: SessionOwner,
            @Query("ak") accessKey: String,
            @Query("bucket") bucket: String
        ): Response<QiniuHostsResponse>
    }

    private val api = client.qiniuEndpoint(Api::class.java)

    internal suspend operator fun invoke(owner: SessionOwner, accessKey: String, bucket: String): Result<String> =
        client.qiniu(owner, { api.call(owner, accessKey, bucket) }) { body ->
            requireNotNull(body.hosts?.firstOrNull()?.up?.domains?.firstOrNull(YhTransport::isUploadHost)) {
                "缺少可用的上传域名"
            }
        }
}
