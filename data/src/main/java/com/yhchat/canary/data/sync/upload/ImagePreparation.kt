package com.yhchat.canary.data.sync.upload

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import com.yhchat.canary.data.model.UploadSource
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.DigestOutputStream
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** The caller may read the prepared file only during [use]. Each upload owns its own cache file. */
internal suspend fun <T> withPreparedImage(
    context: Context,
    uri: Uri,
    originalGif: Boolean = false,
    use: suspend (UploadSource) -> T
): T = withContext(Dispatchers.IO) {
    val settings = context.getSharedPreferences("image_settings", Context.MODE_PRIVATE)
    val original = originalGif || settings.getBoolean("upload_original_image", false)
    val mime = when {
        originalGif -> "image/gif"
        original -> context.contentResolver.getType(uri) ?: "image/jpeg"
        else -> "image/webp"
    }
    val extension = when (mime) {
        "image/webp" -> "webp"
        "image/png" -> "png"
        "image/gif" -> "gif"
        "image/bmp" -> "bmp"
        else -> "jpg"
    }
    fun open(): InputStream = context.contentResolver.openInputStream(uri) ?: error("无法读取图片")

    val file = File.createTempFile("image_upload_", ".$extension", context.cacheDir)
    try {
        val digest = MessageDigest.getInstance("MD5")
        val (width, height) = if (original) {
            open().use { input ->
                DigestOutputStream(file.outputStream(), digest).use { output ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    while (true) {
                        ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                    }
                }
            }
            ensureActive()
            val bounds = imageBounds { file.inputStream() }
            val orientation = imageOrientation { file.inputStream() }
            if (orientation in ExifInterface.ORIENTATION_TRANSPOSE..ExifInterface.ORIENTATION_ROTATE_270) {
                bounds.outHeight to bounds.outWidth
            } else {
                bounds.outWidth to bounds.outHeight
            }
        } else {
            val quality = settings.getInt("webp_quality", 95).coerceIn(0, 100)
            compressWebP(::open, file, digest, quality)
        }
        ensureActive()
        check(file.length() > 0) { "图片文件为空" }
        val hash = digest.digest().joinToString("") { "%02x".format(it) }
        val key = "$hash.$extension"
        use(UploadSource(file, key, key, mime, width, height))
    } finally {
        file.delete()
    }
}

private fun imageBounds(open: () -> InputStream): BitmapFactory.Options {
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    open().use { BitmapFactory.decodeStream(it, null, options) }
    return options
}

// Missing or unsupported EXIF is not a decoding failure (for example, many GIFs have none).
private fun imageOrientation(open: () -> InputStream): Int = try {
    open().use { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL) }
} catch (_: IOException) {
    ExifInterface.ORIENTATION_NORMAL
} catch (_: IllegalArgumentException) {
    ExifInterface.ORIENTATION_NORMAL
}

@Suppress("DEPRECATION") // Match the existing WEBP quality behavior on API 24 and above.
private suspend fun compressWebP(
    open: () -> InputStream,
    file: File,
    digest: MessageDigest,
    quality: Int
): Pair<Int, Int> {
    val orientation = imageOrientation(open)
    val bounds = imageBounds(open)
    val options = BitmapFactory.Options().apply {
        inSampleSize = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / inSampleSize > 4096) inSampleSize *= 2
    }
    currentCoroutineContext().ensureActive()
    val decoded = open().use { BitmapFactory.decodeStream(it, null, options) } ?: error("无法解码图片")
    val bitmap = try {
        currentCoroutineContext().ensureActive()
        orientBitmap(decoded, orientation)
    } catch (failure: Throwable) {
        decoded.recycle()
        throw failure
    }
    if (bitmap !== decoded) decoded.recycle()
    try {
        currentCoroutineContext().ensureActive()
        DigestOutputStream(file.outputStream(), digest).use { output ->
            check(bitmap.compress(Bitmap.CompressFormat.WEBP, quality, output)) { "WebP压缩失败" }
        }
        return bitmap.width to bitmap.height
    } finally {
        bitmap.recycle()
    }
}

private fun orientBitmap(bitmap: Bitmap, orientation: Int): Bitmap {
    val matrix = Matrix()
    when (orientation) {
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.setScale(1f, -1f)
        ExifInterface.ORIENTATION_ROTATE_90 -> matrix.setRotate(90f)
        ExifInterface.ORIENTATION_ROTATE_180 -> matrix.setRotate(180f)
        ExifInterface.ORIENTATION_ROTATE_270 -> matrix.setRotate(270f)
        ExifInterface.ORIENTATION_TRANSPOSE, ExifInterface.ORIENTATION_TRANSVERSE -> {
            matrix.setRotate(if (orientation == ExifInterface.ORIENTATION_TRANSPOSE) 90f else 270f)
            matrix.postScale(-1f, 1f)
        }
        else -> return bitmap
    }
    return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
}
