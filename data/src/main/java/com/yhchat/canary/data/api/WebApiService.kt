package com.yhchat.canary.data.api

import com.yhchat.canary.data.model.BaseResponse
import com.yhchat.canary.data.model.MyBotListResponse
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.Header
import retrofit2.http.POST

/**
 * Web API 服务接口 - 用于 chat-web-go.jwzhd.com 域名的API
 */
interface WebApiService {
    
    /**
     * 获取我创建的机器人列表
     */
    @POST("v1/bot/bot-group-list")
    suspend fun getMyBotList(
        @Header("token") token: String,
    ): Response<MyBotListResponse>
    
    /**
     * 恢复机器人订阅链接
     */
    @POST("v1/bot/bot-link-reset")
    suspend fun resetBotLink(
        @Header("token") token: String,
        @Body request: Map<String, String>
    ): Response<BaseResponse>
}