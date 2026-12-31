package com.yhchat.canary.ui.components

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yhchat.canary.data.endpoint.msg.SendMessage
import com.yhchat.canary.data.model.SendMessagePayload
import com.yhchat.canary.data.sync.UploadSync
import com.yhchat.canary.utils.AudioUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File

/**
 * 语音消息 ViewModel
 */
class VoiceMessageViewModel(
    private val uploads: UploadSync,
    private val sendMessage: SendMessage
) : ViewModel() {

    private val tag = "VoiceMessageVM"
    
    private val _voiceState = MutableStateFlow(VoiceState())
    val voiceState: StateFlow<VoiceState> = _voiceState.asStateFlow()
    
    data class VoiceState(
        val isRecording: Boolean = false,
        val isUploading: Boolean = false,
        val recordingTime: Long = 0L,
        val error: String? = null,
        val isProcessing: Boolean = false
    )
    
    private var recordingFile: File? = null
    
    /**
     * 开始录音
     */
    fun startRecording(context: Context) {
        viewModelScope.launch {
            try {
                _voiceState.value = _voiceState.value.copy(isRecording = true, recordingTime = System.currentTimeMillis())
                recordingFile = AudioUtils.startRecording(context)
                if (recordingFile == null) {
                    _voiceState.value = _voiceState.value.copy(
                        isRecording = false,
                        error = "录音失败，请检查麦克风权限"
                    )
                }
            } catch (e: Exception) {
                _voiceState.value = _voiceState.value.copy(
                    isRecording = false,
                    error = "录音失败: ${e.message}"
                )
            }
        }
    }
    
    /**
     * 停止录音并上传
     */
    fun stopRecordingAndUpload(
        context: Context,
        chatId: String,
        chatType: Long,
        onSuccess: (String, String, Long, Long) -> Unit
    ) {
        viewModelScope.launch {
            try {
                _voiceState.value = _voiceState.value.copy(isRecording = false, isProcessing = true)
                
                val file = AudioUtils.stopRecording()
                if (file == null || !file.exists()) {
                    _voiceState.value = _voiceState.value.copy(
                        isProcessing = false,
                        error = "录音文件保存失败"
                    )
                    return@launch
                }
                
                // 检查录音时长
                val duration = AudioUtils.getAudioDuration(file)
                if (duration < 1) {
                    _voiceState.value = _voiceState.value.copy(
                        isProcessing = false,
                        error = "录音时间太短"
                    )
                    file.delete()
                    return@launch
                }
                
                // 重命名文件为 MD5
                val renamedFile = AudioUtils.renameFileWithMD5(file)
                if (renamedFile == null) {
                    _voiceState.value = _voiceState.value.copy(
                        isProcessing = false,
                        error = "文件处理失败"
                    )
                    file.delete()
                    return@launch
                }

                
                // 上传并发送
                uploadAndSendVoice(renamedFile, chatId, chatType, duration, onSuccess)
                
            } catch (e: Exception) {
                Log.e(tag, "stopRecordingAndUpload failed", e)
                _voiceState.value = _voiceState.value.copy(
                    isProcessing = false,
                    error = "处理录音失败: ${e.message}"
                )
            }
        }
    }
    
    /**
     * 取消录音
     */
    fun cancelRecording() {
        viewModelScope.launch {
            AudioUtils.cancelRecording()
            _voiceState.value = _voiceState.value.copy(isRecording = false, isProcessing = false)
        }
    }
    
    /**
     * 停止录音但不上传，返回录音文件
     * 用于语音转文字功能
     */
    fun stopRecordingOnly(context: Context, onResult: (File?) -> Unit) {
        viewModelScope.launch {
            try {
                _voiceState.value = _voiceState.value.copy(isRecording = false, isProcessing = true)
                
                val file = AudioUtils.stopRecording()
                if (file == null || !file.exists()) {
                    _voiceState.value = _voiceState.value.copy(isProcessing = false)
                    onResult(null)
                    return@launch
                }
                
                // 检查录音时长
                val duration = AudioUtils.getAudioDuration(file)
                if (duration < 1) {
                    _voiceState.value = _voiceState.value.copy(isProcessing = false)
                    file.delete()
                    onResult(null)
                    return@launch
                }
                
                _voiceState.value = _voiceState.value.copy(isProcessing = false)
                onResult(file)
                
            } catch (e: Exception) {
                Log.e(tag, "stopRecordingOnly failed", e)
                _voiceState.value = _voiceState.value.copy(isProcessing = false)
                onResult(null)
            }
        }
    }
    
    /**
     * 上传已有的语音文件
     * 用于语音转文字后直接发送
     */
    fun uploadVoiceFile(
        context: Context,
        file: File,
        chatId: String,
        chatType: Long,
        onSuccess: (String, String, Long, Long) -> Unit
    ) {
        viewModelScope.launch {
            try {
                _voiceState.value = _voiceState.value.copy(isProcessing = true)
                
                val duration = AudioUtils.getAudioDuration(file)
                
                // 重命名文件为 MD5
                val renamedFile = AudioUtils.renameFileWithMD5(file)
                if (renamedFile == null) {
                    _voiceState.value = _voiceState.value.copy(
                        isProcessing = false,
                        error = "文件处理失败"
                    )
                    file.delete()
                    return@launch
                }
                
                
                // 上传并发送
                uploadAndSendVoice(renamedFile, chatId, chatType, duration, onSuccess)
                
            } catch (e: Exception) {
                Log.e(tag, "uploadVoiceFile failed", e)
                _voiceState.value = _voiceState.value.copy(
                    isProcessing = false,
                    error = "上传语音失败: ${e.message}"
                )
            }
        }
    }
    
    /**
     * 从存储选择音频文件
     */
    fun selectAudioFromStorage(
        context: Context,
        uri: Uri,
        chatId: String,
        chatType: Long,
        onSuccess: (String, String, Long, Long) -> Unit
    ) {
        viewModelScope.launch {
            try {
                _voiceState.value = _voiceState.value.copy(isProcessing = true)
                
                val file = AudioUtils.copyAndRenameFile(context, uri)
                if (file == null) {
                    _voiceState.value = _voiceState.value.copy(
                        isProcessing = false,
                        error = "文件处理失败"
                    )
                    return@launch
                }
                
                val duration = AudioUtils.getAudioDuration(file)
                if (duration < 1) {
                    _voiceState.value = _voiceState.value.copy(
                        isProcessing = false,
                        error = "音频文件无效"
                    )
                    file.delete()
                    return@launch
                }
                
                // 上传并发送
                uploadAndSendVoice(file, chatId, chatType, duration, onSuccess)
                
            } catch (e: Exception) {
                Log.e(tag, "selectAudioFromStorage failed", e)
                _voiceState.value = _voiceState.value.copy(
                    isProcessing = false,
                    error = "处理音频文件失败: ${e.message}"
                )
            }
        }
    }
    
    /**
     * 上传音频并发送语音消息
     */
    private suspend fun uploadAndSendVoice(
        file: File,
        chatId: String,
        chatType: Long,
        duration: Long,
        onSuccess: (String, String, Long, Long) -> Unit
    ) {
        try {
            _voiceState.value = _voiceState.value.copy(isUploading = true)
            
            val uploadResponse = uploads.audio { qiniuToken ->
                val accessKey = qiniuToken.substringBefore(':').takeIf { it.isNotEmpty() }
                    ?: error("上传凭证格式错误")
                val uploadDomain = AudioUtils.getQiniuUploadDomain(accessKey)
                    ?: error("获取上传域名失败")
                AudioUtils.uploadAudioToQiniu(file, qiniuToken, uploadDomain)
                    ?: error("文件上传失败")
            }.getOrThrow()

            sendVoiceMessage(
                chatId = chatId,
                chatType = chatType,
                fileKey = uploadResponse.key,
                fileHash = uploadResponse.hash,
                fileSize = uploadResponse.fsize,
                duration = duration,
                fileExtension = file.extension,
                onSuccess = onSuccess
            )
            
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            Log.e(tag, "uploadAndSendVoice failed", e)
            _voiceState.value = _voiceState.value.copy(
                isUploading = false,
                isProcessing = false,
                error = "上传失败: ${e.message}"
            )
        } finally {
            file.delete()
        }
    }
    
    /**
     * 发送语音消息 (按用户指定 proto 结构)
     */
    private suspend fun sendVoiceMessage(
        chatId: String,
        chatType: Long,
        fileKey: String,
        fileHash: String,
        fileSize: Long,
        duration: Long,
        fileExtension: String,
        onSuccess: (String, String, Long, Long) -> Unit
    ) {
        try {
            val result = sendMessage(
                chatId = chatId,
                chatType = chatType.toInt(),
                payload = SendMessagePayload(
                    contentType = 11,
                    audioKey = fileKey,
                    audioTime = duration,
                    fileSize = fileSize,
                    media = com.yhchat.canary.data.model.SendMessageMedia(
                        fileKey = fileKey,
                        fileType = "video/mp4",
                        fileHash = fileHash,
                        fileSize = fileSize,
                        fileSuffix = fileExtension.lowercase(java.util.Locale.getDefault())
                    )
                )
            )
            result.fold(
                onSuccess = {
                    _voiceState.value = _voiceState.value.copy(isUploading = false, isProcessing = false)
                    onSuccess(fileKey, fileHash, fileSize, duration)
                },
                onFailure = { error ->
                    _voiceState.value = _voiceState.value.copy(
                        isUploading = false, isProcessing = false,
                        error = error.message ?: "发送失败"
                    )
                }
            )
            
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            Log.e(tag, "sendVoiceMessage fatal error", e)
            _voiceState.value = _voiceState.value.copy(isUploading = false, isProcessing = false, error = "发送错误: ${e.message}")
        }
    }

    fun clearError() {
        _voiceState.value = _voiceState.value.copy(error = null)
    }
}
