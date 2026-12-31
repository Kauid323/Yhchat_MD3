package com.yhchat.canary.data.di

import android.content.Context
import androidx.room.Room
import com.yhchat.canary.data.api.ApiService
import com.yhchat.canary.data.repository.CacheRepository
import com.yhchat.canary.data.repository.ChatBackgroundRepository
import com.yhchat.canary.data.repository.CoinRepository
import com.yhchat.canary.data.repository.CommunityRepository
import com.yhchat.canary.data.repository.DiskRepository
import com.yhchat.canary.data.repository.DraftRepository
import com.yhchat.canary.data.repository.ExpressionRepository
import com.yhchat.canary.data.repository.LakesideRepository
import com.yhchat.canary.data.repository.NavigationRepository
import com.yhchat.canary.data.repository.ReportRepository
import com.yhchat.canary.data.repository.StickerRepository
import com.yhchat.canary.data.repository.TokenRepository
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

/**
 * Repository工厂类
 */
object RepositoryFactory {
    
    private const val BASE_URL = "https://chat-go.jwzhd.com/"
    
    private val retrofit: Retrofit by lazy {
        Retrofit.Builder()
            .baseUrl(BASE_URL)
            .addConverterFactory(GsonConverterFactory.create())
            .build()

    }
    
    val apiService: ApiService by lazy {
        retrofit.create(ApiService::class.java)
    }

    val communityRepository: CommunityRepository by lazy {
        CommunityRepository(apiService)
    }

    /**
     * 获取社区仓库实例
     */
    fun getCommunityRepository(context: Context): CommunityRepository {
        return communityRepository
    }
    
    /**
     * 获取Token仓库实例
     */
    fun getTokenRepository(context: Context): TokenRepository {
        return TokenRepository(context.applicationContext)
    }

    fun getLakesideRepository(context: Context): LakesideRepository =
        LakesideRepository(getTokenRepository(context))
    
    /**
     * 获取消息仓库实例
     */
    fun getMessageRepository(context: Context): com.yhchat.canary.data.repository.MessageRepository {
        val cacheRepository = CacheRepository(context.applicationContext)
        return com.yhchat.canary.data.repository.MessageRepository(apiService, getTokenRepository(context), cacheRepository)
    }
    
    /**
     * 获取导航配置仓库实例
     */
    fun getNavigationRepository(context: Context): NavigationRepository {
        return NavigationRepository(context)
    }
    
    /**
     * 获取草稿仓库实例
     */
    fun getDraftRepository(context: Context): DraftRepository {
        return DraftRepository(context)
    }
    
    /**
     * 获取发现仓库实例
     */
    fun getDiscoverRepository(context: Context): com.yhchat.canary.data.repository.DiscoverRepository {
        return com.yhchat.canary.data.repository.DiscoverRepository(
            apiService = apiService,
            tokenRepository = getTokenRepository(context),
            context = context
        )
    }
    
    /**
     * 获取表情包仓库实例
     */
    fun getExpressionRepository(context: Context): ExpressionRepository {
        return ExpressionRepository(
            apiService = apiService,
            tokenRepository = getTokenRepository(context)
        )
    }
    
    /**
     * 获取举报仓库实例
     */
    fun getReportRepository(context: Context): ReportRepository {
        return ReportRepository(
            apiService = apiService,
            tokenRepository = getTokenRepository(context)
        )
    }
    
    /**
     * 获取聊天背景仓库实例
     */
    fun getChatBackgroundRepository(context: Context): ChatBackgroundRepository {
        return ChatBackgroundRepository(
            apiService = apiService,
            tokenRepository = getTokenRepository(context)
        )
    }
    
    /**
     * 获取贴纸仓库实例
     */
    fun getStickerRepository(context: Context): StickerRepository {
        return StickerRepository(
            apiService = apiService,
            tokenRepository = getTokenRepository(context)
        )
    }
    
    /**
     * 获取云盘仓库实例
     */
    fun getDiskRepository(context: Context): DiskRepository {
        return DiskRepository(
            apiService = apiService,
            tokenRepository = getTokenRepository(context)
        )
    }
    
    /**
     * 获取金币仓库实例
     */
    fun getCoinRepository(context: Context): CoinRepository {
        return CoinRepository(
            apiService = apiService,
            tokenRepository = getTokenRepository(context)
        )
    }
    
    /**
     * 获取更新仓库实例
     */
    fun getUpdateRepository(context: Context): com.yhchat.canary.data.repository.UpdateRepository {
        return com.yhchat.canary.data.repository.UpdateRepository(context)
    }



    /**
     * 获取黑名单仓库实例
     */
    fun getBlocklistRepository(context: Context): com.yhchat.canary.data.repository.BlocklistRepository {
        return com.yhchat.canary.data.repository.BlocklistRepository(context)
    }

}
