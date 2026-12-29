package com.yhchat.canary.di

import android.content.Context
import com.yhchat.canary.data.api.ApiService
import com.yhchat.canary.data.repository.CacheRepository
import com.yhchat.canary.data.repository.MessageRepository
import com.yhchat.canary.data.repository.TokenRepository
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object MessageModule {

    @Provides
    @Singleton
    fun provideCacheRepository(
        @ApplicationContext context: Context
    ): CacheRepository {
        return CacheRepository(context)
    }

    @Provides
    @Singleton
    fun provideMessageRepository(
        apiService: ApiService,
        tokenRepository: TokenRepository,
        cacheRepository: CacheRepository
    ): MessageRepository {
        return MessageRepository(apiService, tokenRepository, cacheRepository)
    }

}
