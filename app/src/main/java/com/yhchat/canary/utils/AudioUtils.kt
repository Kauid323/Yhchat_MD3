package com.yhchat.canary.utils

import android.content.Context
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest

/**
 * 音频处理工具类
 */
object AudioUtils {
    
    private const val TAG = "AudioUtils"
    
    private var mediaRecorder: MediaRecorder? = null
    private var recordingFile: File? = null
    
    /**
     * 开始录音
     */
    @Suppress("DEPRECATION")
    suspend fun startRecording(context: Context): File? = withContext(Dispatchers.IO) {
        runCatching {
            val audioDir = File(context.getExternalFilesDir(Environment.DIRECTORY_MUSIC), "voice")
            if (!audioDir.exists()) {
                audioDir.mkdirs()
            }
            
            val fileName = "voice_${System.currentTimeMillis()}.m4a"
            recordingFile = File(audioDir, fileName)
            
            mediaRecorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                MediaRecorder()
            }.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setOutputFile(recordingFile!!.absolutePath)
                prepare()
                start()
            }
            
            recordingFile
        }.onFailure { e ->
            Log.e(TAG, "开始录音失败", e)
        }.getOrNull()
    }
    
    /**
     * 停止录音
     */
    suspend fun stopRecording(): File? = withContext(Dispatchers.IO) {
        runCatching {
            mediaRecorder?.apply {
                stop()
                release()
            }
            mediaRecorder = null
            recordingFile
        }.onFailure { e ->
            Log.e(TAG, "停止录音失败", e)
        }.getOrElse { recordingFile }
    }
    
    /**
     * 取消录音
     */
    suspend fun cancelRecording() = withContext(Dispatchers.IO) {
        runCatching {
            mediaRecorder?.apply {
                stop()
                release()
            }
            mediaRecorder = null
            recordingFile?.delete()
            recordingFile = null
        }.onFailure { e ->
            Log.e(TAG, "取消录音失败", e)
        }
    }

    /** Called by both audio selection paths on IO. The caller owns the target's lifetime. */
    internal suspend fun copyAudio(context: Context, uri: Uri, target: File) {
        val coroutine = currentCoroutineContext()
        coroutine.ensureActive()
        checkNotNull(context.contentResolver.openInputStream(uri)) { "无法读取音频文件" }.use { input ->
            target.outputStream().use { output ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    coroutine.ensureActive()
                    val count = input.read(buffer)
                    if (count < 0) break
                    output.write(buffer, 0, count)
                }
            }
        }
        coroutine.ensureActive()
        check(target.length() > 0) { "音频文件为空" }
    }

    private suspend fun md5(file: File): String {
        val coroutine = currentCoroutineContext()
        val md = MessageDigest.getInstance("MD5")
        FileInputStream(file).use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                coroutine.ensureActive()
                val length = input.read(buffer)
                if (length < 0) break
                md.update(buffer, 0, length)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    /** Preserve the audio key convention for voice recordings and synthesized speech. */
    suspend fun renameFileWithMD5(file: File): File? = withContext(Dispatchers.IO) {
        try {
            val newFile = File(file.parent, "${md5(file)}.${file.extension}")
            ensureActive()
            synchronized(AudioUtils) {
                when {
                    file == newFile -> file
                    newFile.exists() -> file // Another upload may still own the same audio.
                    file.renameTo(newFile) -> newFile
                    else -> null
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }

    suspend fun copyAndRenameFile(context: Context, uri: Uri): File? = withContext(Dispatchers.IO) {
        try {
            val extension = when (context.contentResolver.getType(uri)) {
                "audio/mpeg" -> "mp3"
                "audio/mp4", "audio/m4a" -> "m4a"
                "audio/wav" -> "wav"
                "audio/flac" -> "flac"
                else -> "m4a"
            }
            val tempFile = File.createTempFile("temp_audio_", ".$extension", context.cacheDir)
            var renamed: File? = null
            try {
                copyAudio(context, uri, tempFile)
                renamed = renameFileWithMD5(tempFile)
                renamed
            } finally {
                if (renamed == null) tempFile.delete()
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }

    /** 获取音频文件时长（秒）。 */
    suspend fun getAudioDuration(file: File): Long = withContext(Dispatchers.IO) {
        try {
            val retriever = android.media.MediaMetadataRetriever()
            try {
                retriever.setDataSource(file.absolutePath)
                val duration = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)
                (duration?.toLongOrNull() ?: 0L) / 1000
            } finally {
                retriever.release()
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            0L
        }
    }
}
