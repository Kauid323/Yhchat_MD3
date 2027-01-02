package com.yhchat.canary.ui.live

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Writes WebView MediaRecorder chunks to app-private files and publishes the
 * finished recording to the system gallery on Android 10+. No WebRTC library
 * is involved; the page provides WebM/VP8+Opus bytes.
 */
internal class LiveRecordingStore(
    private val context: Context,
    private val notifier: (String) -> Unit
) {
    private data class Session(
        val id: String,
        val label: String,
        val file: File,
        val output: FileOutputStream
    )

    private val lock = Any()
    private val writeExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "yh-live-record").apply { isDaemon = true }
    }
    private val finalizeExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "yh-live-record-publish").apply { isDaemon = true }
    }
    private val sessions = ConcurrentHashMap<String, Session>()
    private val closed = AtomicBoolean(false)

    private fun enqueue(task: () -> Unit) {
        synchronized(lock) {
            if (closed.get()) return
            writeExecutor.execute {
                runCatching(task).onFailure { error ->
                    emit(JSONObject().put("state", "error").put("message", error.message ?: "录制写入失败"))
                }
            }
        }
    }

    fun start(id: String, label: String) {
        if (!validId(id)) return
        enqueue {
            if (sessions.containsKey(id)) return@enqueue
            val directory = File(context.cacheDir, "live-recordings")
            if (!directory.exists() && !directory.mkdirs()) {
                throw IllegalStateException("无法创建录制缓存目录")
            }
            val file = File(directory, "$id.part")
            if (file.exists()) file.delete()
            val output = FileOutputStream(file)
            sessions[id] = Session(id, label.trim().ifBlank { "直播录制" }, file, output)
            emit(JSONObject().put("id", id).put("state", "started"))
        }
    }

    fun append(id: String, base64: String) {
        if (!validId(id)) return
        if (base64.length > 12 * 1024 * 1024) {
            emit(JSONObject().put("id", id).put("state", "error").put("message", "录制数据块过大"))
            return
        }
        enqueue {
            val session = sessions[id] ?: return@enqueue
            val bytes = try {
                Base64.decode(base64, Base64.DEFAULT)
            } catch (_: IllegalArgumentException) {
                throw IllegalStateException("录制数据损坏")
            }
            session.output.write(bytes)
        }
    }

    fun stop(id: String) {
        if (!validId(id)) return
        enqueue {
            val session = sessions.remove(id) ?: return@enqueue
            runCatching { session.output.flush() }
            runCatching { session.output.close() }
            if (closed.get()) {
                // Activity is going away, but still try to publish what was captured.
                publish(session)
            } else {
                finalizeExecutor.execute { publish(session) }
            }
        }
    }

    private fun publish(session: Session) {
        if (!session.file.exists() || session.file.length() < 128) {
            session.file.delete()
            emit(JSONObject().put("id", session.id).put("state", "error").put("message", "录制内容为空"))
            return
        }
        val displayName = sanitizeLabel(session.label) + "_" +
            SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date()) + ".webm"
        val relativeDir = "${Environment.DIRECTORY_MOVIES}/Yhchat直播"
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Video.Media.DISPLAY_NAME, displayName)
                    put(MediaStore.Video.Media.MIME_TYPE, "video/webm")
                    put(MediaStore.Video.Media.RELATIVE_PATH, relativeDir)
                    put(MediaStore.Video.Media.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                    ?: throw IllegalStateException("无法创建相册文件")
                var success = false
                try {
                    resolver.openOutputStream(uri)?.use { output ->
                        FileInputStream(session.file).use { input -> input.copyTo(output) }
                    } ?: throw IllegalStateException("无法写入相册文件")
                    val done = ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }
                    resolver.update(uri, done, null, null)
                    success = true
                    val fullPath = "/storage/emulated/0/$relativeDir/$displayName"
                    emit(
                        JSONObject().put("id", session.id).put("state", "saved")
                            .put("message", "已保存到相册：$fullPath")
                            .put("name", displayName).put("uri", uri.toString()).put("path", fullPath)
                    )
                } finally {
                    if (!success) runCatching { resolver.delete(uri, null, null) }
                }
            } else {

                val directory = context.getExternalFilesDir(Environment.DIRECTORY_MOVIES)
                    ?: File(context.filesDir, "recordings")
                if (!directory.exists()) directory.mkdirs()
                val target = File(directory, displayName)
                FileInputStream(session.file).use { input ->
                    FileOutputStream(target).use { output -> input.copyTo(output) }
                }
                emit(
                    JSONObject().put("id", session.id).put("state", "saved")
                        .put("message", "已保存到应用目录：${target.absolutePath}")
                        .put("name", displayName).put("path", target.absolutePath)
                )
            }
        } catch (error: Throwable) {
            emit(
                JSONObject().put("id", session.id).put("state", "error")
                    .put("message", "保存录制失败：${error.message ?: error.javaClass.simpleName}")
            )
        } finally {
            runCatching { session.file.delete() }
        }
    }

    private fun emit(payload: JSONObject) {
        runCatching { notifier(payload.toString()) }
    }

    private fun validId(id: String): Boolean {
        return id.length in 1..80 && id.all { it.isLetterOrDigit() || it == '_' || it == '-' }
    }

    private fun sanitizeLabel(label: String): String {
        val cleaned = label.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_").trim().take(48)
        return cleaned.ifBlank { "直播录制" } + "_" + System.currentTimeMillis().toString().takeLast(4)
    }

    /**
     * Called when the room Activity is destroyed. It closes active sessions and
     * lets already written data finish publishing in the background.
     */
    fun shutdownAndFinalizeAll() {
        if (!closed.compareAndSet(false, true)) return
        synchronized(lock) {
            val copy = sessions.values.toList()
            sessions.clear()
            writeExecutor.execute {
                copy.forEach { session ->
                    runCatching { session.output.flush() }
                    runCatching { session.output.close() }
                    runCatching {
                        finalizeExecutor.execute { publish(session) }
                    }
                }
                finalizeExecutor.shutdown()
            }
            writeExecutor.shutdown()
        }
    }
}
