package com.yhchat.canary.data.repository

import android.util.Log
import com.yhchat.canary.data.api.ApiService
import com.yhchat.canary.data.api.WebApiService
import com.yhchat.canary.data.model.BotUsageRemoveFollowerRequest
import com.yhchat.canary.data.model.BotUsageRemoveGroupRequest
import com.yhchat.canary.proto.bot.list_follower
import com.yhchat.canary.proto.bot.list_follower_send
import com.yhchat.canary.proto.bot.list_join_group
import com.yhchat.canary.proto.bot.list_join_group_send
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class BotRepository @Inject constructor(
    private val apiService: ApiService,
    private val webApiService: WebApiService,
    private val tokenRepository: TokenRepository
) {
    
    companion object {
        private const val TAG = "BotRepository"
    }
    
    suspend fun getBotFollowerList(
        botId: String,
        page: Int = 1,
        size: Int = 20,
        keywords: String = ""
    ): Result<list_follower> {
        return try {
            val token = tokenRepository.getTokenSync()
                ?: return Result.failure(Exception("未登录"))

            val request = list_follower_send.newBuilder()
                .setBotId(botId)
                .setKeywords(keywords)
                .setData(
                    list_follower_send.Data.newBuilder()
                        .setPage(page)
                        .setSize(size)
                        .build()
                )
                .build()

            val response = apiService.getBotFollowerList(
                token = token,
                body = request.toByteArray().toRequestBody("application/x-protobuf".toMediaType())
            )

            if (!response.isSuccessful) {
                return Result.failure(Exception("请求失败: ${response.code()} ${response.message()}"))
            }

            val responseBody = response.body()?.bytes()
                ?: return Result.failure(Exception("响应数据为空"))

            val result = list_follower.parseFrom(responseBody)
            if (result.status.code != 1) {
                return Result.failure(Exception(result.status.msg.ifBlank { "获取使用用户列表失败" }))
            }

            Result.success(result)
        } catch (e: Exception) {
            Log.e(TAG, "获取机器人使用用户列表失败", e)
            Result.failure(e)
        }
    }

    suspend fun getBotJoinGroupList(
        botId: String,
        page: Int = 1,
        size: Int = 20,
        keywords: String = ""
    ): Result<list_join_group> {
        return try {
            val token = tokenRepository.getTokenSync()
                ?: return Result.failure(Exception("未登录"))

            val request = list_join_group_send.newBuilder()
                .setBotId(botId)
                .setKeywords(keywords)
                .setData(
                    list_join_group_send.Data.newBuilder()
                        .setPage(page)
                        .setSize(size)
                        .build()
                )
                .build()

            val response = apiService.getBotJoinGroupList(
                token = token,
                body = request.toByteArray().toRequestBody("application/x-protobuf".toMediaType())
            )

            if (!response.isSuccessful) {
                return Result.failure(Exception("请求失败: ${response.code()} ${response.message()}"))
            }

            val responseBody = response.body()?.bytes()
                ?: return Result.failure(Exception("响应数据为空"))

            val result = list_join_group.parseFrom(responseBody)
            if (result.status.code != 1) {
                return Result.failure(Exception(result.status.msg.ifBlank { "获取加入群聊列表失败" }))
            }

            Result.success(result)
        } catch (e: Exception) {
            Log.e(TAG, "获取机器人加入群聊列表失败", e)
            Result.failure(e)
        }
    }

    /**
     * 获取我创建的机器人列表
     */
    suspend fun getMyBotList(): Result<List<com.yhchat.canary.data.model.CreatedBot>> {
        return try {
            
            val token = tokenRepository.getTokenSync()
            if (token.isNullOrEmpty()) {
                Log.e(TAG, "Token 为空")
                return Result.failure(Exception("未登录"))
            }
            
            val response = webApiService.getMyBotList(token)
            
            if (response.isSuccessful) {
                val responseBody = response.body()
                if (responseBody != null && responseBody.code == 1) {
                    val botList = responseBody.data.list.bots
                    Result.success(botList)
                } else {
                    Log.e(TAG, "获取机器人列表失败: ${responseBody?.message}")
                    Result.failure(Exception(responseBody?.message ?: "获取失败"))
                }
            } else {
                val errorBody = response.errorBody()?.string()
                Log.e(TAG, "获取机器人列表失败: ${response.code()} - $errorBody")
                Result.failure(Exception("获取机器人列表失败: ${response.code()} - $errorBody"))
            }
        } catch (e: Exception) {
            Log.e(TAG, "获取机器人列表异常", e)
            Result.failure(e)
        }
    }

    suspend fun removeBotFollower(botId: String, userId: String): Result<Unit> {
        return try {
            val token = tokenRepository.getTokenSync()
                ?: return Result.failure(Exception("Not logged in"))
            val response = apiService.removeBotFollower(
                token = token,
                request = BotUsageRemoveFollowerRequest(botId = botId, userId = userId)
            )
            val body = response.body()
            if (response.isSuccessful && body?.code == 1) {
                Result.success(Unit)
            } else {
                Result.failure(Exception(body?.message ?: "Remove failed"))
            }
        } catch (e: Exception) {
            Log.e(TAG, "Remove bot follower failed", e)
            Result.failure(e)
        }
    }

    suspend fun removeBotGroup(botId: String, groupId: String): Result<Unit> {
        return try {
            val token = tokenRepository.getTokenSync()
                ?: return Result.failure(Exception("Not logged in"))
            val response = apiService.removeBotGroup(
                token = token,
                request = BotUsageRemoveGroupRequest(botId = botId, groupId = groupId)
            )
            val body = response.body()
            if (response.isSuccessful && body?.code == 1) {
                Result.success(Unit)
            } else {
                Result.failure(Exception(body?.message ?: "Remove failed"))
            }
        } catch (e: Exception) {
            Log.e(TAG, "Remove bot group failed", e)
            Result.failure(e)
        }
    }
}
