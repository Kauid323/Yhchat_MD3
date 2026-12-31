package com.yhchat.canary.data.core.network

import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

/** Transport policies for YhClient. Only authenticated clients can attach account credentials. */
internal object YhTransport {

    // OkHttp can follow 503 Retry-After: 0 even with connection retries disabled.
    // A second network write must never repeat a purchase, message, or login request.
    private class SendOnce(val sent: AtomicBoolean = AtomicBoolean())

    private fun OkHttpClient.Builder.singleSend(isCurrent: ((AccountSession) -> Boolean)? = null) =
        addInterceptor { chain ->
            chain.proceed(chain.request().newBuilder().tag(SendOnce::class.java, SendOnce()).build())
        }.addNetworkInterceptor { chain ->
            val request = chain.request()
            if (request.tag(SendOnce::class.java)?.sent?.compareAndSet(false, true) != true) {
                throw IOException("请求已发送，不能自动重复提交")
            }
            if (isCurrent != null) {
                val session = request.tag(AccountSession::class.java) ?: throw IOException("缺少账号会话")
                if (!isCurrent(session)) throw IOException("当前账号已切换")
            }
            val owner = request.tag(SessionOwner::class.java)
            if (owner != null && owner.currentUserId() == null) throw IOException("当前账号已切换")
            chain.proceed(request)
        }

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

    private val publicWeb by lazy {
        val origin = webRetrofit.baseUrl()
        val transport = okHttpClient.newBuilder()
            .followRedirects(false)
            .followSslRedirects(false)
            .addInterceptor { chain ->
                val request = chain.request()
                val url = request.url
                if (url.scheme != origin.scheme || url.host != origin.host || url.port != origin.port ||
                    url.username.isNotEmpty() || url.password.isNotEmpty() ||
                    request.tag(AccountSession::class.java) != null || request.tag(PendingLogin::class.java) != null ||
                    request.header("token") != null || request.header("Authorization") != null ||
                    request.header("Cookie") != null || request.header("Host") != null
                ) throw IOException("无效的公开资料请求")
                chain.proceed(request)
            }
            .build()
        webRetrofit.newBuilder().client(transport).build()
    }

    internal fun <T : Any> publicWebEndpoint(type: Class<T>): T = publicWeb.create(type)

    private val storageHost = Regex("(?:up|upload)(?:-[a-z0-9-]+)?\\.(?:qiniup\\.com|qbox\\.me)")

    internal fun isUploadHost(host: String) = storageHost.matches(host)

    // Storage has its own transport. Never send login headers or follow a redirect with a ticket.
    internal val qiniuRetrofit: Retrofit by lazy {
        val storage = okHttpClient.newBuilder()
            .singleSend()
            .connectTimeout(45, TimeUnit.SECONDS)
            .readTimeout(180, TimeUnit.SECONDS)
            .writeTimeout(180, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .retryOnConnectionFailure(false)
            .addInterceptor { chain ->
                val request = chain.request()
                val url = request.url
                val query = request.method == "GET" && url.host == "api.qiniu.com" && url.encodedPath == "/v4/query" &&
                    url.querySize == 2 && url.queryParameterNames == setOf("ak", "bucket")
                val upload = request.method == "POST" && url.encodedPath == "/" && url.query == null && isUploadHost(url.host)
                if (!url.isHttps || url.port != 443 || url.fragment != null || (!query && !upload) ||
                    url.username.isNotEmpty() || url.password.isNotEmpty() || request.header("Host") != null ||
                    request.header("Authorization") != null || request.header("Cookie") != null ||
                    request.tag(PendingLogin::class.java) != null ||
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
            .singleSend()
            .followRedirects(false)
            .followSslRedirects(false)
            .retryOnConnectionFailure(false)
            .addInterceptor { chain ->
                val request = chain.request()
                val url = request.url
                if (url.scheme != origin.scheme || url.host != origin.host || url.port != origin.port ||
                    url.username.isNotEmpty() || url.password.isNotEmpty() || request.header("Host") != null ||
                    request.header("Authorization") != null || request.header("Cookie") != null ||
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

    internal fun weeklyDrawRetrofit(isCurrent: (AccountSession) -> Boolean): Retrofit =
        authenticated(retrofit.newBuilder().baseUrl("https://huodong.yhchat.com/").build(), isCurrent)

    private fun authenticated(base: Retrofit, isCurrent: (AccountSession) -> Boolean): Retrofit {
        val origin = base.baseUrl()
        val authenticated = okHttpClient.newBuilder()
            .singleSend(isCurrent)
            .followRedirects(false)
            .followSslRedirects(false)
            .retryOnConnectionFailure(false)
            .addInterceptor { chain ->
                val request = chain.request()
                val url = request.url
                if (url.scheme != origin.scheme || url.host != origin.host || url.port != origin.port ||
                    url.username.isNotEmpty() || url.password.isNotEmpty() || request.header("Host") != null ||
                    request.header("Authorization") != null || request.header("Cookie") != null ||
                    request.header("token") != null || request.tag(PendingLogin::class.java) != null
                ) {
                    throw IOException("拒绝跨域发送账号凭据")
                }
                val session = request.tag(AccountSession::class.java) ?: throw IOException("缺少账号会话")
                if (!isCurrent(session)) throw IOException("当前账号已切换")
                chain.proceed(request.newBuilder().header("token", session.token).build())
            }
            .build()
        return base.newBuilder().client(authenticated).build()
    }

}
