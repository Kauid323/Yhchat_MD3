package com.yhchat.canary.data.repository

import android.content.Context
import android.net.Uri
import android.util.Log
import com.yhchat.canary.data.api.ApiService
import com.yhchat.canary.data.model.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 贴纸仓库
 */
@Singleton
class StickerRepository @Inject constructor(
    private val apiService: ApiService,
    private val tokenRepository: TokenRepository
) {
    companion object {
        private const val TAG = "StickerRepository"
    }

    /**
     * 获取表情专用上传 token
     */
    suspend fun getQiniuStickerToken(): Result<String> = withContext(Dispatchers.IO) {
        return@withContext try {
            val token = tokenRepository.getTokenSync()
            if (token.isNullOrEmpty()) {
                return@withContext Result.failure(Exception("未登录"))
            }
            var response = apiService.getQiniuStickerToken(token)
            if (!response.isSuccessful || response.body()?.code != 1) {
                response = apiService.getQiniuExpressionToken(token)
            }
            if (!response.isSuccessful || response.body()?.code != 1) {
                response = apiService.getQiniuImageToken(token)
            }
            val body = response.body()
            if (response.isSuccessful && body != null && body.code == 1) {
                Result.success(body.data.token)
            } else {
                Result.failure(Exception("获取上传Token失败: ${response.code()}"))
            }
        } catch (e: Exception) {
            Log.e(TAG, "❌ 获取表情上传token异常", e)
            Result.failure(e)
        }
    }

    /**
     * 上传图片并添加表情到指定表情包
     */
    suspend fun uploadAndAddSticker(
        context: Context,
        imageUri: Uri,
        packId: Long,
        stickerName: String? = null
    ): Result<Boolean> = withContext(Dispatchers.IO) {
        return@withContext try {
            val token = tokenRepository.getTokenSync()
            if (token.isNullOrEmpty()) {
                return@withContext Result.failure(Exception("未登录"))
            }

            // 1. 获取表情上传 Token
            val tokenResult = getQiniuStickerToken()
            val uploadToken = tokenResult.getOrNull()
                ?: return@withContext Result.failure(tokenResult.exceptionOrNull() ?: Exception("获取上传凭证失败"))

            // 2. 读取文件并计算 MD5
            val contentResolver = context.contentResolver
            val mimeType = contentResolver.getType(imageUri) ?: "image/png"
            val extension = when {
                mimeType.contains("webp") -> "webp"
                mimeType.contains("gif") -> "gif"
                mimeType.contains("jpeg") || mimeType.contains("jpg") -> "jpg"
                mimeType.contains("bmp") -> "bmp"
                else -> "png"
            }

            val tempFile = File(context.cacheDir, "sticker_upload_${System.currentTimeMillis()}.$extension")
            val md5 = contentResolver.openInputStream(imageUri)?.use { input ->
                val md = MessageDigest.getInstance("MD5")
                FileOutputStream(tempFile).use { output ->
                    val buffer = ByteArray(8192)
                    var bytesRead: Int
                    while (input.read(buffer).also { bytesRead = it } != -1) {
                        output.write(buffer, 0, bytesRead)
                        md.update(buffer, 0, bytesRead)
                    }
                }
                md.digest().joinToString("") { "%02x".format(it) }
            } ?: return@withContext Result.failure(Exception("读取图片文件失败"))

            val fileKey = "sticker/$md5.$extension"

            // 3. 上传到七牛云
            val ak = uploadToken.split(":")[0]
            val queryUrl = "https://api.qiniu.com/v4/query?ak=$ak&bucket=chat68"
            val client = OkHttpClient.Builder()
                .connectTimeout(45, TimeUnit.SECONDS)
                .readTimeout(45, TimeUnit.SECONDS)
                .writeTimeout(45, TimeUnit.SECONDS)
                .build()

            val uploadHost = try {
                val queryReq = Request.Builder().url(queryUrl).get().build()
                client.newCall(queryReq).execute().use { queryResp ->
                    if (queryResp.isSuccessful) {
                        val queryJson = JSONObject(queryResp.body.string())
                        queryJson.getJSONArray("hosts").getJSONObject(0).getJSONObject("up").getJSONArray("domains").getString(0)
                    } else "upload-z2.qiniup.com"
                }
            } catch (e: Exception) {
                "upload-z2.qiniup.com"
            }

            val requestBody = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("token", uploadToken)
                .addFormDataPart("key", fileKey)
                .addFormDataPart("file", "$md5.$extension", tempFile.asRequestBody(mimeType.toMediaTypeOrNull()))
                .build()

            val uploadReq = Request.Builder()
                .url("https://$uploadHost/")
                .post(requestBody)
                .build()

            val uploadSuccess = client.newCall(uploadReq).execute().use { resp ->
                resp.isSuccessful
            }
            tempFile.delete()

            if (!uploadSuccess) {
                return@withContext Result.failure(Exception("七牛云上传图片失败"))
            }

            // 4. 调用 POST /v1/sticker/add-sticker 添加到表情包
            val nameToUse = stickerName?.takeIf { it.isNotBlank() } ?: (System.currentTimeMillis() / 1000).toString()
            val addReq = AddStickerRequest(
                name = nameToUse,
                url = fileKey,
                stickerPackId = packId
            )
            val addResp = apiService.addSticker(token, addReq)
            if (addResp.isSuccessful && addResp.body()?.code == 1) {
                Result.success(true)
            } else {
                val errorMsg = addResp.body()?.message ?: "添加表情至表情包失败: ${addResp.code()}"
                Log.e(TAG, errorMsg)
                Result.failure(Exception(errorMsg))
            }
        } catch (e: Exception) {
            Log.e(TAG, "❌ 上传并添加表情异常", e)
            Result.failure(e)
        }
    }
}
