package com.yhchat.canary.data.repository

import android.util.Log
import com.yhchat.canary.proto.group.Bot_data
import com.yhchat.canary.proto.group.bot_list
import com.yhchat.canary.proto.group.bot_list_send
import com.yhchat.canary.proto.instruction.get_bot_instruction
import com.yhchat.canary.proto.instruction.instruction_list
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class GroupRepository @Inject constructor(
    private val apiService: com.yhchat.canary.data.api.ApiService,
    private val tokenRepository: TokenRepository
) {

    private val tag = "GroupRepository"
    private val baseUrl = "https://chat-go.jwzhd.com"
    private val client = OkHttpClient.Builder()
        .connectTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
        .readTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
        .writeTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
        .build()

    /**
     * 获取机器人私聊指令列表（ProtoBuf API）
     */
    suspend fun getBotInstructionList(botId: String): Result<List<com.yhchat.canary.data.model.Instruction>> {
        return try {
            val token = tokenRepository.getTokenSync()
            if (token == null) {
                return Result.failure(Exception("未登录"))
            }

            val request = get_bot_instruction.newBuilder()
                .setId(botId)
                .build()

            val requestBody = request.toByteArray()
                .toRequestBody("application/x-protobuf".toMediaTypeOrNull())

            val response = apiService.getBotInstructionListProto(token, requestBody)

            if (response.isSuccessful) {
                val responseBody = response.body()?.bytes()
                if (responseBody != null) {
                    val parsed = instruction_list.parseFrom(responseBody)
                    if (parsed.status.code == 1L) {
                        val instructions = parsed.dataList.map { item ->
                            com.yhchat.canary.data.model.Instruction(
                                botId = item.botId,
                                botName = "",
                                name = item.commandName,
                                desc = item.commandDescription,
                                id = item.commandId,
                                sort = 0,
                                auth = 0,
                                type = item.instructionType.toInt(),
                                hintText = "",
                                defaultText = item.defaultText,
                                form = item.botSettingsJson
                            )
                        }
                        Result.success(instructions)
                    } else {
                        Result.failure(Exception(parsed.status.msg))
                    }
                } else {
                    Result.failure(Exception("响应体为空"))
                }
            } else {
                Result.failure(Exception("请求失败: ${response.code()}"))
            }
        } catch (e: Exception) {
            Log.e(tag, "获取机器人私聊指令失败", e)
            Result.failure(e)
        }
    }

    /**
     * 设置群聊消息自动销毁时间
     * POST /v1/group/edit-auto-delete-message
     */
    suspend fun editAutoDeleteMessage(
        groupId: String,
        autoDeleteMessage: Int
    ): Result<Boolean> = withContext(Dispatchers.IO) {
        val token = tokenRepository.getTokenSync()
        if (token.isNullOrEmpty()) {
            return@withContext Result.failure(Exception("未登录"))
        }

        return@withContext try {
            val request = com.yhchat.canary.data.api.EditAutoDeleteMessageRequest(
                groupId = groupId,
                autoDeleteMessage = autoDeleteMessage
            )

            val response = apiService.editAutoDeleteMessage(token, request)
            if (response.isSuccessful) {
                val body = response.body()
                if (body != null && body.code == 1) {
                    Result.success(true)
                } else {
                    Result.failure(Exception(body?.message ?: "设置失败"))
                }
            } else {
                Result.failure(Exception("网络请求失败: ${response.code()}"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * 设置消息类型限制
     * POST /v1/group/msg-type-limit
     */
    suspend fun setMessageTypeLimit(
        groupId: String,
        messageTypes: String  // 例如: "1,2,3,4"
    ): Result<Boolean> = withContext(Dispatchers.IO) {
        val token = tokenRepository.getTokenSync()
        if (token.isNullOrEmpty()) {
            Log.e(tag, "❌ No token available")
            return@withContext Result.failure(Exception("未登录"))
        }

        return@withContext try {
            val requestBody = """{"groupId":"$groupId","type":"$messageTypes"}"""
                .toRequestBody("application/json".toMediaTypeOrNull())

            val request = Request.Builder()
                .url("$baseUrl/v1/group/msg-type-limit")
                .addHeader("token", token)
                .post(requestBody)
                .build()

            val response = client.newCall(request).execute()

            if (response.isSuccessful) {
                response.body.string()
                Result.success(true)
            } else {
                Log.e(tag, "❌ HTTP error: ${response.code}")
                Result.failure(Exception("设置消息类型限制失败: ${response.code}"))
            }
        } catch (e: IOException) {
            Log.e(tag, "Network error", e)
            Result.failure(e)
        } catch (e: Exception) {
            Log.e(tag, "Unknown error", e)
            Result.failure(e)
        }
    }
    
    /**
     * 踢出群成员
     * POST /v1/group/remove-member
     */
    suspend fun removeMember(
        groupId: String,
        userId: String
    ): Result<Boolean> = withContext(Dispatchers.IO) {
        val token = tokenRepository.getTokenSync()
        if (token.isNullOrEmpty()) {
            Log.e(tag, "❌ No token available")
            return@withContext Result.failure(Exception("未登录"))
        }

        return@withContext try {
            val requestBody = """{"groupId":"$groupId","userId":"$userId"}"""
                .toRequestBody("application/json".toMediaTypeOrNull())

            val request = Request.Builder()
                .url("$baseUrl/v1/group/remove-member")
                .addHeader("token", token)
                .post(requestBody)
                .build()

            val response = client.newCall(request).execute()

            if (response.isSuccessful) {
                response.body.string()
                Result.success(true)
            } else {
                Log.e(tag, "❌ HTTP error: ${response.code}")
                Result.failure(Exception("踢出用户失败: ${response.code}"))
            }
        } catch (e: IOException) {
            Log.e(tag, "Network error", e)
            Result.failure(e)
        } catch (e: Exception) {
            Log.e(tag, "Unknown error", e)
            Result.failure(e)
        }
    }
    
    /**
     * 转让群主
     * POST /v1/group/transfer-group
     */
    suspend fun transferGroupOwner(
        groupId: String,
        userId: String
    ): Result<Boolean> = withContext(Dispatchers.IO) {
        val token = tokenRepository.getTokenSync()
        if (token.isNullOrEmpty()) {
            Log.e(tag, "❌ No token available")
            return@withContext Result.failure(Exception("未登录"))
        }

        return@withContext try {
            val requestBody = """{"groupId":"$groupId","userId":"$userId"}"""
                .toRequestBody("application/json".toMediaTypeOrNull())

            val request = Request.Builder()
                .url("$baseUrl/v1/group/transfer-group")
                .addHeader("token", token)
                .post(requestBody)
                .build()

            val response = client.newCall(request).execute()

            if (response.isSuccessful) {
                response.body.string()
                Result.success(true)
            } else {
                Log.e(tag, "❌ HTTP error: ${response.code}")
                Result.failure(Exception("转让群主失败: ${response.code}"))
            }
        } catch (e: IOException) {
            Log.e(tag, "Network error", e)
            Result.failure(e)
        } catch (e: Exception) {
            Log.e(tag, "Unknown error", e)
            Result.failure(e)
        }
    }

    
    /**
     * 禁言群成员
     * POST /v1/group/gag-member
     * @param gagTime 禁言时间: 0-取消禁言, 600-10分钟, 3600-1小时, 21600-6小时, 43200-12小时, 1-永久禁言
     */
    suspend fun gagMember(
        groupId: String,
        userId: String,
        gagTime: Int
    ): Result<Boolean> = withContext(Dispatchers.IO) {
        val token = tokenRepository.getTokenSync()
        if (token.isNullOrEmpty()) {
            Log.e(tag, "❌ No token available")
            return@withContext Result.failure(Exception("未登录"))
        }

        return@withContext try {
            val requestBody = """{"groupId":"$groupId","userId":"$userId","gag":$gagTime}"""
                .toRequestBody("application/json".toMediaTypeOrNull())

            val request = Request.Builder()
                .url("$baseUrl/v1/group/gag-member")
                .addHeader("token", token)
                .post(requestBody)
                .build()

            val response = client.newCall(request).execute()

            if (response.isSuccessful) {
                response.body.string()
                Result.success(true)
            } else {
                Log.e(tag, "❌ HTTP error: ${response.code}")
                Result.failure(Exception("禁言用户失败: ${response.code}"))
            }
        } catch (e: IOException) {
            Log.e(tag, "Network error", e)
            Result.failure(e)
        } catch (e: Exception) {
            Log.e(tag, "Unknown error", e)
            Result.failure(e)
        }
    }
    
    /**
     * 设置管理员（上任/卸任）
     * POST /v1/group/manage-setting
     * @param userLevel 用户等级: 0-普通成员, 2-管理员
     */
    suspend fun setMemberRole(
        groupId: String,
        userId: String,
        userLevel: Int
    ): Result<Boolean> = withContext(Dispatchers.IO) {
        val token = tokenRepository.getTokenSync()
        if (token.isNullOrEmpty()) {
            Log.e(tag, "❌ No token available")
            return@withContext Result.failure(Exception("未登录"))
        }

        return@withContext try {
            val requestBody = """{"groupId":"$groupId","userId":"$userId","userLevel":$userLevel}"""
                .toRequestBody("application/json".toMediaTypeOrNull())

            val request = Request.Builder()
                .url("$baseUrl/v1/group/manage-setting")
                .addHeader("token", token)
                .post(requestBody)
                .build()

            val response = client.newCall(request).execute()

            if (response.isSuccessful) {
                response.body.string()
                Result.success(true)
            } else {
                Log.e(tag, "❌ HTTP error: ${response.code}")
                Result.failure(Exception("设置成员角色失败: ${response.code}"))
            }
        } catch (e: IOException) {
            Log.e(tag, "Network error", e)
            Result.failure(e)
        } catch (e: Exception) {
            Log.e(tag, "Unknown error", e)
            Result.failure(e)
        }
    }
    
    /**
     * 获取群机器人列表（ProtoBuf API，包含详细指令信息）
     */
    suspend fun getGroupBotList(groupId: String): Result<List<com.yhchat.canary.data.model.Instruction>> {
        return try {
            val token = tokenRepository.getTokenSync()
            if (token == null) {
                return Result.failure(Exception("未登录"))
            }
            
            // 构建ProtoBuf请求
            val request = bot_list_send.newBuilder()
                .setGroupId(groupId)
                .build()
            
            val requestBody = request.toByteArray()
                .toRequestBody("application/x-protobuf".toMediaTypeOrNull())
            
            val response = apiService.getGroupBotList(token, requestBody)
            
            if (response.isSuccessful) {
                val responseBody = response.body()?.bytes()
                if (responseBody != null) {
                    val botListResponse = bot_list.parseFrom(responseBody)
                    
                    if (botListResponse.status.code == 1) {
                        // 解析指令列表 - 注意：protobuf中字段名是instruction（单数）
                        val instructions = botListResponse.instructionList.map { instructionData ->
                            com.yhchat.canary.data.model.Instruction(
                                id = instructionData.id,
                                botId = instructionData.botId,
                                name = instructionData.name,
                                desc = instructionData.desc,
                                botName = instructionData.botName,
                                type = instructionData.type,
                                hintText = instructionData.hintText,
                                defaultText = instructionData.defaultText,
                                form = instructionData.form,
                                sort = instructionData.sort.toInt(),
                                auth = 0 // ProtoBuf中没有auth字段，默认为0
                            )
                        }
                        
                        
                        // 同时获取机器人列表，供后续使用
                        val bots = botListResponse.botList.map { botData ->
                            botData
                        }
                        
                        Result.success(instructions)
                    } else {
                        Result.failure(Exception(botListResponse.status.msg))
                    }
                } else {
                    Result.failure(Exception("响应体为空"))
                }
            } else {
                Result.failure(Exception("请求失败: ${response.code()}"))
            }
        } catch (e: Exception) {
            Log.e(tag, "获取群机器人列表失败", e)
            Result.failure(e)
        }
    }
    
    /**
     * 获取群聊中的机器人列表（返回机器人数据）
     */
    suspend fun getGroupBots(groupId: String): Result<List<Bot_data>> {
        return try {
            val token = tokenRepository.getTokenSync()
            if (token == null) {
                return Result.failure(Exception("未登录"))
            }
            
            // 构建ProtoBuf请求
            val request = bot_list_send.newBuilder()
                .setGroupId(groupId)
                .build()
            
            val requestBody = request.toByteArray()
                .toRequestBody("application/x-protobuf".toMediaTypeOrNull())
            
            val response = apiService.getGroupBotList(token, requestBody)
            
            if (response.isSuccessful) {
                val responseBody = response.body()?.bytes()
                if (responseBody != null) {
                    val botListResponse = bot_list.parseFrom(responseBody)
                    
                    if (botListResponse.status.code == 1) {
                        val bots = botListResponse.botList
                        Result.success(bots)
                    } else {
                        Result.failure(Exception(botListResponse.status.msg))
                    }
                } else {
                    Result.failure(Exception("响应体为空"))
                }
            } else {
                Result.failure(Exception("请求失败: ${response.code()}"))
            }
        } catch (e: Exception) {
            Log.e(tag, "获取群机器人列表失败", e)
            Result.failure(e)
        }
    }

    /**
     * 编辑机器人在群聊中的管理权限。
     * 只提交 [permissions] 里给出的那几项，key 用服务端下发的 key（如 allowGetGroupMembers）。
     */
    suspend fun editBotGroupPermission(
        groupId: String,
        botId: String,
        permissions: Map<String, Boolean>
    ): Result<Boolean> {
        return try {
            val token = tokenRepository.getTokenSync()
            if (token.isNullOrEmpty()) {
                return Result.failure(Exception("未登录"))
            }

            val response = apiService.editBotGroupPermission(
                token = token,
                request = com.yhchat.canary.data.api.BotGroupPermissionEditRequest(
                    botId = botId,
                    groupId = groupId,
                    permissions = permissions
                )
            )

            if (response.isSuccessful) {
                val body = response.body()
                if (body != null && body.code == 1) {
                    Result.success(true)
                } else {
                    Result.failure(Exception(body?.message ?: "更新机器人权限失败"))
                }
            } else {
                Result.failure(Exception("网络请求失败: ${response.code()}"))
            }
        } catch (e: Exception) {
            Log.e(tag, "编辑机器人群权限失败", e)
            Result.failure(e)
        }
    }

    suspend fun getBotGroupPermission(
        groupId: String,
        botId: String
    ): Result<com.yhchat.canary.data.api.BotGroupPermissionData> {
        return try {
            val token = tokenRepository.getTokenSync()
            if (token.isNullOrEmpty()) {
                return Result.failure(Exception("未登录"))
            }

            val response = apiService.getBotGroupPermission(
                token = token,
                request = com.yhchat.canary.data.api.BotGroupPermissionGetRequest(
                    botId = botId,
                    groupId = groupId
                )
            )

            if (response.isSuccessful) {
                val body = response.body()
                val data = body?.data
                if (body != null && body.code == 1 && data != null) {
                    Result.success(data)
                } else {
                    Result.failure(Exception(body?.msg ?: "获取机器人权限失败"))
                }
            } else {
                Result.failure(Exception("网络请求失败: ${response.code()}"))
            }
        } catch (e: Exception) {
            Log.e(tag, "获取机器人群权限失败", e)
            Result.failure(e)
        }
    }

    /**
     * 获取机器人设置表单。
     *
     * 注意参数名：读取接口用 chatId（虽然语义上是群 ID），提交接口用 groupId。
     * 这是服务端定的，不要"顺手统一"。
     */
    suspend fun getBotUserSettings(
        botId: String,
        chatId: String
    ): Result<List<com.yhchat.canary.data.model.BotSettingItem>> {
        return try {
            val token = tokenRepository.getTokenSync()
            if (token.isNullOrEmpty()) {
                return Result.failure(Exception("未登录"))
            }

            val response = apiService.getBotUserSettings(
                token = token,
                request = com.yhchat.canary.data.api.BotUserSettingsGetRequest(
                    botId = botId,
                    chatId = chatId
                )
            )

            if (response.isSuccessful) {
                val body = response.body()
                val items = body?.data?.settingsJson
                when {
                    body == null -> Result.failure(Exception("获取机器人设置失败"))
                    body.code != 1 -> Result.failure(Exception(body.msg.ifBlank { "获取机器人设置失败" }))
                    // 空列表是合法结果：机器人自称有设置功能但一项都没配
                    else -> Result.success(items.orEmpty())
                }
            } else {
                Result.failure(Exception("网络请求失败: ${response.code()}"))
            }
        } catch (e: Exception) {
            Log.e(tag, "获取机器人设置失败", e)
            Result.failure(e)
        }
    }

    /**
     * 提交机器人设置。
     *
     * [items] 是「已改好值的全部项」—— 服务端按整体覆盖处理，所以必须把没改的项
     * 也原样带上，否则那些项会被当成空。
     */
    suspend fun saveBotSettings(
        botId: String,
        groupId: String,
        items: List<com.yhchat.canary.data.model.BotSettingSubmit>
    ): Result<Boolean> {
        return try {
            val token = tokenRepository.getTokenSync()
            if (token.isNullOrEmpty()) {
                return Result.failure(Exception("未登录"))
            }

            val response = apiService.sendBotSettings(
                token = token,
                request = com.yhchat.canary.data.model.BotSettingSubmitter.buildRequest(
                    botId = botId,
                    groupId = groupId,
                    items = items
                )
            )

            if (response.isSuccessful) {
                val body = response.body()
                if (body != null && body.code == 1) {
                    Result.success(true)
                } else {
                    Result.failure(Exception(body?.message ?: "保存机器人设置失败"))
                }
            } else {
                Result.failure(Exception("网络请求失败: ${response.code()}"))
            }
        } catch (e: Exception) {
            Log.e(tag, "保存机器人设置失败", e)
            Result.failure(e)
        }
    }
    
    /**
     * 获取群指令列表（JSON API）
     */
    suspend fun getInstructionList(groupId: String): Result<List<com.yhchat.canary.data.model.Instruction>> {
        return try {
            val token = tokenRepository.getTokenSync()
            if (token == null) {
                return Result.failure(Exception("未登录"))
            }
            
            val response = apiService.getInstructionList(
                token = token,
                request = com.yhchat.canary.data.model.GroupIdRequest(groupId = groupId)
            )
            
            if (response.isSuccessful && response.body()?.code == 1) {
                val instructions: List<com.yhchat.canary.data.model.Instruction> = response.body()?.data?.instructions ?: emptyList()
                Result.success(instructions)
            } else {
                Result.failure(Exception(response.body()?.msg ?: "获取指令列表失败"))
            }
        } catch (e: Exception) {
            Log.e(tag, "获取指令列表失败", e)
            Result.failure(e)
        }
    }
    
    /**
     * 获取群聊菜单按钮
     */
    suspend fun getGroupMenuButtons(groupId: String): Result<List<com.yhchat.canary.data.model.MenuButton>> {
        return try {
            val token = tokenRepository.getTokenSync()
            if (token == null) {
                return Result.failure(Exception("未登录"))
            }
            
            // 构建ProtoBuf请求
            val request = bot_list_send.newBuilder()
                .setGroupId(groupId)
                .build()
            
            val requestBody = request.toByteArray()
                .toRequestBody("application/x-protobuf".toMediaTypeOrNull())
            
            val response = apiService.getGroupBotList(token, requestBody)
            
            if (response.isSuccessful) {
                val responseBody = response.body()?.bytes()
                if (responseBody != null) {
                    val botListResponse = bot_list.parseFrom(responseBody)
                    
                    if (botListResponse.status.code == 1) {
                        // 解析菜单按钮列表
                        val menuButtons = botListResponse.menuList.map { menuData ->
                            com.yhchat.canary.data.model.MenuButton(
                                id = menuData.id,
                                botId = menuData.botId,
                                name = menuData.name,
                                content = menuData.content,
                                menuType = menuData.menuType,
                                createTime = menuData.createTime,
                                menuAction = menuData.menuAction,
                                select = menuData.select
                            )
                        }
                        
                        menuButtons.forEach { button ->
                            Log.d(tag, "  - 按钮: id=${button.id}, name=${button.name}, content=${button.content}, botId=${button.botId}, type=${button.menuType}")
                        }
                        Result.success(menuButtons)
                    } else {
                        Result.failure(Exception(botListResponse.status.msg))
                    }
                } else {
                    Result.failure(Exception("响应体为空"))
                }
            } else {
                Result.failure(Exception("请求失败: ${response.code()}"))
            }
        } catch (e: Exception) {
            Log.e(tag, "获取群聊菜单按钮失败", e)
            Result.failure(e)
        }
    }
    
    /**
     * 点击菜单按钮
     */
    suspend fun clickMenuButton(
        buttonId: Long,
        chatId: String,
        chatType: Int,
        value: String = ""
    ): Result<Boolean> {
        return try {
            val token = tokenRepository.getTokenSync()
            if (token == null) {
                return Result.failure(Exception("未登录"))
            }
            
            val request = com.yhchat.canary.data.api.MenuEventRequest(
                id = buttonId,
                chatId = chatId,
                chatType = chatType,
                value = value
            )
            
            val response = apiService.menuEvent(token, request)
            
            if (response.isSuccessful && response.body()?.code == 1) {
                Result.success(true)
            } else {
                Result.failure(Exception(response.body()?.message ?: "点击失败"))
            }
        } catch (e: Exception) {
            Log.e(tag, "菜单按钮点击失败", e)
            Result.failure(e)
        }
    }
    
    /**
     * 邀请加入群聊
     */
    suspend fun inviteToGroup(chatId: String, chatType: Int, groupId: String): Result<Boolean> {
        return try {
            val token = tokenRepository.getTokenSync()
            if (token == null) {
                return Result.failure(Exception("未登录"))
            }
            
            val response = apiService.inviteToGroup(
                token = token,
                request = com.yhchat.canary.data.model.InviteGroupRequest(
                    chatId = chatId,
                    chatType = chatType,
                    groupId = groupId
                )
            )
            
            if (response.isSuccessful && response.body()?.code == 1) {
                Result.success(true)
            } else {
                Result.failure(Exception(response.body()?.message ?: "邀请失败"))
            }
        } catch (e: Exception) {
            Log.e(tag, "邀请失败", e)
            Result.failure(e)
        }
    }
    
    /**
     * 设置我的群昵称
     */
    suspend fun editMyGroupNickname(groupId: String, nickname: String): Result<Boolean> {
        return try {
            val token = tokenRepository.getTokenSync()
            if (token == null) {
                return Result.failure(Exception("未登录"))
            }
            
            val response = apiService.editMyGroupNickname(
                token = token,
                request = mapOf(
                    "groupId" to groupId,
                    "nickname" to nickname
                )
            )
            
            if (response.isSuccessful) {
                Result.success(true)
            } else {
                Result.failure(Exception("修改群昵称失败: ${response.code()}"))
            }
        } catch (e: Exception) {
            Log.e(tag, "修改群昵称失败", e)
            Result.failure(e)
        }
    }
    
    /**
     * 设置群口令（仅群主）
     */
    suspend fun editGroupKeyword(groupId: String, keyword: String): Result<Boolean> {
        return try {
            val token = tokenRepository.getTokenSync()
            if (token == null) {
                return Result.failure(Exception("未登录"))
            }
            
            val response = apiService.editGroupKeyword(
                token = token,
                request = mapOf(
                    "groupId" to groupId,
                    "keyword" to keyword
                )
            )
            
            if (response.isSuccessful && response.body()?.code == 1) {
                Result.success(true)
            } else {
                Result.failure(Exception("修改群口令失败: ${response.code()}"))
            }
        } catch (e: Exception) {
            Log.e(tag, "修改群口令失败", e)
            Result.failure(e)
        }
    }
    
    /**
     * 创建群聊
     */
    suspend fun createGroup(
        name: String,
        introduction: String,
        avatarUrl: String,
        category: String,
        categoryId: Int
    ): Result<String> {
        return try {
            val token = tokenRepository.getTokenSync()
            if (token == null) {
                return Result.failure(Exception("未登录"))
            }
            
            // 构建ProtoBuf请求
            val request = com.yhchat.canary.proto.group.create_group_send.newBuilder()
                .setName(name)
                .setIntroduction(introduction)
                .setAvatarUrl(avatarUrl)
                .setCategory(category)
                .setCategoryId(categoryId)
                .build()
            
            val requestBody = request.toByteArray()
                .toRequestBody("application/x-protobuf".toMediaTypeOrNull())
            
            val response = apiService.createGroup(token, requestBody)
            
            if (response.isSuccessful) {
                val responseBody = response.body()?.bytes()
                if (responseBody != null) {
                    val createGroupResponse = com.yhchat.canary.proto.group.create_group.parseFrom(responseBody)
                    
                    if (createGroupResponse.status.code == 1) {
                        val groupId = createGroupResponse.groupId
                        Result.success(groupId)
                    } else {
                        Result.failure(Exception(createGroupResponse.status.msg))
                    }
                } else {
                    Result.failure(Exception("响应体为空"))
                }
            } else {
                Result.failure(Exception("请求失败: ${response.code()}"))
            }
        } catch (e: Exception) {
            Log.e(tag, "创建群聊失败", e)
            Result.failure(e)
        }
    }
}
