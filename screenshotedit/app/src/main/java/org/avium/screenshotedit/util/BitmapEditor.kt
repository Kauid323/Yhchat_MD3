/*
 * Copyright (C) 2026 The AviumUI Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.avium.screenshotedit.util

import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect as AndroidRect
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import org.avium.screenshotedit.model.EditorDocument
import org.avium.screenshotedit.model.MosaicMark
import org.avium.screenshotedit.model.StrokeMark
import org.avium.screenshotedit.model.TextMark
import org.avium.screenshotedit.model.coerceToImage
import java.io.IOException
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

fun decodeBitmap(context: Context, uri: Uri): Bitmap {
    context.contentResolver.openInputStream(uri).use { input ->
        val decoded = BitmapFactory.decodeStream(input)
        return decoded?.copy(Bitmap.Config.ARGB_8888, false)
            ?: throw IOException("Cannot decode image")
    }
}

fun renderEditedBitmap(source: Bitmap, document: EditorDocument): Bitmap {
    val crop = document.crop.coerceToImage(source.width.toFloat(), source.height.toFloat(), 1f)
    val srcRect = AndroidRect(
        crop.left.roundToInt(),
        crop.top.roundToInt(),
        crop.right.roundToInt(),
        crop.bottom.roundToInt()
    )
    val outWidth = max(1, srcRect.width())
    val outHeight = max(1, srcRect.height())
    val output = Bitmap.createBitmap(outWidth, outHeight, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(output)
    canvas.drawBitmap(source, srcRect, AndroidRect(0, 0, outWidth, outHeight), null)
    canvas.translate(-crop.left, -crop.top)

    document.mosaicMarks.forEach { mark ->
        drawMosaic(source, canvas, mark)
    }
    document.highlighterStrokes.forEach { stroke ->
        canvas.drawStroke(stroke)
    }
    document.penStrokes.forEach { stroke ->
        canvas.drawStroke(stroke)
    }
    document.texts.forEach { text ->
        canvas.drawTextMark(text)
    }
    return output
}

fun writePngToUri(context: Context, bitmap: Bitmap, uri: Uri) {
    context.contentResolver.openOutputStream(uri, "wt").use { output ->
        if (output == null || !bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)) {
            throw IOException("Cannot write image")
        }
    }
}

fun savePngToMediaStore(context: Context, bitmap: Bitmap): Uri {
    val values = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, "ScreenshotEdit_${System.currentTimeMillis()}.png")
        put(MediaStore.Images.Media.MIME_TYPE, "image/png")
        put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Screenshots")
        put(MediaStore.Images.Media.IS_PENDING, 1)
    }
    val resolver = context.contentResolver
    val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
        ?: throw IOException("Cannot create output image")
    try {
        resolver.openOutputStream(uri, "w").use { output ->
            if (output == null || !bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)) {
                throw IOException("Cannot save output image")
            }
        }
        values.clear()
        values.put(MediaStore.Images.Media.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
        return uri
    } catch (error: Throwable) {
        resolver.delete(uri, null, null)
        throw error
    }
}

fun deleteImageUri(context: Context, uri: Uri): Boolean {
    return context.contentResolver.delete(uri, null, null) > 0
}

fun ContentResolver.canOpenForWrite(uri: Uri): Boolean {
    return try {
        openOutputStream(uri, "wa")?.close()
        true
    } catch (_: Throwable) {
        false
    }
}

private fun Canvas.drawStroke(stroke: StrokeMark) {
    if (stroke.points.isEmpty()) return
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = stroke.color.copy(alpha = stroke.alpha).toArgb()
        strokeWidth = stroke.width
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    val path = Path().apply {
        moveTo(stroke.points.first().x, stroke.points.first().y)
        stroke.points.drop(1).forEach { lineTo(it.x, it.y) }
    }
    drawPath(path, paint)
}

private fun Canvas.drawTextMark(text: TextMark) {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = text.color.toArgb()
        textSize = text.size
        typeface = android.graphics.Typeface.create(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD)
        setShadowLayer(4f, 0f, 2f, AndroidColor.argb(120, 0, 0, 0))
    }
    save()
    rotate(text.rotation, text.position.x, text.position.y)
    drawText(text.text, text.position.x, text.position.y, paint)
    restore()
}

private fun drawMosaic(source: Bitmap, canvas: Canvas, mark: MosaicMark) {
    if (mark.points.isEmpty()) return
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    forEachMosaicBlock(source.width, source.height, mark.points, mark.width) { left, top, right, bottom, sampleX, sampleY ->
        paint.color = source.getPixel(sampleX, sampleY)
        canvas.drawRect(left.toFloat(), top.toFloat(), right.toFloat(), bottom.toFloat(), paint)
    }
}

fun forEachMosaicBlock(
    imageWidth: Int,
    imageHeight: Int,
    points: List<Offset>,
    brushWidth: Float,
    block: (left: Int, top: Int, right: Int, bottom: Int, sampleX: Int, sampleY: Int) -> Unit
) {
    if (points.isEmpty() || imageWidth <= 0 || imageHeight <= 0) return
    val radius = brushWidth / 2f
    val blockSize = max(10, (brushWidth / 3f).roundToInt())
    val visited = HashSet<Long>()
    points.forEach { point ->
        val minBlockX = ((point.x - radius).roundToInt().coerceAtLeast(0) / blockSize) * blockSize
        val minBlockY = ((point.y - radius).roundToInt().coerceAtLeast(0) / blockSize) * blockSize
        val maxBlockX = ((point.x + radius).roundToInt().coerceAtMost(imageWidth - 1) / blockSize) * blockSize
        val maxBlockY = ((point.y + radius).roundToInt().coerceAtMost(imageHeight - 1) / blockSize) * blockSize
        var y = minBlockY
        while (y <= maxBlockY) {
            var x = minBlockX
            while (x <= maxBlockX) {
                val centerX = x + blockSize / 2f
                val centerY = y + blockSize / 2f
                if (Offset(centerX, centerY).distanceTo(point) <= radius + blockSize * 0.72f) {
                    val key = (x.toLong() shl 32) xor y.toLong()
                    if (visited.add(key)) {
                        val right = (x + blockSize).coerceAtMost(imageWidth)
                        val bottom = (y + blockSize).coerceAtMost(imageHeight)
                        val sampleX = (x + blockSize / 2).coerceIn(0, imageWidth - 1)
                        val sampleY = (y + blockSize / 2).coerceIn(0, imageHeight - 1)
                        block(x, y, right, bottom, sampleX, sampleY)
                    }
                }
                x += blockSize
            }
            y += blockSize
        }
    }
}

private fun Offset.distanceTo(other: Offset): Float {
    val dx = x - other.x
    val dy = y - other.y
    return sqrt(dx * dx + dy * dy)
}
