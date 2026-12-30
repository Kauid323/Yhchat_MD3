package com.yhchat.canary.data.repository

import android.util.Log
import com.yhchat.canary.data.api.ApiService
import com.yhchat.canary.data.endpoint.user.toUserProfile
import com.yhchat.canary.data.model.*
import com.yhchat.canary.proto.*
import com.yhchat.canary.proto.user.OnlineDevicesResponse
import com.yhchat.canary.proto.yh.UserInfoResponse
import kotlinx.coroutines.CancellationException
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 用户数据仓库
 */
@Singleton
class UserRepository @Inject constructor(
    private val apiService: ApiService,
    private var tokenRepository: TokenRepository? = null
) {
    fun setTokenRepository(tokenRepository: TokenRepository?) {
        this.tokenRepository = tokenRepository
    }

    private suspend fun getToken(): String? {
        return tokenRepository?.getTokenSync()
    }
    
    // Compatibility path for initial login and callers not yet bound to a session.
    suspend fun getUserProfile(): Result<UserProfile> {
        return try {
            val token = getToken() ?: error("未登录")
            val response = apiService.getUserProfile(token)
            if (!response.isSuccessful) {
                response.errorBody()?.close()
                error("获取用户信息失败: ${response.code()}")
            }
            val body = requireNotNull(response.body()) { "响应为空" }
            Result.success(body.use { UserInfoResponse.parseFrom(it.byteStream()).toUserProfile() })
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            Result.failure(failure)
        }
    }

    /**
     * 获取验证码
     */
    suspend fun getCaptcha(): Result<CaptchaData> {
        return try {
            val response = apiService.getCaptcha()
            if (response.isSuccessful) {
                val captchaResponse = response.body()
                if (captchaResponse?.code == 1 && captchaResponse.data != null) {
                    Result.success(captchaResponse.data)
                } else {
                    Result.failure(Exception(captchaResponse?.message ?: "获取验证码失败"))
                }
            } else {
                Result.failure(Exception("获取验证码失败: ${response.code()} - ${response.message()}"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * 获取邮箱验证码
     */
    suspend fun getEmailVerificationCode(email: String, captchaCode: String, captchaId: String): Result<Map<String, Any>> {
        return try {
            val request = EmailVerificationRequest(
                email = email,
                code = captchaCode,
                id = captchaId
            )
            val response = apiService.getEmailVerificationCode(request)
            if (response.isSuccessful) {
                val emailResponse = response.body()
                if (emailResponse?.get("code") == 1) {
                    Result.success(emailResponse)
                } else {
                    Result.failure(Exception(emailResponse?.get("msg")?.toString() ?: "获取邮箱验证码失败"))
                }
            } else {
                Result.failure(Exception("获取邮箱验证码失败: ${response.code()} - ${response.message()}"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * 更改密码
     */
    suspend fun changePassword(request: ChangePasswordRequest): Result<Map<String, Any>> {
        return try {
            val response = apiService.changePassword(request)
            if (response.isSuccessful) {
                val changePasswordResponse = response.body()
                if (changePasswordResponse?.get("code") == 1) {
                    Result.success(changePasswordResponse)
                } else {
                    Result.failure(Exception(changePasswordResponse?.get("msg")?.toString() ?: "更改密码失败"))
                }
            } else {
                Result.failure(Exception("更改密码失败: ${response.code()} - ${response.message()}"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * 获取短信验证码
     */
    suspend fun getSmsCaptcha(mobile: String, captchaCode: String, captchaId: String): Result<Boolean> {
        return try {
            val request = SmsCaptchaRequest(
                mobile = mobile,
                code = captchaCode,
                id = captchaId
            )
            val response = apiService.getSmsCaptcha(request)
            if (response.isSuccessful) {
                val smsResponse = response.body()
                if (smsResponse?.get("code") == 1) {
                    Result.success(true)
                } else {
                    Result.failure(Exception(smsResponse?.get("msg")?.toString() ?: "获取短信验证码失败"))
                }
            } else {
                Result.failure(Exception("获取短信验证码失败: ${response.code()} - ${response.message()}"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * 获取滑块验证码。
     *
     * 返回的底图/碎片是 base64 data URI，这里原样交给上层，由 UI 决定怎么解码，
     * 避免在数据层引入 Android 的 Bitmap 依赖。
     */
    suspend fun getSlideCaptcha(): Result<SlideCaptchaData> {
        return try {
            val response = apiService.getSlideCaptcha()
            if (response.isSuccessful) {
                val body = response.body()
                val data = body?.data
                if (body?.code == 1 && data != null) {
                    Result.success(data)
                } else {
                    Result.failure(Exception(body?.message ?: "获取滑块验证码失败"))
                }
            } else {
                Result.failure(Exception("获取滑块验证码失败: ${response.code()} - ${response.message()}"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * 用滑块验证码获取短信验证码。
     *
     * @param x 碎片在底图上的最终横坐标（底图原始像素，不是屏幕 dp）
     */
    suspend fun getSmsCaptchaBySlide(mobile: String, captchaId: String, x: Int): Result<Boolean> {
        return try {
            val request = SlideSmsCaptchaRequest(
                mobile = mobile,
                platform = "yhchat canary 21.7 dev",
                id = captchaId,
                x = x
            )
            val response = apiService.getSmsCaptchaBySlide(request)
            if (response.isSuccessful) {
                val body = response.body()
                if (body?.get("code") == 1) {
                    Result.success(true)
                } else {
                    Result.failure(Exception(body?.get("msg")?.toString() ?: "获取短信验证码失败"))
                }
            } else {
                Result.failure(Exception("获取短信验证码失败: ${response.code()} - ${response.message()}"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * 验证码登录
     */
    suspend fun verificationLogin(mobile: String, captcha: String, deviceId: String): Result<LoginData> {
        return try {
            val request = LoginRequest(
                mobile = mobile,
                captcha = captcha,
                deviceId = deviceId,
                platform = "yhchat canary 21.7 dev"
            )
            val response = apiService.verificationLogin(request)
            if (response.isSuccessful) {
                val loginResponse = response.body()
                if (loginResponse?.code == 1 && loginResponse.data != null) {
                    Result.success(loginResponse.data)
                } else {
                    Result.failure(Exception(loginResponse?.message ?: "登录失败"))
                }
            } else {
                Result.failure(Exception("登录失败: ${response.code()} - ${response.message()}"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /** 手机号验证码注册。注册成功后服务端直接返回登录 token。 */
    suspend fun verificationRegister(
        mobile: String,
        captcha: String,
        deviceId: String,
        nickname: String,
        inviteCode: String
    ): Result<LoginData> {
        return try {
            val request = RegisterRequest(
                mobile = mobile,
                captcha = captcha,
                deviceId = deviceId,
                platform = "android",
                nickname = nickname,
                inviteCode = inviteCode
            )
            val response = apiService.verificationRegister(request)
            if (response.isSuccessful) {
                val registerResponse = response.body()
                if (registerResponse?.code == 1 && registerResponse.data != null) {
                    Result.success(registerResponse.data)
                } else {
                    Result.failure(Exception(registerResponse?.message ?: "注册失败"))
                }
            } else {
                Result.failure(Exception("注册失败: ${response.code()} - ${response.message()}"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
    
    /**
     * 邮箱登录
     */
    suspend fun emailLogin(email: String, password: String, deviceId: String): Result<LoginData> {
        return try {
            val request = LoginRequest(
                email = email,
                password = password,
                deviceId = deviceId,
                platform = "yhchat canary 21.7 dev"
            )
            val response = apiService.emailLogin(request)
            if (response.isSuccessful) {
                val loginResponse = response.body()
                if (loginResponse?.code == 1 && loginResponse.data != null) {
                    Result.success(loginResponse.data)
                } else {
                    Result.failure(Exception(loginResponse?.message ?: "登录失败"))
                }
            } else {
                Result.failure(Exception("登录失败: ${response.code()} - ${response.message()}"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
    
    /**
     * 退出登录
     */
    suspend fun logout(deviceId: String): Result<Boolean> {
        return try {
            val token = getToken() ?: return Result.failure(Exception("未登录"))
            val request = mapOf("deviceId" to deviceId)
            val response = apiService.logout(token, request)
            if (response.isSuccessful) {
                Result.success(true)
            } else {
                Result.failure(Exception("退出登录失败: ${response.code()}"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // ========== 消息相关功能 ==========
    
    /**
     * 获取消息列表（按序列）
     */
    suspend fun listMessageBySeq(chatId: String, chatType: Int, msgSeq: Long = 0): Result<List<ChatMessage>> {
        return try {
            val token = getToken() ?: return Result.failure(Exception("未登录"))
            
            // 构建protobuf请求
            val requestBuilder = list_message_by_seq_send.newBuilder()
            requestBuilder.chatId = chatId
            requestBuilder.chatType = chatType.toLong()
            requestBuilder.msgSeq = msgSeq

            val requestBytes = requestBuilder.build().toByteArray()
            val requestBody = requestBytes.toRequestBody(
                "application/x-protobuf".toMediaType()
            )
            
            val response = apiService.listMessageBySeq(token, requestBody)
            
            if (response.isSuccessful) {
                val responseBytes = response.body()?.bytes() ?: return Result.failure(Exception("响应为空"))
                val messageResponse = list_message_by_seq.parseFrom(responseBytes)
                
                if (messageResponse.status.code == 1) {
                    // 转换protobuf消息为数据类
                    val messages = messageResponse.msgList.map { protoMsg ->
                        ChatMessage(
                            msgId = protoMsg.msgId,
                            sender = MessageSender(
                                chatId = protoMsg.sender.chatId,
                                chatType = protoMsg.sender.chatType,
                                name = protoMsg.sender.name,
                                avatarUrl = protoMsg.sender.avatarUrl,
                                tagOld = protoMsg.sender.tagOldList,
                                tag = protoMsg.sender.tagList.map { tag ->
                                    MessageTag(
                                        id = tag.id,
                                        text = tag.text,
                                        color = tag.color
                                    )
                                }
                            ),
                            direction = protoMsg.direction,
                            contentType = protoMsg.contentType,
                            content = MessageContent(
                                text = protoMsg.content.text.takeIf { it.isNotEmpty() },
                                buttons = protoMsg.content.buttons.takeIf { it.isNotEmpty() },
                                imageUrl = protoMsg.content.imageUrl.takeIf { it.isNotEmpty() },
                                fileName = protoMsg.content.fileName.takeIf { it.isNotEmpty() },
                                fileUrl = protoMsg.content.fileUrl.takeIf { it.isNotEmpty() },
                                form = protoMsg.content.form.takeIf { it.isNotEmpty() },
                                quoteMsgText = protoMsg.content.quoteMsgText.takeIf { it.isNotEmpty() },
                                quoteImageUrl = protoMsg.content.quoteImageUrl.takeIf { it.isNotEmpty() },
                                quoteImageName = protoMsg.content.quoteImageName.takeIf { it.isNotEmpty() },
                                quoteVideoUrl = protoMsg.content.quoteVideoUrl.takeIf { it.isNotEmpty() },
                                quoteVideoTime = if (protoMsg.content.quoteVideoTime > 0) protoMsg.content.quoteVideoTime else null,
                                stickerUrl = protoMsg.content.stickerUrl.takeIf { it.isNotEmpty() },
                                postId = protoMsg.content.postId.takeIf { it.isNotEmpty() },
                                postTitle = protoMsg.content.postTitle.takeIf { it.isNotEmpty() },
                                postContent = protoMsg.content.postContent.takeIf { it.isNotEmpty() },
                                postContentType = protoMsg.content.postContentType.takeIf { it.isNotEmpty() },
                                expressionId = protoMsg.content.expressionId.takeIf { it.isNotEmpty() },
                                fileSize = if (protoMsg.content.fileSize > 0) protoMsg.content.fileSize else null,
                                videoUrl = protoMsg.content.videoUrl.takeIf { it.isNotEmpty() },
                                audioUrl = protoMsg.content.audioUrl.takeIf { it.isNotEmpty() },
                                audioTime = if (protoMsg.content.audioTime > 0) protoMsg.content.audioTime else null,
                                stickerItemId = if (protoMsg.content.stickerItemId > 0) protoMsg.content.stickerItemId else null,
                                stickerPackId = if (protoMsg.content.stickerPackId > 0) protoMsg.content.stickerPackId else null,
                                callText = protoMsg.content.callText.takeIf { it.isNotEmpty() },
                                callStatusText = protoMsg.content.callStatusText.takeIf { it.isNotEmpty() },
                                width = if (protoMsg.content.width > 0) protoMsg.content.width else null,
                                height = if (protoMsg.content.height > 0) protoMsg.content.height else null
                            ),
                            sendTime = protoMsg.sendTime,
                            cmd = if (protoMsg.hasCmd()) {
                                MessageCmd(
                                    name = protoMsg.cmd.name,
                                    type = protoMsg.cmd.type
                                )
                            } else null,
                            msgDeleteTime = if (protoMsg.msgDeleteTime > 0) protoMsg.msgDeleteTime else null,
                            quoteMsgId = protoMsg.quoteMsgId.takeIf { it.isNotEmpty() },
                            msgSeq = if (protoMsg.msgSeq > 0) protoMsg.msgSeq else null,
                            editTime = if (protoMsg.editTime > 0) protoMsg.editTime else null
                        )
                    }
                    Result.success(messages)
                } else {
                    Result.failure(Exception("获取消息失败: ${messageResponse.status.msg}"))
                }
            } else {
                Result.failure(Exception("网络请求失败: ${response.code()}"))
            }
        } catch (e: Exception) {
            e.printStackTrace()
            Result.failure(e)
        }
    }
    
    /**
     * 发送文本消息
     */
    suspend fun sendTextMessage(chatId: String, chatType: Int, text: String): Result<Boolean> {
        return try {
            val token = getToken() ?: return Result.failure(Exception("未登录"))
            
            // 生成消息ID
            val msgId = java.util.UUID.randomUUID().toString()
            
            // 构建protobuf请求
            val contentBuilder = com.yhchat.canary.proto.send_message_send.Content.newBuilder()
            contentBuilder.text = text

            val requestBuilder = com.yhchat.canary.proto.send_message_send.newBuilder()
            requestBuilder.msgId = msgId
            requestBuilder.chatId = chatId
            requestBuilder.chatType = chatType.toLong()
            requestBuilder.content = contentBuilder.build()
            requestBuilder.contentType = 1 // 文本消息

            val requestBytes = requestBuilder.build().toByteArray()
            val requestBody = requestBytes.toRequestBody(
                "application/x-protobuf".toMediaType()
            )

            val response = apiService.sendMessage(token, requestBody)

            if (response.isSuccessful) {
                val responseBytes = response.body()?.bytes() ?: return Result.failure(Exception("响应为空"))
                val sendResponse = com.yhchat.canary.proto.send_message.parseFrom(responseBytes)
                
                if (sendResponse.status.code == 1) {
                    Result.success(true)
                } else {
                    Result.failure(Exception("发送消息失败: ${sendResponse.status.msg}"))
                }
            } else {
                Result.failure(Exception("网络请求失败: ${response.code()}"))
            }
        } catch (e: Exception) {
            e.printStackTrace()
            Result.failure(e)
        }
    }
    
    /**
     * 让指定设备下线。
     *
     * 成功后该设备会从在线列表消失，但本地仍保留历史记录。
     */
    suspend fun offlineDevice(deviceId: String): Result<Boolean> {
        return try {
            val token = getToken() ?: return Result.failure(Exception("未登录"))
            if (deviceId.isBlank()) return Result.failure(Exception("设备ID为空"))

            val response = apiService.offlineDevice(
                token = token,
                request = com.yhchat.canary.data.model.DeviceOfflineRequest(deviceId = deviceId)
            )
            if (response.isSuccessful) {
                val body = response.body()
                if (body != null && body.code == 1) {
                    Result.success(true)
                } else {
                    Result.failure(Exception(body?.message ?: "下线失败"))
                }
            } else {
                Result.failure(Exception("网络请求失败: ${response.code()}"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * 获取在线设备列表
     */
    suspend fun getOnlineDevices(): Result<List<com.yhchat.canary.data.model.DeviceInfo>> {
        return try {
            val token = getToken() ?: return Result.failure(Exception("未登录"))
            val response = apiService.getOnlineDevices(token)
            
            if (response.isSuccessful) {
                val responseBody = response.body()
                if (responseBody != null) {
                    // 解析 Protobuf 数据
                    val bytes = responseBody.bytes()
                    val onlineDevicesResponse = OnlineDevicesResponse.parseFrom(bytes)
                    
                    // 检查响应状态
                    if (onlineDevicesResponse.status.code == 1) {
                        // 转换为数据模型
                        val devices = onlineDevicesResponse.devicesList.map { protoDevice ->
                            com.yhchat.canary.data.model.DeviceInfo(
                                userId = protoDevice.userId,
                                platform = protoDevice.platform,
                                deviceId = protoDevice.deviceId,
                                loginTimestamp = protoDevice.loginTimestamp
                            )
                        }
                        Result.success(devices)
                    } else {
                        Result.failure(Exception("API返回错误: ${onlineDevicesResponse.status.msg}"))
                    }
                } else {
                    Result.failure(Exception("响应体为空"))
                }
            } else {
                Result.failure(Exception("网络请求失败: ${response.code()}"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
