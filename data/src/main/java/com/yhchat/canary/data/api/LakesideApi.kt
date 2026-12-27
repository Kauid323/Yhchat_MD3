package com.yhchat.canary.data.api

import com.google.gson.annotations.SerializedName
import okhttp3.OkHttpClient
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.Body
import retrofit2.http.Header
import retrofit2.http.POST
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Request shape used by the read-only Lakeside discovery feed. */
data class LakesideListRequest(
    @SerializedName("tab") val tab: Int = 0,
    @SerializedName("cursor") val cursor: String = "",
    @SerializedName("size") val size: Int = 20,
    @SerializedName("excludeCommunity") val excludeCommunity: Boolean = false,
    @SerializedName("keyword") val keyword: String? = null
)

data class LakesideListResponse(
    @SerializedName("code") val code: Int = 0,
    @SerializedName("data") val data: LakesidePage? = null,
    @SerializedName("msg") val message: String? = null
)

data class LakesideDetailResponse(
    @SerializedName("code") val code: Int = 0,
    @SerializedName("data") val data: LakesideCard? = null,
    @SerializedName("msg") val message: String? = null
)

data class LakesidePage(
    @SerializedName("hasMore") val hasMore: Boolean = false,
    @SerializedName("list") val list: List<LakesideCard> = emptyList(),
    @SerializedName("nextCursor") val nextCursor: String = ""
)

data class LakesideCard(
    @SerializedName("id") val id: String = "",
    @SerializedName("type") val type: Int = 0,
    @SerializedName("mine") val mine: Boolean = false,
    @SerializedName("content") val content: LakesideContent? = null,
    @SerializedName("group") val group: LakesideGroup? = null,
    @SerializedName("board") val board: LakesideBoard? = null,
    @SerializedName("source") val source: LakesideSource? = null,
    @SerializedName("publisher") val publisher: LakesidePublisher? = null,
    @SerializedName("publishTime") val publishTime: Long = 0L,
    @SerializedName("sourceId") val sourceId: String? = null
)

data class LakesideContent(
    @SerializedName("name") val name: String? = null,
    @SerializedName("introduction") val introduction: String? = null,
    @SerializedName("description") val description: String? = null,
    @SerializedName("url") val url: String? = null,
    @SerializedName("intent") val intent: Int? = null,
    @SerializedName("icon") val icon: String? = null,
    @SerializedName("banner") val banner: String? = null,
    @SerializedName("screenshots") val screenshots: List<String> = emptyList(),
    @SerializedName("groupId") val groupId: String? = null,
    @SerializedName("baId") val boardId: Long? = null,
    @SerializedName("caption") val caption: String? = null,
    @SerializedName("coverMode") val coverMode: Int? = null
)

data class LakesideGroup(
    @SerializedName("avatarUrl") val avatarUrl: String? = null,
    @SerializedName("chatId") val chatId: String? = null,
    @SerializedName("headcount") val headcount: Int? = null,
    @SerializedName("introduction") val introduction: String? = null,
    @SerializedName("nickname") val nickname: String? = null
)

data class LakesideBoard(
    @SerializedName("avatar") val avatar: String? = null,
    @SerializedName("createBy") val creatorId: String? = null,
    @SerializedName("id") val id: Long? = null,
    @SerializedName("memberNum") val memberCount: Int? = null,
    @SerializedName("postNum") val postCount: Int? = null,
    @SerializedName("name") val name: String? = null,
    @SerializedName("visibleRange") val visibleRange: Int? = null
)

data class LakesideSource(
    @SerializedName("id") val id: String? = null,
    @SerializedName("baId") val boardId: Long? = null,
    @SerializedName("chatId") val chatId: String? = null,
    @SerializedName("nickname") val nickname: String? = null,
    @SerializedName("name") val name: String? = null,
    @SerializedName("title") val title: String? = null,
    @SerializedName("content") val content: String? = null,
    @SerializedName("contentType") val contentType: Int? = null,
    @SerializedName("createBy") val creatorId: String? = null,
    @SerializedName("avatarUrl") val avatarUrl: String? = null,
    @SerializedName("avatar") val avatar: String? = null,
    @SerializedName("introduction") val introduction: String? = null,
    @SerializedName("commentNum") val commentCount: Int? = null,
    @SerializedName("likeNum") val likeCount: Int? = null,
    @SerializedName("senderAvatar") val senderAvatar: String? = null,
    @SerializedName("senderId") val senderId: String? = null,
    @SerializedName("senderNickname") val senderNickname: String? = null,
    @SerializedName("headcount") val headcount: Int? = null,
    @SerializedName("memberNum") val memberCount: Int? = null,
    @SerializedName("postNum") val postCount: Int? = null,
    @SerializedName("visibleRange") val visibleRange: Int? = null
)

data class LakesidePublisher(
    @SerializedName("userId") val userId: String? = null,
    @SerializedName("nickname") val nickname: String? = null,
    @SerializedName("avatarUrl") val avatarUrl: String? = null
)

interface LakesideApiService {
    @POST("v1/lakeside/list")
    suspend fun list(
        @Header("token") token: String,
        @Body request: LakesideListRequest
    ): Response<LakesideListResponse>

    @POST("v1/lakeside/detail")
    suspend fun detail(
        @Header("token") token: String,
        @Body request: LakesideDetailRequest
    ): Response<LakesideDetailResponse>
}

data class LakesideDetailRequest(@SerializedName("id") val id: String)

/** Separate Retrofit endpoint so the existing API interface can stay untouched. */
object LakesideApiClient {
    private val service: LakesideApiService by lazy {
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                chain.proceed(
                    chain.request().newBuilder()
                        .header("User-Agent", "android 1.6.41")
                        .build()
                )
            }
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .build()
        Retrofit.Builder()
            .baseUrl("https://chat-go.jwzhd.com/")
            .client(client)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(LakesideApiService::class.java)
    }

    suspend fun list(token: String, request: LakesideListRequest): LakesidePage {
        val response = service.list(token, request)
        if (!response.isSuccessful) throw IOException("湖畔请求失败（HTTP ${response.code()}）")
        val body = response.body() ?: throw IOException("湖畔返回了空响应")
        if (body.code != 1) throw IOException(body.message?.takeIf(String::isNotBlank) ?: "湖畔请求失败")
        return body.data ?: LakesidePage()
    }

    suspend fun detail(token: String, id: String): LakesideCard {
        val response = service.detail(token, LakesideDetailRequest(id))
        if (!response.isSuccessful) throw IOException("湖畔详情请求失败（HTTP ${response.code()}）")
        val body = response.body() ?: throw IOException("湖畔详情返回了空响应")
        if (body.code != 1) throw IOException(body.message?.takeIf(String::isNotBlank) ?: "湖畔详情请求失败")
        return body.data ?: throw IOException("湖畔详情内容为空")
    }
}
