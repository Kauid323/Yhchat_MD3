package com.yhchat.canary.ui.live

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.SurfaceTexture
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.media.MediaRecorder
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.Surface
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import org.json.JSONObject
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.PipedInputStream
import java.io.PipedOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean

/** Options are supplied by the room page and validated again by the native service. */
internal data class ScreenCaptureOptions(
    val width: Int = 1280,
    val height: Int = 720,
    val fps: Int = 30,
    val bitrate: Int = 4_000_000,
    val audioMode: String = "none"
) {
    companion object {
        fun parse(raw: String?): ScreenCaptureOptions {
            val json = runCatching { JSONObject(raw.orEmpty()) }.getOrNull()
                ?: JSONObject()
            fun number(key: String, fallback: Int): Int =
                runCatching { json.optInt(key, fallback) }.getOrDefault(fallback)
            val width = number("width", 1280).coerceIn(320, 7680).let { it - (it % 2) }
            val height = number("height", 720).coerceIn(240, 4320).let { it - (it % 2) }
            val fps = number("fps", 30).coerceIn(1, 120)
            val bitrate = number("mbps", 0).let { mbps ->
                if (mbps > 0) mbps.coerceIn(1, 100) * 1_000_000
                else automaticBitrate(width, height, fps)
            }
            val mode = json.optString("audioMode", "none")
                .let { if (it == "system" || it == "mic" || it == "mix") it else "none" }
            return ScreenCaptureOptions(width, height, fps, bitrate, mode)
        }

        private fun automaticBitrate(width: Int, height: Int, fps: Int): Int {
            val pixels = width.toDouble() * height
            val estimated = 6.0 * pixels / (1920.0 * 1080.0) * maxOf(1.0, fps / 30.0)
            return (estimated.coerceIn(3.0, 35.0) * 1_000_000).toInt()
        }
    }
}

internal class LiveScreenPipe(bufferSize: Int) {
    private val input = PipedInputStream(bufferSize)
    private val output = PipedOutputStream(input)
    private var claimed = false

    @Synchronized
    fun claim(): InputStream? {
        if (claimed) return null
        claimed = true
        return input
    }

    fun write(header: ByteArray, payload: ByteArray, offset: Int, length: Int) {
        synchronized(output) {
            output.write(header)
            output.write(payload, offset, length)
            output.flush()
        }
    }

    fun writePcm(bytes: ByteArray, offset: Int, length: Int) {
        val header = ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putInt(length).array()
        synchronized(output) { output.write(header); output.write(bytes, offset, length); output.flush() }
    }

    @Synchronized
    fun close() {
        runCatching { output.close() }
        runCatching { input.close() }
    }
}

/**
 * Process-local hand-off between the foreground capture service and the WebView request
 * interceptor. The media never leaves the process through a network socket.
 */
internal object LiveScreenCaptureBus {
    private const val VIDEO_BUFFER = 8 * 1024 * 1024
    private const val AUDIO_BUFFER = 1024 * 1024

    private val lock = Any()
    @Volatile private var videoPipe: LiveScreenPipe? = null
    @Volatile private var audioPipe: LiveScreenPipe? = null
    @Volatile var listener: ((String) -> Unit)? = null

    fun hasPipes(): Boolean = synchronized(lock) { videoPipe != null && audioPipe != null }

    fun resetPipes() {
        synchronized(lock) {
            videoPipe?.close()
            audioPipe?.close()
            videoPipe = LiveScreenPipe(VIDEO_BUFFER)
            audioPipe = LiveScreenPipe(AUDIO_BUFFER)
        }
    }

    fun claimVideo(): InputStream? = synchronized(lock) { videoPipe?.claim() }
    fun claimAudio(): InputStream? = synchronized(lock) { audioPipe?.claim() }

    fun videoPipe(): LiveScreenPipe? = videoPipe
    fun audioPipe(): LiveScreenPipe? = audioPipe

    fun closePipes() {
        synchronized(lock) {
            videoPipe?.close()
            audioPipe?.close()
            videoPipe = null
            audioPipe = null
        }
    }

    fun emit(state: String, message: String = "", width: Int = 0, height: Int = 0,
             fps: Int = 0, audioMode: String = "none") {
        val payload = JSONObject()
            .put("state", state)
            .put("message", message)
            .put("width", width)
            .put("height", height)
            .put("fps", fps)
            .put("audioMode", audioMode)
            .toString()
        val current = listener ?: return
        Handler(Looper.getMainLooper()).post { current(payload) }
    }
}

class LiveScreenCaptureService : Service() {

    companion object {
        const val ACTION_START = "com.yhchat.canary.live.action.START_SCREEN_CAPTURE"
        const val ACTION_STOP = "com.yhchat.canary.live.action.STOP_SCREEN_CAPTURE"
        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_RESULT_DATA = "result_data"
        const val EXTRA_OPTIONS = "options"

        private const val CHANNEL_ID = "live_screen_capture"
        private const val NOTIFICATION_ID = 7311
        private const val SAMPLE_RATE = 48_000
        private const val AUDIO_CHUNK_SAMPLES = 960 // 20 ms stereo at 48 kHz

        internal fun start(context: Context, resultCode: Int, data: Intent, options: ScreenCaptureOptions) {
            val intent = Intent(context, LiveScreenCaptureService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_RESULT_CODE, resultCode)
                putExtra(EXTRA_RESULT_DATA, data)
                putExtra(
                    EXTRA_OPTIONS,
                    JSONObject()
                        .put("width", options.width)
                        .put("height", options.height)
                        .put("fps", options.fps)
                        .put("bitrate", options.bitrate)
                        .put("audioMode", options.audioMode)
                        .toString()
                )
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, LiveScreenCaptureService::class.java))
        }
    }

    private val running = AtomicBoolean(false)
    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var encoder: MediaCodec? = null
    private var encoderThread: Thread? = null
    private var audioThread: Thread? = null
    private val records = mutableListOf<AudioRecord>()

    override fun onCreate() {
        super.onCreate()
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                startForegroundCapture()
                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, 0)
                val data = intent.getParcelableExtra<Intent>(EXTRA_RESULT_DATA)
                val options = parseOptions(intent.getStringExtra(EXTRA_OPTIONS))
                if (data == null) {
                    LiveScreenCaptureBus.emit("error", "缺少屏幕捕捉授权数据")
                    stopSelf()
                    return START_NOT_STICKY
                }
                startCapture(resultCode, data, options)
            }
            ACTION_STOP -> {
                stopCapture()
                stopSelf()
            }
            else -> stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun parseOptions(raw: String?): ScreenCaptureOptions {
        if (raw.isNullOrBlank()) return ScreenCaptureOptions()
        return runCatching {
            val json = JSONObject(raw)
            ScreenCaptureOptions(
                width = json.optInt("width", 1280).coerceIn(320, 7680).let { it - it % 2 },
                height = json.optInt("height", 720).coerceIn(240, 4320).let { it - it % 2 },
                fps = json.optInt("fps", 30).coerceIn(1, 120),
                bitrate = json.optInt("bitrate", 4_000_000).coerceIn(200_000, 100_000_000),
                audioMode = json.optString("audioMode", "none").let {
                    if (it == "system" || it == "mic" || it == "mix") it else "none"
                }
            )
        }.getOrElse { ScreenCaptureOptions() }
    }

    private fun startForegroundCapture() {
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "直播屏幕共享",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "屏幕共享和系统音频采集运行中"
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        val openActivity = Intent(this, LiveRoomActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            0,
            openActivity,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = Intent(this, LiveScreenCaptureService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPending = PendingIntent.getService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_camera)
            .setContentTitle("正在共享屏幕")
            .setContentText("直播房间正在采集屏幕画面")
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(openPending)
            .addAction(0, "停止共享", stopPending)
            .build()
    }

    private fun startCapture(resultCode: Int, data: Intent, options: ScreenCaptureOptions) {
        if (running.get()) stopCapture()
        if (!LiveScreenCaptureBus.hasPipes()) LiveScreenCaptureBus.resetPipes()
        running.set(true)
        if (options.audioMode != "none" &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            running.set(false)
            LiveScreenCaptureBus.emit("error", "没有录音权限，无法携带共享音频", options.width, options.height, options.fps, options.audioMode)
            stopSelf()
            return
        }
        val manager = getSystemService(MediaProjectionManager::class.java)
        val mediaProjection = try {
            manager.getMediaProjection(resultCode, data)
        } catch (error: Throwable) {
            null
        }
        if (mediaProjection == null) {
            running.set(false)
            LiveScreenCaptureBus.emit("error", "无法取得屏幕捕捉授权")
            stopSelf()
            return
        }
        projection = mediaProjection
        mediaProjection.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() {
                if (running.get()) {
                    stopCapture()
                    stopSelf()
                }
            }
        }, Handler(Looper.getMainLooper()))

        try {
            liveVideoPipe = LiveScreenCaptureBus.videoPipe()
            liveAudioPipe = LiveScreenCaptureBus.audioPipe()
            val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, options.width, options.height).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE, options.bitrate)
                setInteger(MediaFormat.KEY_FRAME_RATE, options.fps)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
                setInteger(MediaFormat.KEY_BITRATE_MODE, MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR)
            }
            val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            val inputSurface = codec.createInputSurface()
            codec.start()
            encoder = codec
            val outSurface = inputSurface
            val metrics = resources.displayMetrics
            val virtual = mediaProjection.createVirtualDisplay(
                "YhchatLiveScreen",
                options.width,
                options.height,
                metrics.densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                outSurface,
                null,
                Handler(Looper.getMainLooper())
            )
            virtualDisplay = virtual
            encoderThread = Thread({ encodeLoop(codec) }, "yh-screen-video").also { it.start() }
            if (options.audioMode != "none") {
                audioThread = Thread({ audioLoop(mediaProjection, options.audioMode) }, "yh-screen-audio").also {
                    it.start()
                }
            }
            LiveScreenCaptureBus.emit("started", "", options.width, options.height, options.fps, options.audioMode)
        } catch (error: Throwable) {
            LiveScreenCaptureBus.emit("error", "屏幕编码启动失败：${error.message ?: error.javaClass.simpleName}")
            stopCapture()
            stopSelf()
        }
    }

    private fun encodeLoop(codec: MediaCodec) {
        val info = MediaCodec.BufferInfo()
        val pipe = liveVideoPipe
        try {
            while (running.get()) {
                val index = try {
                    codec.dequeueOutputBuffer(info, 20_000)
                } catch (_: IllegalStateException) {
                    break
                }
                if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    writeCodecConfig(codec, pipe)
                    continue
                }
                if (index < 0) continue
                val buffer = codec.getOutputBuffer(index)
                if (buffer != null && info.size > 0) {
                    val bytes = ByteArray(info.size)
                    buffer.position(info.offset)
                    buffer.limit(info.offset + info.size)
                    buffer.get(bytes)
                    val header = ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putInt(bytes.size).array()
                    pipe?.write(header, bytes, 0, bytes.size)
                }
                val end = (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                codec.releaseOutputBuffer(index, false)
                if (end) break
            }
        } catch (_: IOException) {
            // The WebView went away or sharing was stopped. The capture is torn down by the owner.
        } catch (_: IllegalStateException) {
            // Codec was stopped concurrently.
        }
    }

    private fun writeCodecConfig(codec: MediaCodec, pipe: LiveScreenPipe?) {
        if (pipe == null) return
        val format = codec.outputFormat
        val parts = listOfNotNull("csd-0", "csd-1").mapNotNull { key ->
            format.getByteBuffer(key)?.let { csd ->
                val copy = csd.duplicate()
                val bytes = ByteArray(copy.remaining())
                copy.get(bytes)
                bytes
            }
        }
        if (parts.isEmpty()) return
        val bytes = parts.reduce { acc, next -> acc + next }
        val header = ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putInt(bytes.size).array()
        pipe.write(header, bytes, 0, bytes.size)
    }

    private fun audioLoop(mediaProjection: MediaProjection, mode: String) {
        val pipe = liveAudioPipe ?: return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
            (mode == "system" || mode == "mix")
        ) {
            LiveScreenCaptureBus.emit("error", "系统音频共享需要 Android 10 及以上版本")
            return
        }
        val minBuffer = AudioRecord.getMinBufferSize(
            SAMPLE_RATE, AudioFormat.CHANNEL_IN_STEREO, AudioFormat.ENCODING_PCM_16BIT
        )
        val recordBuffer = maxOf(minBuffer * 2, AUDIO_CHUNK_SAMPLES * 2 * 2 * 4)
        val format = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(SAMPLE_RATE)
            .setChannelMask(AudioFormat.CHANNEL_IN_STEREO)
            .build()
        val created = mutableListOf<AudioRecord>()
        try {
            if (mode == "system" || mode == "mix") {
                val capture = AudioPlaybackCaptureConfiguration.Builder(mediaProjection)
                    .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                    .addMatchingUsage(AudioAttributes.USAGE_GAME)
                    .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
                    .build()
                val record = AudioRecord.Builder()
                    .setAudioFormat(format)
                    .setBufferSizeInBytes(recordBuffer)
                    .setAudioPlaybackCaptureConfig(capture)
                    .build()
                if (record.state != AudioRecord.STATE_INITIALIZED) throw IllegalStateException("系统音频采集不可用")
                created.add(record)
            }
            if (mode == "mic" || mode == "mix") {
                val record = AudioRecord.Builder()
                    .setAudioFormat(format)
                    .setBufferSizeInBytes(recordBuffer)
                    .setAudioSource(MediaRecorder.AudioSource.MIC)
                    .build()
                if (record.state != AudioRecord.STATE_INITIALIZED) throw IllegalStateException("麦克风录音不可用")
                created.add(record)
            }
            synchronized(records) { records.addAll(created) }
            created.forEach { it.startRecording() }
            val systemRecord = if (mode == "system" || mode == "mix") created[0] else null
            val micRecord = when (mode) {
                "mic" -> created[0]
                "mix" -> created[1]
                else -> null
            }
            val systemBuffer = ShortArray(AUDIO_CHUNK_SAMPLES * 2)
            val micBuffer = ShortArray(AUDIO_CHUNK_SAMPLES * 2)
            val mixed = ShortArray(AUDIO_CHUNK_SAMPLES * 2)
            val pcm = ByteArray(AUDIO_CHUNK_SAMPLES * 2 * 2)
            val order = ByteBuffer.wrap(pcm).order(ByteOrder.LITTLE_ENDIAN)
            while (running.get()) {
                val systemRead = systemRecord?.read(systemBuffer, 0, systemBuffer.size) ?: 0
                val micRead = micRecord?.read(micBuffer, 0, micBuffer.size) ?: 0
                if (systemRead <= 0 && micRead <= 0) continue
                order.clear()
                for (index in mixed.indices) {
                    val value = when (mode) {
                        "system" -> if (index < systemRead) systemBuffer[index].toInt() else 0
                        "mic" -> if (index < micRead) micBuffer[index].toInt() else 0
                        else -> {
                            val a = if (index < systemRead) systemBuffer[index].toInt() else 0
                            val b = if (index < micRead) micBuffer[index].toInt() else 0
                            (a + b).coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                        }
                    }
                    mixed[index] = value.toShort()
                    order.putShort(mixed[index])
                }
                pipe.writePcm(pcm, 0, pcm.size)
            }
        } catch (_: Throwable) {
            if (running.get()) LiveScreenCaptureBus.emit("error", "共享音频采集失败")
        } finally {
            created.forEach { record ->
                runCatching { record.stop() }
                runCatching { record.release() }
            }
            synchronized(records) {
                records.removeAll(created.toSet())
            }
        }
    }

    private fun stopCapture() {
        if (!running.getAndSet(false)) return
        encoderThread?.interrupt()
        audioThread?.interrupt()
        encoderThread = null
        audioThread = null
        runCatching { virtualDisplay?.release() }
        virtualDisplay = null
        runCatching { encoder?.stop() }
        runCatching { encoder?.release() }
        encoder = null
        synchronized(records) {
            records.forEach { runCatching { it.stop() }; runCatching { it.release() } }
            records.clear()
        }
        runCatching { projection?.stop() }
        projection = null
        liveVideoPipe = null
        liveAudioPipe = null
        LiveScreenCaptureBus.closePipes()
        LiveScreenCaptureBus.emit("stopped")
        runCatching { stopForeground(true) }
    }

    @Volatile private var liveVideoPipe: LiveScreenPipe? = null
    @Volatile private var liveAudioPipe: LiveScreenPipe? = null

    override fun onDestroy() {
        stopCapture()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
