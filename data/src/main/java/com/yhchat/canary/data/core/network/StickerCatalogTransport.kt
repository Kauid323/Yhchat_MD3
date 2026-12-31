package com.yhchat.canary.data.core.network

import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import java.io.IOException
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

// This third-party index only receives anonymous GETs. Never reuse an account client.
private val stickerCatalog by lazy {
    val publicHeaders = setOf("Accept", "User-Agent")
    val transport = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .addInterceptor { chain ->
            val request = chain.request()
            val url = request.url
            if (request.method != "GET" || !url.isHttps || url.host != "sticker.vote1.cc.cd" || url.port != 443 ||
                url.username.isNotEmpty() || url.password.isNotEmpty() || url.query != null || url.fragment != null ||
                request.headers.names().any { it !in publicHeaders } ||
                request.tag(AccountSession::class.java) != null || request.tag(SessionOwner::class.java) != null ||
                request.tag(PendingLogin::class.java) != null
            ) throw IOException("无效的公开表情包目录请求")
            chain.proceed(request)
        }
        .build()
    Retrofit.Builder()
        .baseUrl("https://sticker.vote1.cc.cd/")
        .client(transport)
        .addConverterFactory(GsonConverterFactory.create())
        .build()
}

internal fun <T : Any> YhClient.stickerCatalogEndpoint(type: Class<T>): T = stickerCatalog.create(type)
