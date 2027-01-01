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
import androidx.core.content.IntentCompat
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.PipedInputStream
import java.io.PipedOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.roundToInt

private const val AUDIO_CHUNK_FRAMES = 960 // 20 ms stereo at 48 kHz
private const val AUDIO_OUTPUT_SAMPLE_RATE = 48_000

private class ScreenAudioSource(
    val id: String,
    val record: AudioRecord,
    val queue: ArrayBlockingQueue<ShortArray>
) {
    val sampleRate: Int = record.sampleRate
    val channelCount: Int = record.channelCount
    @Volatile var failed: Boolean = false
    @Volatile var announced: Boolean = false
}

/**
 * Audio playback capture can hand back a rate or channel layout that differs from the
 * requested AudioFormat. Normalize every source to stereo 48 kHz so the WebView mixer
 * receives one well-defined stream and sources stay aligned.
 */
private class Pcm48kConverter(
    inputRate: Int,
    private val inputChannels: Int,
    private val onChunk: (ShortArray) -> Unit
) {
    private val ratio = inputRate.toDouble() / AUDIO_OUTPUT_SAMPLE_RATE.toDouble()
    private val pending = ShortArray(AUDIO_CHUNK_FRAMES * 2)
    private var pendingFrames = 0
    private var previousLeft = 0f
    private var previousRight = 0f
    private var phase = 0.0
    private var hasPrevious = false

    /** Feeds interleaved 16-bit frames. Returns true when this input contained audible samples. */
    fun feed(samples: ShortArray, frames: Int): Boolean {
        var audible = false
        for (frame in 0 until frames) {
            val offset = frame * inputChannels
            val leftSample = samples[offset].toInt()
            val rightSample = if (inputChannels >= 2) samples[offset + 1].toInt() else leftSample
            if (leftSample > 24 || leftSample < -24 || rightSample > 24 || rightSample < -24) {
                audible = true
            }
            val left = leftSample.toFloat()
            val right = rightSample.toFloat()
            if (!hasPrevious) {
                previousLeft = left
                previousRight = right
                hasPrevious = true
                continue
            }
            while (phase < 1.0) {
                val outLeft = previousLeft + (left - previousLeft) * phase
                val outRight = previousRight + (right - previousRight) * phase
                pending[pendingFrames * 2] = outLeft.roundToInt()
                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                pending[pendingFrames * 2 + 1] = outRight.roundToInt()
                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                pendingFrames += 1
                if (pendingFrames == AUDIO_CHUNK_FRAMES) {
                    onChunk(pending.copyOf())
                    pendingFrames = 0
                }
                phase += ratio
            }
            phase -= 1.0
            previousLeft = left
            previousRight = right
        }
        return audible
    }
}

/** Options are supplied by the room page and validated again by the native service. */
internal data class ScreenCaptureOptions(
    val width: Int = 1280,
    val height: Int = 720,
    val fps: Int = 30,
    val bitrate: Int = 4_000_000,
    val audioMode: String = "none",
    val videoCodec: String = "h264"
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
            val directBitrate = number("bitrate", 0)
            val bitrate = if (directBitrate > 0) {
                directBitrate.coerceIn(200_000, 100_000_000)
            } else {
                number("mbps", 0).let { mbps ->
                    if (mbps > 0) mbps.coerceIn(1, 100) * 1_000_000
                    else automaticBitrate(width, height, fps)
                }
            }
            val mode = json.optString("audioMode", "none")
                .let { if (it == "system" || it == "mic" || it == "mix") it else "none" }
            val codec = json.optString("videoCodec", "h264")
                .let { if (it == "vp8" || it == "vp9") it else "h264" }
            return ScreenCaptureOptions(width, height, fps, bitrate, mode, codec)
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
             fps: Int = 0, audioMode: String = "none", videoCodec: String = "h264") {
        val payload = JSONObject()
            .put("state", state)
            .put("message", message)
            .put("width", width)
            .put("height", height)
            .put("fps", fps)
            .put("audioMode", audioMode)
            .put("videoCodec", videoCodec)
            .toString()
        val current = listener ?: return
        Handler(Looper.getMainLooper()).post { current(payload) }
    }

    fun emitAudio(
        event: String,
        source: String,
        message: String = "",
        sampleRate: Int = 0,
        channels: Int = 0
    ) {
        val payload = JSONObject()
            .put("state", "audio")
            .put("event", event)
            .put("source", source)
            .put("message", message)
            .put("sampleRate", sampleRate)
            .put("channels", channels)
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
        private const val VIDEO_PACKET_DELTA: Byte = 0
        private const val VIDEO_PACKET_KEY: Byte = 1
        private const val VIDEO_PACKET_CONFIG: Byte = 2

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
    private val audioReaderThreads = mutableListOf<Thread>()

    override fun onCreate() {
        super.onCreate()
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, 0)
                val data = IntentCompat.getParcelableExtra(intent, EXTRA_RESULT_DATA, Intent::class.java)
                val options = ScreenCaptureOptions.parse(intent.getStringExtra(EXTRA_OPTIONS))
                startForegroundCapture(options.audioMode != "none")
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

    private fun startForegroundCapture(includeMicrophone: Boolean) {
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            var types = ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            if (includeMicrophone) {
                types = types or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            }
            startForeground(
                NOTIFICATION_ID,
                notification,
                types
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
            val mime = when (options.videoCodec) {
                "vp8" -> MediaFormat.MIMETYPE_VIDEO_VP8
                "vp9" -> MediaFormat.MIMETYPE_VIDEO_VP9
                else -> MediaFormat.MIMETYPE_VIDEO_AVC
            }
            val format = MediaFormat.createVideoFormat(mime, options.width, options.height).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE, options.bitrate)
                setInteger(MediaFormat.KEY_FRAME_RATE, options.fps)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
                setInteger(MediaFormat.KEY_BITRATE_MODE, MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR)
            }
            val codec = MediaCodec.createEncoderByType(mime)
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
            encoderThread = Thread({ encodeLoop(codec, options.videoCodec) }, "yh-screen-video").also { it.start() }
            if (options.audioMode != "none") {
                audioThread = Thread({ audioLoop(mediaProjection, options.audioMode) }, "yh-screen-audio").also {
                    it.start()
                }
            }
            LiveScreenCaptureBus.emit("started", "", options.width, options.height, options.fps,
                options.audioMode, options.videoCodec)
        } catch (error: Throwable) {
            LiveScreenCaptureBus.emit("error", "屏幕编码启动失败：${error.message ?: error.javaClass.simpleName}")
            stopCapture()
            stopSelf()
        }
    }

    private fun encodeLoop(codec: MediaCodec, videoCodec: String) {
        if (videoCodec != "h264") {
            encodeLoopSimple(codec)
            return
        }
        val info = MediaCodec.BufferInfo()
        val pipe = liveVideoPipe
        var codecConfig = ByteArray(0)
        var configSent = false
        fun sendConfig(config: ByteArray) {
            if (pipe == null || config.isEmpty()) return
            val packet = ByteArray(config.size + 1)
            packet[0] = VIDEO_PACKET_CONFIG
            System.arraycopy(config, 0, packet, 1, config.size)
            val header = ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putInt(packet.size).array()
            pipe.write(header, packet, 0, packet.size)
            configSent = true
        }
        try {
            while (running.get()) {
                val index = try {
                    codec.dequeueOutputBuffer(info, 20_000)
                } catch (_: IllegalStateException) {
                    break
                }
                if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val fromFormat = readCodecConfig(codec)
                    if (fromFormat.isNotEmpty() && !fromFormat.contentEquals(codecConfig)) {
                        codecConfig = fromFormat
                        sendConfig(codecConfig)
                    }
                    continue
                }
                if (index < 0) continue
                val buffer = codec.getOutputBuffer(index)
                val isConfig = (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                if (buffer != null && info.size > 0) {
                    val raw = ByteArray(info.size)
                    buffer.position(info.offset)
                    buffer.limit(info.offset + info.size)
                    buffer.get(raw)
                    val bytes = normalizeAnnexB(raw)
                    if (isConfig) {
                        if (hasSps(bytes)) {
                            codecConfig = bytes
                            sendConfig(codecConfig)
                        }
                    } else {
                        val key = (info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME) != 0 ||
                            hasIdr(bytes)
                        var frame = bytes
                        if (key) {
                            // CSD lives in the output format on some encoders. Put it in front of
                            // each key frame too so the WebView decoder can always restart on one.
                            if (codecConfig.isNotEmpty() && !(hasSps(frame) && hasPps(frame))) {
                                frame = codecConfig + frame
                            }
                            if (!configSent && codecConfig.isNotEmpty()) sendConfig(codecConfig)
                        }
                        if (pipe != null) {
                            val packet = ByteArray(frame.size + 1)
                            packet[0] = if (key) VIDEO_PACKET_KEY else VIDEO_PACKET_DELTA
                            System.arraycopy(frame, 0, packet, 1, frame.size)
                            val header = ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN)
                                .putInt(packet.size).array()
                            pipe.write(header, packet, 0, packet.size)
                        }
                    }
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

    /**
     * VP8/VP9 encoder output buffers are already complete, self-contained frames (no
     * Annex-B start codes, no separate SPS/PPS config layer like AVC) — every delta or
     * key frame can be forwarded as-is, tagged only with the key-frame flag.
     */
    private fun encodeLoopSimple(codec: MediaCodec) {
        val info = MediaCodec.BufferInfo()
        val pipe = liveVideoPipe
        try {
            while (running.get()) {
                val index = try {
                    codec.dequeueOutputBuffer(info, 20_000)
                } catch (_: IllegalStateException) {
                    break
                }
                if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) continue
                if (index < 0) continue
                val buffer = codec.getOutputBuffer(index)
                val isConfig = (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                if (buffer != null && info.size > 0 && !isConfig) {
                    val raw = ByteArray(info.size)
                    buffer.position(info.offset)
                    buffer.limit(info.offset + info.size)
                    buffer.get(raw)
                    val key = (info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME) != 0
                    if (pipe != null) {
                        val packet = ByteArray(raw.size + 1)
                        packet[0] = if (key) VIDEO_PACKET_KEY else VIDEO_PACKET_DELTA
                        System.arraycopy(raw, 0, packet, 1, raw.size)
                        val header = ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN)
                            .putInt(packet.size).array()
                        pipe.write(header, packet, 0, packet.size)
                    }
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


    private fun readCodecConfig(codec: MediaCodec): ByteArray {
        val format = codec.outputFormat
        val parts = listOfNotNull("csd-0", "csd-1").mapNotNull { key ->
            format.getByteBuffer(key)?.let { csd ->
                val copy = csd.duplicate()
                val bytes = ByteArray(copy.remaining())
                copy.get(bytes)
                normalizeAnnexB(bytes)
            }
        }
        if (parts.isEmpty()) return ByteArray(0)
        return parts.reduce { acc, next -> acc + next }
    }

    /** MediaCodec normally emits Annex B, but accept length-prefixed AVC output as well. */
    private fun normalizeAnnexB(input: ByteArray): ByteArray {
        if (input.isEmpty()) return input
        val startsWithCode = (input.size >= 4 && input[0] == 0.toByte() && input[1] == 0.toByte() &&
            input[2] == 0.toByte() && input[3] == 1.toByte()) ||
            (input.size >= 3 && input[0] == 0.toByte() && input[1] == 0.toByte() &&
                input[2] == 1.toByte())
        if (startsWithCode) return input
        val output = ByteArrayOutputStream()
        var offset = 0
        try {
            while (offset + 4 <= input.size) {
                val length = ByteBuffer.wrap(input, offset, 4).order(ByteOrder.BIG_ENDIAN).getInt()
                if (length <= 0 || offset + 4 + length > input.size) return input
                output.write(byteArrayOf(0, 0, 0, 1))
                output.write(input, offset + 4, length)
                offset += 4 + length
            }
        } catch (_: IOException) {
            return input
        }
        return if (offset == input.size && output.size() > 0) output.toByteArray() else input
    }

    private fun nalTypes(input: ByteArray): List<Int> {
        val types = ArrayList<Int>()
        var index = 0
        while (index + 3 < input.size) {
            val three = input[index] == 0.toByte() && input[index + 1] == 0.toByte() &&
                input[index + 2] == 1.toByte()
            val four = !three && input[index] == 0.toByte() && input[index + 1] == 0.toByte() &&
                input[index + 2] == 0.toByte() && input[index + 3] == 1.toByte()
            if (three || four) {
                index += if (four) 4 else 3
                if (index < input.size) types.add(input[index].toInt() and 31)
            } else {
                index += 1
            }
        }
        return types
    }

    private fun hasSps(input: ByteArray): Boolean = nalTypes(input).contains(7)
    private fun hasPps(input: ByteArray): Boolean = nalTypes(input).contains(8)
    private fun hasIdr(input: ByteArray): Boolean = nalTypes(input).contains(5)

    private fun audioSourceLabel(id: String): String {
        return when (id) {
            "system" -> "系统音频"
            "mic" -> "麦克风"
            else -> "共享音频"
        }
    }

    private fun audioFailureDetail(error: Throwable): String {
        val detail = error.message?.takeIf { it.isNotBlank() }
            ?.let { "${error.javaClass.simpleName}: $it" }
            ?: error.javaClass.simpleName
        return detail.take(160)
    }

    private fun startAudioReader(source: ScreenAudioSource) {
        val thread = Thread({
            val channels = source.channelCount
            val frameCount = maxOf(1, source.sampleRate / 50)
            val input = ShortArray(frameCount * channels)
            val converter = Pcm48kConverter(source.sampleRate, channels) { chunk ->
                while (!source.queue.offer(chunk)) source.queue.poll()
            }
            try {
                while (running.get() && !source.failed) {
                    val read = source.record.read(input, 0, input.size)
                    if (read < 0) {
                        source.failed = true
                        if (running.get()) {
                            LiveScreenCaptureBus.emitAudio(
                                "failed",
                                source.id,
                                "${audioSourceLabel(source.id)}采集中断（read=$read）"
                            )
                        }
                        break
                    }
                    if (read < channels) {
                        if (read == 0) Thread.sleep(5L)
                        continue
                    }
                    if (converter.feed(input, read / channels) && !source.announced) {
                        source.announced = true
                        LiveScreenCaptureBus.emitAudio(
                            "audible",
                            source.id,
                            "${audioSourceLabel(source.id)}已收到声音"
                        )
                    }
                }
            } catch (error: Throwable) {
                if (running.get() && !source.failed) {
                    source.failed = true
                    LiveScreenCaptureBus.emitAudio(
                        "failed",
                        source.id,
                        "${audioSourceLabel(source.id)}采集失败：${audioFailureDetail(error)}"
                    )
                }
            }
        }, "yh-screen-audio-${source.id}").apply { isDaemon = true }
        synchronized(audioReaderThreads) { audioReaderThreads.add(thread) }
        thread.start()
    }

    private fun openPlaybackAudioRecord(
        projection: MediaProjection,
        preferredFormat: AudioFormat
    ): AudioRecord {
        val capture = AudioPlaybackCaptureConfiguration.Builder(projection)
            .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
            .addMatchingUsage(AudioAttributes.USAGE_GAME)
            .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
            .build()
        val formats = listOf(
            preferredFormat,
            AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(SAMPLE_RATE).setChannelMask(AudioFormat.CHANNEL_IN_MONO).build(),
            AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(44_100).setChannelMask(AudioFormat.CHANNEL_IN_STEREO).build(),
            AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(44_100).setChannelMask(AudioFormat.CHANNEL_IN_MONO).build()
        )
        var lastError: Throwable? = null
        for (format in formats) {
            val minBuffer = AudioRecord.getMinBufferSize(
                format.sampleRate,
                format.channelMask,
                AudioFormat.ENCODING_PCM_16BIT
            )
            if (minBuffer <= 0) {
                lastError = IllegalStateException("${format.sampleRate}Hz getMinBufferSize=$minBuffer")
                continue
            }
            val channels = if (format.channelMask == AudioFormat.CHANNEL_IN_MONO) 1 else 2
            val bufferBytes = maxOf(minBuffer * 2, format.sampleRate / 10 * channels * 2 * 2)
            var record: AudioRecord? = null
            try {
                val candidate = AudioRecord.Builder()
                    .setAudioFormat(format)
                    .setBufferSizeInBytes(bufferBytes)
                    .setAudioPlaybackCaptureConfig(capture)
                    .build()
                record = candidate
                if (candidate.state != AudioRecord.STATE_INITIALIZED) {
                    throw IllegalStateException("${format.sampleRate}Hz/${channels}声道未初始化")
                }
                candidate.startRecording()
                if (candidate.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                    throw IllegalStateException("${format.sampleRate}Hz/${channels}声道未进入录音状态")
                }
                return candidate
            } catch (error: Throwable) {
                lastError = error
                runCatching { record?.release() }
            }
        }
        throw IllegalStateException(
            "系统音频所有采集格式均启动失败：${lastError?.message ?: lastError?.javaClass?.simpleName ?: "未知错误"}",
            lastError
        )
    }

    private fun audioLoop(mediaProjection: MediaProjection, mode: String) {
        val pipe = liveAudioPipe ?: return
        val askedSystem = mode == "system" || mode == "mix"
        val systemSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
        val wantSystem = askedSystem && systemSupported
        val wantMic = mode == "mic" || mode == "mix"
        val minBuffer = AudioRecord.getMinBufferSize(
            SAMPLE_RATE, AudioFormat.CHANNEL_IN_STEREO, AudioFormat.ENCODING_PCM_16BIT
        )
        val recordBuffer = maxOf(minBuffer * 2, AUDIO_CHUNK_FRAMES * 2 * 2 * 4)
        val format = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(SAMPLE_RATE)
            .setChannelMask(AudioFormat.CHANNEL_IN_STEREO)
            .build()
        val errors = mutableListOf<String>()
        val candidates = mutableListOf<ScreenAudioSource>()

        if (askedSystem && !systemSupported) {
            errors.add("系统音频：采集需要 Android 10 及以上版本")
        }
        if (wantSystem) {
            try {
                val record = openPlaybackAudioRecord(mediaProjection, format)
                if (record.sampleRate !in 8_000..192_000 ||
                    (record.channelCount != 1 && record.channelCount != 2)
                ) {
                    val actual = "${record.sampleRate}Hz/${record.channelCount}声道"
                    record.release()
                    throw IllegalStateException("系统音频返回了不支持的格式（$actual）")
                }
                candidates.add(
                    ScreenAudioSource("system", record, ArrayBlockingQueue<ShortArray>(40))
                )
            } catch (error: Throwable) {
                errors.add("系统音频：${audioFailureDetail(error)}")
            }
        }
        if (wantMic) {
            try {
                val record = AudioRecord.Builder()
                    .setAudioFormat(format)
                    .setBufferSizeInBytes(recordBuffer)
                    .setAudioSource(MediaRecorder.AudioSource.MIC)
                    .build()
                if (record.state != AudioRecord.STATE_INITIALIZED) {
                    record.release()
                    throw IllegalStateException("麦克风 AudioRecord 未初始化")
                }
                if (record.sampleRate !in 8_000..192_000 ||
                    (record.channelCount != 1 && record.channelCount != 2)
                ) {
                    val actual = "${record.sampleRate}Hz/${record.channelCount}声道"
                    record.release()
                    throw IllegalStateException("麦克风返回了不支持的格式（$actual）")
                }
                candidates.add(
                    ScreenAudioSource("mic", record, ArrayBlockingQueue<ShortArray>(40))
                )
            } catch (error: Throwable) {
                errors.add("麦克风：${audioFailureDetail(error)}")
            }
        }

        if (candidates.isEmpty()) {
            LiveScreenCaptureBus.emitAudio(
                "failed",
                "all",
                "共享声音采集失败：" + errors.joinToString("；")
            )
            return
        }

        val ready = mutableListOf<ScreenAudioSource>()
        for (source in candidates) {
            synchronized(records) { records.add(source.record) }
            try {
                if (source.record.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                    source.record.startRecording()
                }
                if (source.record.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                    throw IllegalStateException("启动后录音状态为 ${source.record.recordingState}")
                }
                ready.add(source)
            } catch (error: Throwable) {
                source.failed = true
                synchronized(records) { records.remove(source.record) }
                runCatching { source.record.release() }
                val label = audioSourceLabel(source.id)
                errors.add("$label：${audioFailureDetail(error)}")
                LiveScreenCaptureBus.emitAudio(
                    "failed",
                    source.id,
                    "${label}采集启动失败：${audioFailureDetail(error)}"
                )
            }
        }

        if (ready.isEmpty()) {
            LiveScreenCaptureBus.emitAudio(
                "failed",
                "all",
                "共享声音采集失败：" + errors.joinToString("；")
            )
            return
        }

        if (mode == "mix" && ready.none { it.id == "system" }) {
            LiveScreenCaptureBus.emitAudio(
                "failed",
                "system",
                "系统音频不可用，已回退到仅麦克风" +
                    (if (errors.isNotEmpty()) "（${errors.joinToString("；")}）" else "")
            )
        } else if (mode == "mix" && ready.none { it.id == "mic" }) {
            LiveScreenCaptureBus.emitAudio(
                "failed",
                "mic",
                "麦克风不可用，已保留系统音频" +
                    (if (errors.isNotEmpty()) "（${errors.joinToString("；")}）" else "")
            )
        }

        for (source in ready) {
            LiveScreenCaptureBus.emitAudio(
                "started",
                source.id,
                "${audioSourceLabel(source.id)}已启动（${source.sampleRate}Hz/${source.channelCount}声道）",
                source.sampleRate,
                source.channelCount
            )
            startAudioReader(source)
        }

        val pcm = ByteArray(AUDIO_CHUNK_FRAMES * 2 * 2)
        val order = ByteBuffer.wrap(pcm).order(ByteOrder.LITTLE_ENDIAN)
        try {
            // Let both readers collect a little data before the 20 ms mixer clock starts.
            Thread.sleep(80L)
        } catch (_: InterruptedException) {
            return
        }
        var nextDeadline = System.nanoTime()
        try {
            while (running.get()) {
                if (ready.all { it.failed }) {
                    LiveScreenCaptureBus.emitAudio("failed", "all", "共享声音采集已全部中断")
                    break
                }
                nextDeadline += 20_000_000L
                val delayNanos = nextDeadline - System.nanoTime()
                if (delayNanos > 0) {
                    Thread.sleep(
                        delayNanos / 1_000_000L,
                        (delayNanos % 1_000_000L).toInt()
                    )
                } else if (delayNanos < -300_000_000L) {
                    nextDeadline = System.nanoTime()
                }
                for (source in ready) {
                    val chunk = source.queue.poll() ?: continue
                    order.clear()
                    chunk.forEach { sample -> order.putShort(sample) }
                    val taggedPcm = ByteArray(pcm.size + 1)
                    taggedPcm[0] = if (source.id == "mic") 1 else 0
                    System.arraycopy(pcm, 0, taggedPcm, 1, pcm.size)
                    pipe.writePcm(taggedPcm, 0, taggedPcm.size)
                }
            }
        } catch (_: InterruptedException) {
            // The capture was stopped. Records are released by stopCapture().
        } catch (_: IOException) {
            // The WebView stopped reading or the capture was torn down.
        }
    }

    private fun stopCapture() {
        if (!running.getAndSet(false)) return
        encoderThread?.interrupt()
        audioThread?.interrupt()
        synchronized(audioReaderThreads) {
            audioReaderThreads.forEach { it.interrupt() }
            audioReaderThreads.clear()
        }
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
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
    }

    @Volatile private var liveVideoPipe: LiveScreenPipe? = null
    @Volatile private var liveAudioPipe: LiveScreenPipe? = null

    override fun onDestroy() {
        stopCapture()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
