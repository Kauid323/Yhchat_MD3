package com.yhchat.canary.ui.components

import android.content.Context
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.snapshots.SnapshotStateMap
import com.yhchat.canary.service.FileDownloadService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 下载状态
 */
sealed class DownloadState {
    object Idle : DownloadState()
    data class Downloading(val progress: Int, val total: Int) : DownloadState()
    data class Completed(val filePath: String) : DownloadState()
    data class Error(val message: String) : DownloadState()
    object Cancelled : DownloadState()
}

/**
 * 下载管理器 - 管理文件下载状态和进度
 */
object DownloadManager {
    private val _downloadStates: SnapshotStateMap<String, DownloadState> = mutableStateMapOf()
    val downloadStates: SnapshotStateMap<String, DownloadState> = _downloadStates
    private val downloadIds = mutableMapOf<String, String>() // fileUrl -> downloadId
    
    /**
     * 开始下载文件
     */
    fun startDownload(
        context: Context,
        fileUrl: String,
        fileName: String,
        fileSize: Long,
        msgId: String? = null
    ) {
        // 如果已经在下载，不重复下载
        if (_downloadStates[fileUrl] is DownloadState.Downloading) {
            return
        }
        
        _downloadStates[fileUrl] = DownloadState.Downloading(0, 0)
        try {
            val downloadId = FileDownloadService.startDownload(
                context = context,
                fileUrl = fileUrl,
                fileName = fileName,
                fileSize = fileSize,
                msgId = msgId,
                autoOpen = false,
                progressCallback = object : FileDownloadService.Companion.DownloadProgressCallback {
                    override fun onProgress(downloadId: String, progress: Int, total: Int) {
                        _downloadStates[fileUrl] = DownloadState.Downloading(progress, total)
                    }

                    override fun onCompleted(downloadId: String, filePath: String) {
                        _downloadStates[fileUrl] = DownloadState.Completed(filePath)
                        downloadIds.remove(fileUrl)
                    }

                    override fun onError(downloadId: String, error: String) {
                        _downloadStates[fileUrl] = DownloadState.Error(error)
                        downloadIds.remove(fileUrl)
                    }

                    override fun onCancelled(downloadId: String) {
                        _downloadStates[fileUrl] = DownloadState.Cancelled
                        downloadIds.remove(fileUrl)
                    }
                }
            )
            downloadIds[fileUrl] = downloadId
        } catch (error: Exception) {
            downloadIds.remove(fileUrl)
            _downloadStates[fileUrl] = DownloadState.Error(error.message ?: "无法启动下载")
        }
    }

    /** Restore a completed download when the chat row is composed again or the app is reopened. */
    suspend fun restoreDownloadState(
        context: Context,
        fileUrl: String,
        fileName: String,
        fileSize: Long,
        msgId: String?
    ) {
        if (msgId.isNullOrBlank()) return
        val current = _downloadStates[fileUrl]
        if (current is DownloadState.Downloading || current is DownloadState.Completed) return

        val filePath = withContext(Dispatchers.IO) {
            FileDownloadService.findDownloadedFile(context.applicationContext, msgId, fileName, fileSize)
        } ?: return

        // A download may have started while the database/filesystem lookup was running.
        if (_downloadStates[fileUrl] !is DownloadState.Downloading) {
            _downloadStates[fileUrl] = DownloadState.Completed(filePath)
        }
    }

    /** Open a completed file, otherwise start a fresh download. */
    fun openOrDownload(
        context: Context,
        fileUrl: String,
        fileName: String,
        fileSize: Long,
        msgId: String?
    ) {
        when (val state = getDownloadState(fileUrl)) {
            is DownloadState.Completed -> FileDownloadService.openDownloadedFile(context, state.filePath)
            is DownloadState.Downloading -> Unit
            else -> startDownload(context, fileUrl, fileName, fileSize, msgId)
        }
    }
    
    /**
     * 取消下载
     */
    fun cancelDownload(context: Context, fileUrl: String) {
        val downloadId = downloadIds[fileUrl]
        if (downloadId != null) {
            FileDownloadService.cancelDownload(context, downloadId)
            _downloadStates[fileUrl] = DownloadState.Cancelled
            downloadIds.remove(fileUrl)
        }
    }
    
    /**
     * 获取下载状态
     */
    fun getDownloadState(fileUrl: String): DownloadState {
        return _downloadStates[fileUrl] ?: DownloadState.Idle
    }
    
    /**
     * 清除下载状态
     */
    fun clearDownloadState(fileUrl: String) {
        _downloadStates.remove(fileUrl)
        downloadIds.remove(fileUrl)
    }
}
