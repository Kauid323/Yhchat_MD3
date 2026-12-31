package com.yhchat.canary.data.core.network

import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import java.io.IOException
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

/** A separate public transport: no account interceptors, cookies, shared credentials or redirects. */
private val github by lazy {
    val transport = OkHttpClient.Builder()
        .followRedirects(false)
        .followSslRedirects(false)
        .addInterceptor { chain ->
            val request = chain.request()
            val url = request.url
            if (request.method != "GET" || !url.isHttps || url.host != "api.github.com" || url.port != 443 ||
                url.username.isNotEmpty() || url.password.isNotEmpty() ||
                request.header("Host") != null || request.header("token") != null ||
                request.header("Authorization") != null || request.header("Cookie") != null ||
                request.tag(AccountSession::class.java) != null || request.tag(SessionOwner::class.java) != null ||
                request.tag(PendingLogin::class.java) != null
            ) throw IOException("无效的 GitHub 公开请求")
            chain.proceed(request)
        }
        .build()
    Retrofit.Builder()
        .baseUrl("https://api.github.com/")
        .client(transport)
        .addConverterFactory(GsonConverterFactory.create())
        .build()
}

internal fun <T : Any> YhClient.githubEndpoint(type: Class<T>): T = github.create(type)
