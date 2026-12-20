package com.yhchat.canary.ui.live

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.TextureView
import androidx.annotation.OptIn
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * A local Media3 [Player] facade for the live room. The WebView remains the media
 * transport (LiveKit + WebCodecs); a small canvas in room.html forwards already
 * rendered video frames, and this player renders them into a real
 * [androidx.media3.ui.PlayerView] using the project's Media3 version.
 */
@OptIn(markerClass = UnstableApi::class)
internal class LiveFrameMedia3Player : SimpleBasePlayer(Looper.getMainLooper()) {
    private companion object {
        val COMMANDS: Player.Commands = Player.Commands.Builder()
            .add(Player.COMMAND_SET_VIDEO_SURFACE)
            .add(Player.COMMAND_RELEASE)
            .build()
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private var attachedOutput: Any? = null
    private var outputSurface: Surface? = null
    private var ownedSurface: Surface? = null
    private var holderCallback: SurfaceHolder.Callback? = null
    private var textureListener: TextureView.SurfaceTextureListener? = null
    private var latestFrame: Bitmap? = null
    private var videoWidth = 0
    private var videoHeight = 0
    private var firstFrameRendered = false
    private var released = false

    override fun getState(): SimpleBasePlayer.State {
        val builder = SimpleBasePlayer.State.Builder()
            .setAvailableCommands(COMMANDS)
            .setPlaybackState(Player.STATE_IDLE)
        if (videoWidth > 0 && videoHeight > 0) {
            builder.setVideoSize(VideoSize(videoWidth, videoHeight))
        }
        if (firstFrameRendered) {
            builder.setNewlyRenderedFirstFrame(true)
        }
        return builder.build()
    }

    override fun handleSetVideoOutput(videoOutput: Any): ListenableFuture<*> {
        detachOutput()
        attachedOutput = videoOutput
        firstFrameRendered = false
        when (videoOutput) {
            is TextureView -> attachTextureView(videoOutput)
            is SurfaceView -> attachSurfaceView(videoOutput)
            is SurfaceHolder -> attachSurfaceHolder(videoOutput)
            is Surface -> outputSurface = videoOutput
        }
        // PlayerView adds its listener after issuing this command, so wait until
        // the current call stack unwinds before reporting the first frame.
        mainHandler.post { redrawAfterSurfaceChange() }
        return Futures.immediateVoidFuture()
    }

    override fun handleClearVideoOutput(videoOutput: Any?): ListenableFuture<*> {
        if (videoOutput == null || videoOutput === attachedOutput) {
            detachOutput()
        }
        return Futures.immediateVoidFuture()
    }

    override fun handleRelease(): ListenableFuture<*> {
        released = true
        detachOutput()
        latestFrame?.recycle()
        latestFrame = null
        firstFrameRendered = false
        return Futures.immediateVoidFuture()
    }

    /** Takes ownership of [bitmap]; call on the main thread. */
    internal fun submitFrame(bitmap: Bitmap) {
        if (released) {
            bitmap.recycle()
            return
        }
        val sizeChanged = videoWidth != bitmap.width || videoHeight != bitmap.height
        videoWidth = bitmap.width
        videoHeight = bitmap.height
        if (latestFrame !== bitmap) {
            latestFrame?.recycle()
            latestFrame = bitmap
        }
        val hadFirstFrame = firstFrameRendered
        val drew = renderLatestFrame()
        if (drew) {
            if (!hadFirstFrame) {
                firstFrameRendered = true
                invalidateState()
            } else if (sizeChanged) {
                invalidateState()
            }
        }
    }

    private fun attachTextureView(view: TextureView) {
        val listener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(
                surfaceTexture: android.graphics.SurfaceTexture,
                width: Int,
                height: Int
            ) {
                if (attachedOutput !== view) return
                ownedSurface?.release()
                ownedSurface = Surface(surfaceTexture)
                outputSurface = ownedSurface
                redrawAfterSurfaceChange()
            }

            override fun onSurfaceTextureSizeChanged(
                surfaceTexture: android.graphics.SurfaceTexture,
                width: Int,
                height: Int
            ) {
                redrawAfterSurfaceChange()
            }

            override fun onSurfaceTextureDestroyed(
                surfaceTexture: android.graphics.SurfaceTexture
            ): Boolean {
                if (attachedOutput === view) {
                    outputSurface = null
                    firstFrameRendered = false
                }
                ownedSurface?.release()
                ownedSurface = null
                return true
            }

            override fun onSurfaceTextureUpdated(
                surfaceTexture: android.graphics.SurfaceTexture
            ) = Unit
        }
        textureListener = listener
        view.surfaceTextureListener = listener
        if (view.isAvailable && view.surfaceTexture != null) {
            ownedSurface?.release()
            ownedSurface = Surface(view.surfaceTexture)
            outputSurface = ownedSurface
        }
    }

    private fun attachSurfaceView(view: SurfaceView) {
        val callback = object : SurfaceHolder.Callback {
            override fun surfaceCreated(holder: SurfaceHolder) {
                if (attachedOutput !== view) return
                outputSurface = holder.surface
                firstFrameRendered = false
                mainHandler.post { redrawAfterSurfaceChange() }
            }

            override fun surfaceChanged(
                holder: SurfaceHolder,
                format: Int,
                width: Int,
                height: Int
            ) {
                if (attachedOutput !== view) return
                outputSurface = holder.surface
                redrawAfterSurfaceChange()
            }

            override fun surfaceDestroyed(holder: SurfaceHolder) {
                if (attachedOutput === view && outputSurface === holder.surface) {
                    outputSurface = null
                    firstFrameRendered = false
                }
            }
        }
        holderCallback = callback
        view.holder.addCallback(callback)
        if (view.holder.surface.isValid) {
            outputSurface = view.holder.surface
        }
    }

    private fun attachSurfaceHolder(holder: SurfaceHolder) {
        val callback = object : SurfaceHolder.Callback {
            override fun surfaceCreated(surfaceHolder: SurfaceHolder) {
                if (holder !== surfaceHolder) return
                outputSurface = surfaceHolder.surface
                firstFrameRendered = false
                mainHandler.post { redrawAfterSurfaceChange() }
            }

            override fun surfaceChanged(
                surfaceHolder: SurfaceHolder,
                format: Int,
                width: Int,
                height: Int
            ) {
                if (holder !== surfaceHolder) return
                outputSurface = surfaceHolder.surface
                redrawAfterSurfaceChange()
            }

            override fun surfaceDestroyed(surfaceHolder: SurfaceHolder) {
                if (holder === surfaceHolder && outputSurface === surfaceHolder.surface) {
                    outputSurface = null
                    firstFrameRendered = false
                }
            }
        }
        holderCallback = callback
        holder.addCallback(callback)
        if (holder.surface.isValid) {
            outputSurface = holder.surface
        }
    }

    private fun detachOutput() {
        holderCallback?.let { callback ->
            when (val output = attachedOutput) {
                is SurfaceView -> runCatching { output.holder.removeCallback(callback) }
                is SurfaceHolder -> runCatching { output.removeCallback(callback) }
            }
        }
        holderCallback = null
        textureListener?.let { listener ->
            (attachedOutput as? TextureView)?.surfaceTextureListener = null
            textureListener = null
        }
        ownedSurface?.release()
        ownedSurface = null
        outputSurface = null
        attachedOutput = null
        firstFrameRendered = false
    }

    private fun redrawAfterSurfaceChange() {
        if (released || attachedOutput == null) return
        val hadFirstFrame = firstFrameRendered
        if (renderLatestFrame() && !hadFirstFrame) {
            firstFrameRendered = true
            invalidateState()
        }
    }

    private fun renderLatestFrame(): Boolean {
        val bitmap = latestFrame ?: return false
        val surface = outputSurface ?: return false
        if (!surface.isValid) return false
        var canvas: Canvas? = null
        val drew = try {
            val activeCanvas = surface.lockCanvas(null) ?: return false
            canvas = activeCanvas
            activeCanvas.drawColor(Color.BLACK)
            val scale = min(
                activeCanvas.width.toFloat() / bitmap.width.toFloat(),
                activeCanvas.height.toFloat() / bitmap.height.toFloat()
            )
            val drawWidth = max(1, (bitmap.width * scale).roundToInt())
            val drawHeight = max(1, (bitmap.height * scale).roundToInt())
            val left = (activeCanvas.width - drawWidth) / 2
            val top = (activeCanvas.height - drawHeight) / 2
            val src = Rect(0, 0, bitmap.width, bitmap.height)
            val dst = Rect(left, top, left + drawWidth, top + drawHeight)
            activeCanvas.drawBitmap(bitmap, src, dst, null)
            true
        } catch (_: Throwable) {
            false
        } finally {
            canvas?.let { runCatching { surface.unlockCanvasAndPost(it) } }
        }
        return drew
    }
}
