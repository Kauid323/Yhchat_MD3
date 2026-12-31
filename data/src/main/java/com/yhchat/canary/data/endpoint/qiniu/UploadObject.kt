package com.yhchat.canary.data.endpoint.qiniu

import com.yhchat.canary.data.api.QiniuAvInfo
import com.yhchat.canary.data.api.QiniuUploadResponse
import com.yhchat.canary.data.api.QiniuVideoInfo
import com.yhchat.canary.data.core.network.ProgressRequestBody
import com.yhchat.canary.data.core.network.UploadTicket
import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.UploadSource
import javax.inject.Inject
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.job
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.Headers
import retrofit2.http.POST
import retrofit2.http.Streaming
import retrofit2.http.Tag
import retrofit2.http.Url

class UploadObject @Inject constructor(private val client: YhClient) {
    internal interface Api {
        @Streaming
        @Headers("User-Agent: QiniuDart")
        @POST
        suspend fun call(@Tag owner: SessionOwner, @Url url: HttpUrl, @Body body: RequestBody): Response<ResponseBody>
    }

    private val api = client.qiniuEndpoint(Api::class.java)

    private suspend fun <T> transfer(
        owner: SessionOwner, host: String, ticket: UploadTicket, source: UploadSource,
        onProgress: (Float) -> Unit, decode: (ResponseBody) -> T
    ): Result<T> = client.qiniu(owner, {
        val url = HttpUrl.Builder().scheme("https").host(host).build()
        val body = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("token", ticket.value)
            .addFormDataPart("key", source.key)
            .addFormDataPart("file", source.name, source.file.asRequestBody(source.mime.toMediaTypeOrNull()))
            .build()
        api.call(owner, url, ProgressRequestBody(owner, currentCoroutineContext().job, body, onProgress))
    }, decode)

    // Sticker tickets may return an empty success body. The registration endpoint uses the local key.
    internal suspend fun sticker(owner: SessionOwner, host: String, ticket: UploadTicket, source: UploadSource) =
        transfer(owner, host, ticket, source, {}) { Unit }

    internal suspend operator fun invoke(
        owner: SessionOwner, host: String, ticket: UploadTicket, source: UploadSource,
        onProgress: (Float) -> Unit
    ): Result<QiniuUploadResponse> = transfer(owner, host, ticket, source, onProgress) { body ->
        val result = client.decodeJson(body, QiniuUploadResponse::class.java)
        check(!result.key.isNullOrBlank() && !result.hash.isNullOrBlank() && result.fsize == source.file.length()) {
            "上传结果不完整或文件大小不符"
        }
        if (source.width > 0 && source.height > 0) {
            val info = result.avinfo ?: QiniuAvInfo()
            val video = info.video
            result.copy(avinfo = info.copy(video = QiniuVideoInfo(
                width = video?.width?.takeIf { it > 0 } ?: source.width,
                height = video?.height?.takeIf { it > 0 } ?: source.height
            )))
        } else result
    }
}
