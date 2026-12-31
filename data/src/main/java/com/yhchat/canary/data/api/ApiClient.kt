package com.yhchat.canary.data.api

import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.core.network.PendingLogin
import java.io.IOException
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent
    .TimeUnit

/**
 * API客户端配置
 */
object ApiClient {
    
    // 主要API域名 - chat-go.jwzhd.com
    private const val BASE_URL = "https://chat-go.jwzhd.com/"
    // 用户资料API域名 - chat-web-go.jwzhd.com
    private const val WEB_BASE_URL = "https://chat-web-go.jwzhd.com/"
    
    private val gson: Gson by lazy {
        @Suppress("DEPRECATION")
        GsonBuilder()
            .setLenient()
            .create()
    }
    
    private val okHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()
    }
    
    // 主要API服务 (chat-go.jwzhd.com)
    private val retrofit: Retrofit by lazy {
        Retrofit.Builder()
            .baseUrl(BASE_URL)
            .client(okHttpClient)
            .addConverterFactory(GsonConverterFactory.create(gson))
            .build()
    }
    
    // Web API服务 (chat-web-go.jwzhd.com) - JSON格式
    private val webRetrofit: Retrofit by lazy {
        Retrofit.Builder()
            .baseUrl(WEB_BASE_URL)
            .client(okHttpClient)
            .addConverterFactory(GsonConverterFactory.create(gson))
            .build()
    }

    internal fun <T : Any> publicWebEndpoint(type: Class<T>): T = webRetrofit.create(type)

    // Storage has its own transport. Never send login headers or follow a redirect with a ticket.
    internal val qiniuRetrofit: Retrofit by lazy {
        val storage = okHttpClient.newBuilder()
            .connectTimeout(45, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .writeTimeout(45, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .retryOnConnectionFailure(false)
            .addInterceptor { chain ->
                val request = chain.request()
                val url = request.url
                val query = request.method == "GET" && url.host == "api.qiniu.com" && url.encodedPath == "/v4/query"
                val upload = request.method == "POST" && url.encodedPath == "/" &&
                    (url.host.endsWith(".qiniup.com") || url.host.endsWith(".qbox.me"))
                if (!url.isHttps || url.port != 443 || (!query && !upload) ||
                    request.header("token") != null || request.tag(AccountSession::class.java) != null
                ) throw IOException("无效的存储请求")
                if (request.tag(SessionOwner::class.java)?.currentUserId() == null) {
                    throw IOException("当前账号已切换，请重新打开页面")
                }
                chain.proceed(request)
            }
            .build()
        retrofit.newBuilder().baseUrl("https://api.qiniu.com/").client(storage).build()
    }

    // Never attach the active account to a sign-in, registration or captcha request.
    internal val loginRetrofit: Retrofit by lazy {
        val origin = retrofit.baseUrl()
        val info = requireNotNull(origin.resolve("v1/user/info"))
        val login = okHttpClient.newBuilder()
            .followRedirects(false)
            .followSslRedirects(false)
            .retryOnConnectionFailure(false)
            .addInterceptor { chain ->
                val request = chain.request()
                val url = request.url
                if (url.scheme != origin.scheme || url.host != origin.host || url.port != origin.port ||
                    request.header("token") != null || request.tag(AccountSession::class.java) != null
                ) throw IOException("登录请求无效")
                val pending = request.tag(PendingLogin::class.java)
                if (pending == null) {
                    chain.proceed(request)
                } else {
                    if (url != info || request.method != "GET") throw IOException("登录凭据仅用于确认本人身份")
                    chain.proceed(request.newBuilder().header("token", pending.value).build())
                }
            }
            .build()
        retrofit.newBuilder().client(login).build()
    }

    // Public and third-party requests never use this client. A redirect must not forward
    // the custom token header to another host, nor replay a write after a lost response.
    internal fun authenticatedRetrofit(isCurrent: (AccountSession) -> Boolean): Retrofit =
        authenticated(retrofit, isCurrent)

    internal fun authenticatedWebRetrofit(isCurrent: (AccountSession) -> Boolean): Retrofit =
        authenticated(webRetrofit, isCurrent)

    private fun authenticated(base: Retrofit, isCurrent: (AccountSession) -> Boolean): Retrofit {
        val origin = base.baseUrl()
        val authenticated = okHttpClient.newBuilder()
            .followRedirects(false)
            .followSslRedirects(false)
            .retryOnConnectionFailure(false)
            .addInterceptor { chain ->
                val request = chain.request()
                val url = request.url
                if (url.scheme != origin.scheme || url.host != origin.host || url.port != origin.port) {
                    throw IOException("拒绝跨域发送账号凭据")
                }
                val session = request.tag(AccountSession::class.java) ?: throw IOException("缺少账号会话")
                if (!isCurrent(session)) throw IOException("当前账号已切换")
                chain.proceed(request.newBuilder().header("token", session.token).build())
            }
            .build()
        return base.newBuilder().client(authenticated).build()
    }

    val apiService: ApiService by lazy {
        retrofit.create(ApiService::class.java)
    }
}
