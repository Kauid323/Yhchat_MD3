package com.yhchat.canary.data.endpoint.msg

import com.google.gson.annotations.SerializedName
import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.authenticatedSnapshots
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import okhttp3.ResponseBody
import org.json.JSONException
import org.json.JSONObject
import retrofit2.Call
import retrofit2.http.Body
import retrofit2.http.Headers
import retrofit2.http.POST
import retrofit2.http.Streaming
import retrofit2.http.Tag

class AudioToText @Inject constructor(
    private val client: YhClient,
    private val owner: SessionOwner
) {
    internal data class Request(
        @SerializedName("chatType") val chatType: Int,
        @SerializedName("chatId") val chatId: String,
        @SerializedName("msgId") val msgId: String
    )

    internal interface Api {
        @Streaming
        @Headers("Accept: text/event-stream", "User-Agent: android 1.6.39")
        @POST("v1/msg/audio-to-text")
        fun call(@Tag session: AccountSession, @Body request: Request): Call<ResponseBody>
    }

    private val api = client.endpoint(Api::class.java)

    operator fun invoke(chatId: String, chatType: Int, msgId: String): Flow<String> =
        client.authenticatedSnapshots(owner, { api.call(it, Request(chatType, chatId, msgId)) }) { body, publish ->
            val source = body.source()
            val accumulated = StringBuilder()
            while (true) {
                val line = source.readUtf8Line() ?: error("转写中断，请重试")
                if (!line.startsWith("data:")) continue
                val payload = line.substringAfter("data:").trim()
                if (payload == "[DONE]") break
                if (payload.isBlank()) continue
                val event = try {
                    JSONObject(payload)
                } catch (_: JSONException) {
                    error("无法解析转写结果")
                }
                if (event.has("error") || event.optInt("code", 1) != 1) {
                    error(event.optString("msg").take(100).ifBlank { "服务端转写失败" })
                }
                val text = event.opt("text") as? String ?: continue
                if (text.isNotEmpty()) publish(accumulated.append(text).toString())
            }
            check(accumulated.isNotBlank()) { "未识别到语音内容" }
        }
}
