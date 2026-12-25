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

package org.avium.screenshotedit.model

import android.graphics.Bitmap
import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import kotlin.math.max
import kotlin.math.min

enum class EditorTool {
    Crop,
    Pen,
    Highlighter,
    Mosaic,
    Eraser,
    Text
}

enum class DragHandle {
    None,
    Move,
    TopLeft,
    Top,
    TopRight,
    Right,
    BottomRight,
    Bottom,
    BottomLeft,
    Left
}

@Immutable
data class StrokeMark(
    val points: List<Offset>,
    val color: Color,
    val width: Float,
    val alpha: Float = 1f
)

@Immutable
data class MosaicMark(
    val points: List<Offset>,
    val width: Float
)

@Immutable
data class TextMark(
    val id: Long,
    val text: String,
    val position: Offset,
    val color: Color,
    val size: Float,
    val rotation: Float = 0f
)

@Immutable
data class EditorDocument(
    val crop: Rect,
    val penStrokes: List<StrokeMark> = emptyList(),
    val highlighterStrokes: List<StrokeMark> = emptyList(),
    val mosaicMarks: List<MosaicMark> = emptyList(),
    val texts: List<TextMark> = emptyList()
) {
    fun canUndo(previous: List<EditorDocument>) = previous.isNotEmpty()
    fun canRedo(next: List<EditorDocument>) = next.isNotEmpty()
}

@Immutable
data class EditorHistory(
    val current: EditorDocument,
    val undo: List<EditorDocument> = emptyList(),
    val redo: List<EditorDocument> = emptyList()
) {
    fun push(document: EditorDocument): EditorHistory {
        if (document == current) return this
        return copy(current = document, undo = undo + current, redo = emptyList())
    }

    fun undo(): EditorHistory {
        if (undo.isEmpty()) return this
        val previous = undo.last()
        return EditorHistory(previous, undo.dropLast(1), redo + current)
    }

    fun redo(): EditorHistory {
        if (redo.isEmpty()) return this
        val next = redo.last()
        return EditorHistory(next, undo + current, redo.dropLast(1))
    }
}

data class LoadedImage(
    val bitmap: Bitmap,
    val sourceUri: android.net.Uri?,
    val canWriteSource: Boolean
)

fun Bitmap.initialHistory(): EditorHistory {
    val crop = Rect(0f, 0f, width.toFloat(), height.toFloat())
    return EditorHistory(EditorDocument(crop = crop))
}

fun Rect.coerceToImage(width: Float, height: Float, minSize: Float = 32f): Rect {
    val left = left.coerceIn(0f, width)
    val top = top.coerceIn(0f, height)
    val right = right.coerceIn(0f, width)
    val bottom = bottom.coerceIn(0f, height)
    val orderedLeft = min(left, right)
    val orderedRight = max(left, right)
    val orderedTop = min(top, bottom)
    val orderedBottom = max(top, bottom)
    val safeRight = max(orderedRight, orderedLeft + minSize).coerceAtMost(width)
    val safeBottom = max(orderedBottom, orderedTop + minSize).coerceAtMost(height)
    val safeLeft = min(orderedLeft, safeRight - minSize).coerceAtLeast(0f)
    val safeTop = min(orderedTop, safeBottom - minSize).coerceAtLeast(0f)
    return Rect(safeLeft, safeTop, safeRight, safeBottom)
}

fun Rect.withDrag(handle: DragHandle, imageDelta: Offset, imageWidth: Float, imageHeight: Float): Rect {
    val changed = when (handle) {
        DragHandle.Move -> translate(imageDelta)
        DragHandle.TopLeft -> copy(left = left + imageDelta.x, top = top + imageDelta.y)
        DragHandle.Top -> copy(top = top + imageDelta.y)
        DragHandle.TopRight -> copy(right = right + imageDelta.x, top = top + imageDelta.y)
        DragHandle.Right -> copy(right = right + imageDelta.x)
        DragHandle.BottomRight -> copy(right = right + imageDelta.x, bottom = bottom + imageDelta.y)
        DragHandle.Bottom -> copy(bottom = bottom + imageDelta.y)
        DragHandle.BottomLeft -> copy(left = left + imageDelta.x, bottom = bottom + imageDelta.y)
        DragHandle.Left -> copy(left = left + imageDelta.x)
        DragHandle.None -> this
    }
    if (handle != DragHandle.Move) {
        return changed.coerceToImage(imageWidth, imageHeight)
    }
    val dx = when {
        changed.left < 0f -> -changed.left
        changed.right > imageWidth -> imageWidth - changed.right
        else -> 0f
    }
    val dy = when {
        changed.top < 0f -> -changed.top
        changed.bottom > imageHeight -> imageHeight - changed.bottom
        else -> 0f
    }
    return changed.translate(Offset(dx, dy)).coerceToImage(imageWidth, imageHeight)
}

private fun Rect.copy(
    left: Float = this.left,
    top: Float = this.top,
    right: Float = this.right,
    bottom: Float = this.bottom
) = Rect(left, top, right, bottom)
