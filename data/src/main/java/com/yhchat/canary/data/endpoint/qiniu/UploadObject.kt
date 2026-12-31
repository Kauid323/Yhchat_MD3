package com.yhchat.canary.data.endpoint.qiniu

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.session.SessionOwner
import java.io.File
import javax.inject.Inject
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Streaming
import retrofit2.http.Tag
import retrofit2.http.Url

class UploadObject @Inject constructor(private val client: YhClient) {
    internal interface Api {
        @Streaming
        @POST
        suspend fun call(@Tag owner: SessionOwner, @Url url: HttpUrl, @Body body: MultipartBody): Response<ResponseBody>
    }

    private val api = client.qiniuEndpoint(Api::class.java)

    internal suspend operator fun invoke(
        owner: SessionOwner, host: String, ticket: String, key: String, file: File, mime: String
    ): Result<Unit> = client.qiniu(owner, {
        val url = HttpUrl.Builder().scheme("https").host(host).build()
        val body = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("token", ticket)
            .addFormDataPart("key", key)
            .addFormDataPart("file", key.substringAfterLast('/'), file.asRequestBody(mime.toMediaTypeOrNull()))
            .build()
        api.call(owner, url, body)
    }) { Unit }
}
