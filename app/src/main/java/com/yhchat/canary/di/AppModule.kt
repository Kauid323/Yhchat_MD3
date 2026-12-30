package com.yhchat.canary.di

import android.content.Context
import com.yhchat.canary.data.api.ApiClient
import com.yhchat.canary.data.api.ApiService
import com.yhchat.canary.data.api.WebApiService
import com.yhchat.canary.data.local.GlobalDatabase
import com.yhchat.canary.data.local.KnownDeviceDao
import com.yhchat.canary.data.local.SavedAccountDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * 应用级别依赖注入模块
 */
@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun provideContext(@ApplicationContext context: Context): Context {
        return context
    }

    @Provides
    @Singleton
    fun provideApiService(): ApiService {
        return ApiClient.apiService
    }

    @Provides
    @Singleton
    fun provideWebApiService(): WebApiService {
        return ApiClient.webApiService
    }

    @Provides
    @Singleton
    fun provideSavedAccountDao(@ApplicationContext context: Context): SavedAccountDao {
        return GlobalDatabase.getDatabase(context).savedAccountDao()
    }

    @Provides
    @Singleton
    fun provideKnownDeviceDao(@ApplicationContext context: Context): KnownDeviceDao {
        return GlobalDatabase.getDatabase(context).knownDeviceDao()
    }
}
