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

package org.avium.screenshotedit.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FormatColorText
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import org.avium.screenshotedit.R
import org.avium.screenshotedit.model.DragHandle
import org.avium.screenshotedit.model.EditorDocument
import org.avium.screenshotedit.model.EditorTool
import org.avium.screenshotedit.model.MosaicMark
import org.avium.screenshotedit.model.StrokeMark
import org.avium.screenshotedit.model.TextMark
import org.avium.screenshotedit.model.coerceToImage
import org.avium.screenshotedit.model.withDrag
import org.avium.screenshotedit.util.forEachMosaicBlock
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import kotlin.math.roundToInt

private const val MaxCropZoom = 5f
private const val MaxViewportZoom = 5f
private const val CropFocusFillFraction = 0.9f
private const val MaxFocusedCropScale = 3f

@Composable
fun EditorCanvas(
    modifier: Modifier = Modifier,
    image: Bitmap,
    document: EditorDocument,
    tool: EditorTool,
    color: Color,
    strokeWidth: Float,
    onCommit: (EditorDocument) -> Unit
) {
    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    var activeStroke by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var activeMosaic by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var dragHandle by remember { mutableStateOf(DragHandle.None) }
    var draftCrop by remember { mutableStateOf(document.crop) }
    var draftDocument by remember(document) { mutableStateOf<EditorDocument?>(null) }
    var textDialogAt by remember { mutableStateOf<Offset?>(null) }
    var editingText by remember { mutableStateOf<TextMark?>(null) }
    var selectedTextId by remember { mutableLongStateOf(-1L) }
    var movingTextId by remember { mutableLongStateOf(-1L) }
    var cropZoom by remember { mutableStateOf(1f) }
    var cropPan by remember { mutableStateOf(Offset.Zero) }
    var cropFrameRect by remember { mutableStateOf<Rect?>(null) }
    var viewportZoom by remember { mutableStateOf(1f) }
    var viewportPan by remember { mutableStateOf(Offset.Zero) }
    var interactionBlocked by remember { mutableStateOf(false) }
    val displayDocument = draftDocument ?: if (dragHandle != DragHandle.None) document.copy(crop = draftCrop) else document
    val latestDocument by rememberUpdatedState(document)
    val imageBitmap = remember(image) { image.asImageBitmap() }
    val cropColor = MaterialTheme.colorScheme.primary
    val cropHandleColor = MaterialTheme.colorScheme.primaryContainer
    val cropHandleStrokeColor = MaterialTheme.colorScheme.onPrimaryContainer
    val density = LocalDensity.current

    BoxWithConstraints(
        modifier = modifier.padding(horizontal = 18.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        val imageAspect = image.width.toFloat() / image.height.toFloat()
        val availableWidth = maxWidth
        val availableHeight = maxHeight
        val availableAspect = with(density) {
            val h = availableHeight.toPx().coerceAtLeast(1f)
            availableWidth.toPx() / h
        }
        val targetWidth = if (imageAspect >= availableAspect) {
            availableWidth
        } else {
            availableHeight * imageAspect
        }
        val targetHeight = if (imageAspect >= availableAspect) {
            availableWidth / imageAspect
        } else {
            availableHeight
        }

        val cropMode = tool == EditorTool.Crop
        val targetMapping = remember(boxSize, image, document.crop) {
            MappingTarget(
                size = boxSize,
                imageWidth = image.width.toFloat(),
                imageHeight = image.height.toFloat(),
                focus = document.crop
            )
        }
        val animationSpec = tween<Float>(durationMillis = 260, easing = FastOutSlowInEasing)
        val animatedScale by animateFloatAsState(targetMapping.scale, animationSpec = animationSpec, label = "cropFocusScale")
        val animatedLeft by animateFloatAsState(targetMapping.imageTopLeft.x, animationSpec = animationSpec, label = "cropFocusX")
        val animatedTop by animateFloatAsState(targetMapping.imageTopLeft.y, animationSpec = animationSpec, label = "cropFocusY")
        val baseTopLeft = Offset(animatedLeft, animatedTop)
        val effectiveScale = when {
            cropMode && cropFrameRect != null -> animatedScale * cropZoom
            cropMode -> animatedScale
            else -> animatedScale * viewportZoom
        }
        val effectiveTopLeft = when {
            cropMode && cropFrameRect != null -> baseTopLeft + cropPan
            cropMode -> baseTopLeft
            else -> baseTopLeft + viewportPan
        }
        val mapping = remember(boxSize, image, effectiveScale, effectiveTopLeft) {
            ImageMapping(
                size = boxSize,
                imageWidth = image.width.toFloat(),
                imageHeight = image.height.toFloat(),
                scale = effectiveScale,
                imageTopLeft = effectiveTopLeft
            )
        }
        val latestMapping by rememberUpdatedState(mapping)
        val latestBaseScale by rememberUpdatedState(animatedScale)
        val latestBaseTopLeft by rememberUpdatedState(baseTopLeft)
        val latestViewportZoom by rememberUpdatedState(viewportZoom)
        val latestViewportPan by rememberUpdatedState(viewportPan)
        val latestBoxSize by rememberUpdatedState(boxSize)
        androidx.compose.runtime.LaunchedEffect(cropMode) {
            if (cropMode) {
                viewportZoom = 1f
                viewportPan = Offset.Zero
            } else {
                cropZoom = 1f
                cropPan = Offset.Zero
                cropFrameRect = null
            }
            interactionBlocked = false
        }
        androidx.compose.runtime.LaunchedEffect(document.crop) {
            if (!cropMode) {
                viewportZoom = 1f
                viewportPan = Offset.Zero
            }
        }

        Box(
            modifier = Modifier
                .width(targetWidth)
                .height(targetHeight)
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0xFFE7EAEE))
                .onSizeChanged { boxSize = it }
                .pointerInput(cropMode, image.width, image.height) {
                    if (!cropMode) return@pointerInput
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val startMapping = latestMapping
                        var frame = cropFrameRect ?: startMapping.rectToScreen(latestDocument.crop)
                        cropFrameRect = frame
                        var cropDragHandle = hitCropHandle(
                            crop = frame,
                            point = down.position,
                            tolerance = 52.dp.toPx()
                        )
                        dragHandle = cropDragHandle
                        draftCrop = latestDocument.crop
                        draftDocument = null

                        var lastCentroid: Offset? = null
                        var lastDistance: Float? = null
                        var gestureZoom = cropZoom
                        var gesturePan = cropPan
                        var pendingCrop = latestDocument.crop
                        var cropChanged = false

                        while (true) {
                            val event = awaitPointerEvent()
                            val pressed = event.changes.filter { it.pressed }
                            if (pressed.isEmpty()) break

                            if (pressed.size >= 2) {
                                val currentCentroid = pressed.map { it.position }.averageOffset()
                                val currentDistance = pressed.averageDistanceTo(currentCentroid).coerceAtLeast(1f)
                                val previousCentroid = lastCentroid
                                val previousDistance = lastDistance
                                lastCentroid = currentCentroid
                                lastDistance = currentDistance
                                cropDragHandle = DragHandle.None
                                dragHandle = DragHandle.None
                                if (previousCentroid == null || previousDistance == null) {
                                    gestureZoom = cropZoom
                                    gesturePan = cropPan
                                    pressed.forEach { it.consume() }
                                    continue
                                }
                                val zoomChange = (currentDistance / previousDistance).takeIf { it.isFinite() } ?: 1f
                                if (cropFrameRect == null) {
                                    cropFrameRect = frame
                                }
                                val baseScale = latestBaseScale
                                val baseTopLeft = latestBaseTopLeft
                                val oldTopLeft = baseTopLeft + gesturePan
                                val minZoom = minCropZoomFor(frame, image.width.toFloat(), image.height.toFloat(), baseScale)
                                val nextZoom = (gestureZoom * zoomChange).coerceIn(minZoom, MaxCropZoom)
                                val appliedZoomChange = if (gestureZoom > 0f) nextZoom / gestureZoom else 1f
                                val nextTopLeft = currentCentroid - (previousCentroid - oldTopLeft) * appliedZoomChange
                                val nextPan = nextTopLeft - baseTopLeft
                                gestureZoom = nextZoom
                                gesturePan = nextPan
                                cropZoom = nextZoom
                                cropPan = nextPan
                                frame = cropFrameRect ?: frame
                                pendingCrop = startMapping.copyWith(
                                    scale = baseScale * nextZoom,
                                    imageTopLeft = baseTopLeft + nextPan
                                )
                                    .screenRectToImage(frame)
                                    .coerceToImage(image.width.toFloat(), image.height.toFloat(), 1f)
                                draftCrop = pendingCrop
                                cropChanged = true
                                pressed.forEach { it.consume() }
                            } else {
                                lastCentroid = null
                                lastDistance = null
                                if (cropDragHandle != DragHandle.None) {
                                    val change = pressed.first()
                                    val dragAmount = change.positionChange()
                                    if (dragAmount != Offset.Zero) {
                                        frame = frame.withDrag(
                                            cropDragHandle,
                                            dragAmount,
                                            size.width.toFloat(),
                                            size.height.toFloat()
                                        )
                                        cropFrameRect = frame
                                        pendingCrop = latestMapping.screenRectToImage(frame)
                                            .coerceToImage(image.width.toFloat(), image.height.toFloat(), 1f)
                                        draftCrop = pendingCrop
                                        cropChanged = true
                                    }
                                    change.consume()
                                }
                            }
                        }

                        if (cropChanged) {
                            onCommit(latestDocument.copy(crop = pendingCrop))
                        }
                        cropZoom = 1f
                        cropPan = Offset.Zero
                        cropFrameRect = null
                        dragHandle = DragHandle.None
                        draftDocument = null
                    }
                }
                .pointerInput(tool) {
                    if (tool != EditorTool.Text) return@pointerInput
                    detectTapGestures { tap ->
                        val imagePoint = latestMapping.toImage(tap) ?: return@detectTapGestures
                        val text = latestDocument.findTextAt(imagePoint)
                        selectedTextId = text?.id ?: -1L
                        if (text == null) {
                            textDialogAt = imagePoint
                        }
                    }
                }
                .pointerInput(tool, color, strokeWidth, image.width, image.height) {
                    if (tool == EditorTool.Crop) return@pointerInput
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val gestureMapping = latestMapping
                        val startPoint = gestureMapping.toImage(down.position)
                        when (tool) {
                            EditorTool.Pen,
                            EditorTool.Highlighter -> if (startPoint != null) {
                                activeStroke = listOf(startPoint)
                            }
                            EditorTool.Mosaic,
                            EditorTool.Eraser -> if (startPoint != null) {
                                activeMosaic = listOf(startPoint)
                            }
                            EditorTool.Text -> {
                                movingTextId = startPoint?.let { latestDocument.findTextAt(it)?.id } ?: -1L
                                selectedTextId = movingTextId
                                draftDocument = null
                            }
                            EditorTool.Crop -> Unit
                        }
                        val textTransformId = if (tool == EditorTool.Text && movingTextId == selectedTextId) {
                            movingTextId
                        } else {
                            -1L
                        }
                        var lastCentroid: Offset? = null
                        var lastDistance: Float? = null
                        var lastAngle: Float? = null
                        var gestureZoom = latestViewportZoom
                        var gesturePan = latestViewportPan
                        val baseScale = latestBaseScale
                        val baseTopLeft = latestBaseTopLeft
                        var viewportChanged = false
                        var dragPastSlop = false
                        var hadDrawDrag = false
                        while (true) {
                            val event = awaitPointerEvent()
                            val pressed = event.changes.filter { it.pressed }
                            if (pressed.isEmpty()) break
                            if (pressed.size >= 2) {
                                interactionBlocked = true
                                activeStroke = emptyList()
                                activeMosaic = emptyList()
                                movingTextId = -1L
                                val currentCentroid = pressed.map { it.position }.averageOffset()
                                val currentDistance = pressed.averageDistanceTo(currentCentroid).coerceAtLeast(1f)
                                val currentAngle = pressed.angleBetweenFirstPair()
                                val previousCentroid = lastCentroid
                                val previousDistance = lastDistance
                                val previousAngle = lastAngle
                                lastCentroid = currentCentroid
                                lastDistance = currentDistance
                                lastAngle = currentAngle
                                if (previousCentroid == null || previousDistance == null) {
                                    gestureZoom = latestViewportZoom
                                    gesturePan = latestViewportPan
                                    pressed.forEach { it.consume() }
                                    continue
                                }
                                val zoomChange = (currentDistance / previousDistance).takeIf { it.isFinite() } ?: 1f
                                if (textTransformId >= 0L && previousAngle != null) {
                                    val transformed = latestDocument.copy(
                                        texts = latestDocument.texts.map { mark ->
                                            if (mark.id == textTransformId) {
                                                mark.copy(
                                                    size = (mark.size * zoomChange).coerceIn(18f, 180f),
                                                    rotation = mark.rotation + angleDelta(previousAngle, currentAngle)
                                                )
                                            } else {
                                                mark
                                            }
                                        }
                                    )
                                    onCommit(transformed)
                                    pressed.forEach { it.consume() }
                                    continue
                                }
                                val oldTopLeft = baseTopLeft + gesturePan
                                val minZoom = minViewportZoom(baseScale, latestBoxSize, image.width.toFloat(), image.height.toFloat())
                                val nextZoom = (gestureZoom * zoomChange).coerceIn(minZoom, MaxViewportZoom)
                                val appliedZoomChange = if (gestureZoom > 0f) nextZoom / gestureZoom else 1f
                                val nextTopLeft = currentCentroid - (previousCentroid - oldTopLeft) * appliedZoomChange
                                val nextPan = nextTopLeft - baseTopLeft
                                gestureZoom = nextZoom
                                gesturePan = nextPan
                                viewportZoom = nextZoom
                                viewportPan = nextPan
                                viewportChanged = true
                                pressed.forEach { it.consume() }
                            } else {
                                lastCentroid = null
                                lastDistance = null
                                val change = pressed.first()
                                if (!dragPastSlop) {
                                    if (change.positionChange().getDistance() > viewConfiguration.touchSlop) {
                                        dragPastSlop = true
                                    }
                                }
                                if (interactionBlocked) {
                                    change.consume()
                                    continue
                                }
                                if (dragPastSlop) {
                                    val currentMapping = latestMapping
                                    val imagePoint = currentMapping.toImage(change.position)
                                    val imageDelta = currentMapping.deltaToImage(change.positionChange())
                                    when (tool) {
                                        EditorTool.Pen,
                                        EditorTool.Highlighter -> if (imagePoint != null) {
                                            hadDrawDrag = true
                                            activeStroke = if (activeStroke.isEmpty()) listOf(imagePoint) else activeStroke + imagePoint
                                        }
                                        EditorTool.Mosaic,
                                        EditorTool.Eraser -> if (imagePoint != null) {
                                            hadDrawDrag = true
                                            activeMosaic = if (activeMosaic.isEmpty()) listOf(imagePoint) else activeMosaic + imagePoint
                                        }
                                        EditorTool.Text -> if (movingTextId >= 0) {
                                            val moved = latestDocument.copy(
                                                texts = latestDocument.texts.map {
                                                    if (it.id == movingTextId) it.copy(position = it.position + imageDelta) else it
                                                }
                                            )
                                            onCommit(moved)
                                        }
                                        EditorTool.Crop -> Unit
                                    }
                                    change.consume()
                                }
                            }
                        }

                        if (!viewportChanged) {
                            interactionBlocked = false
                        }
                        if (interactionBlocked) {
                            activeStroke = emptyList()
                            activeMosaic = emptyList()
                            movingTextId = -1L
                            interactionBlocked = false
                            return@awaitEachGesture
                        }
                        when (tool) {
                            EditorTool.Pen -> {
                                if (activeStroke.size > 1) {
                                    onCommit(latestDocument.copy(penStrokes = latestDocument.penStrokes + StrokeMark(activeStroke, color, strokeWidth)))
                                }
                                activeStroke = emptyList()
                            }
                            EditorTool.Highlighter -> {
                                if (activeStroke.size > 1) {
                                    onCommit(latestDocument.copy(highlighterStrokes = latestDocument.highlighterStrokes + StrokeMark(activeStroke, color, strokeWidth * 1.8f, 0.38f)))
                                }
                                activeStroke = emptyList()
                            }
                            EditorTool.Mosaic -> {
                                if (hadDrawDrag && activeMosaic.isNotEmpty()) {
                                    onCommit(latestDocument.copy(mosaicMarks = latestDocument.mosaicMarks + MosaicMark(activeMosaic, strokeWidth * 2f)))
                                }
                                activeMosaic = emptyList()
                            }
                            EditorTool.Eraser -> {
                                if (hadDrawDrag && activeMosaic.isNotEmpty()) {
                                    onCommit(latestDocument.eraseStrokes(activeMosaic, strokeWidth * 2.4f))
                                }
                                activeMosaic = emptyList()
                            }
                            EditorTool.Text -> {
                                movingTextId = -1L
                                draftDocument = null
                            }
                            EditorTool.Crop -> Unit
                        }
                    }
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawImage(
                    image = imageBitmap,
                    dstOffset = IntOffset(
                        mapping.imageTopLeft.x.roundToInt(),
                        mapping.imageTopLeft.y.roundToInt()
                    ),
                    dstSize = IntSize(
                        mapping.imageScreenSize.width.roundToInt(),
                        mapping.imageScreenSize.height.roundToInt()
                    )
                )
                drawEditorOverlay(
                    source = image,
                    mapping = mapping,
                    document = displayDocument,
                    tool = tool,
                    selectedTextId = selectedTextId,
                    activeStroke = activeStroke,
                    activeMosaic = activeMosaic,
                    activeColor = color,
                    activeWidth = strokeWidth,
                    cropColor = cropColor,
                    cropHandleColor = cropHandleColor,
                    cropHandleStrokeColor = cropHandleStrokeColor,
                    cropFrameOverride = cropFrameRect
                )
            }
            if (tool == EditorTool.Text && selectedTextId >= 0) {
                val selected = displayDocument.texts.firstOrNull { it.id == selectedTextId }
                if (selected != null) {
                    val selectedPoint = mapping.toScreen(selected.position)
                    val xOffset = with(density) { 56.dp.toPx() }
                    val yOffset = with(density) { 56.dp.toPx() }
                    TextActionBar(
                        modifier = Modifier.offset {
                            IntOffset(
                                x = (selectedPoint.x - xOffset).roundToInt(),
                                y = (selectedPoint.y - mapping.strokeToScreen(selected.size) - yOffset).roundToInt()
                            )
                        },
                        onEdit = { editingText = selected },
                        onDelete = {
                            selectedTextId = -1L
                            onCommit(latestDocument.copy(texts = latestDocument.texts.filterNot { it.id == selected.id }))
                        }
                    )
                }
            }
        }
    }

    textDialogAt?.let { position ->
        AddTextDialog(
            color = color,
            onDismiss = { textDialogAt = null },
            onAdd = { text ->
                val mark = TextMark(System.nanoTime(), text, position, color, 52f)
                onCommit(latestDocument.copy(texts = latestDocument.texts + mark))
                textDialogAt = null
            }
        )
    }

    editingText?.let { mark ->
        EditTextDialog(
            mark = mark,
            onDismiss = { editingText = null },
            onSave = { text ->
                onCommit(latestDocument.copy(texts = latestDocument.texts.map { if (it.id == mark.id) it.copy(text = text) else it }))
                editingText = null
            },
            onDelete = {
                selectedTextId = -1L
                onCommit(latestDocument.copy(texts = latestDocument.texts.filterNot { it.id == mark.id }))
                editingText = null
            }
        )
    }
}

@Composable
private fun TextActionBar(
    modifier: Modifier = Modifier,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    Row(modifier = modifier) {
        FilledTonalIconButton(onClick = onEdit) {
            Icon(Icons.Rounded.Edit, contentDescription = stringResource(R.string.edit_text_title))
        }
        FilledTonalIconButton(onClick = onDelete) {
            Icon(Icons.Rounded.Delete, contentDescription = stringResource(R.string.delete))
        }
    }
}

private data class MappingTarget(
    val scale: Float,
    val imageTopLeft: Offset
) {
    companion object {
        operator fun invoke(
            size: IntSize,
            imageWidth: Float,
            imageHeight: Float,
            focus: Rect
        ): MappingTarget {
            if (size.width <= 0 || size.height <= 0 || imageWidth <= 0f || imageHeight <= 0f) {
                return MappingTarget(scale = 1f, imageTopLeft = Offset.Zero)
            }
            val fullFitScale = min(
                if (imageWidth == 0f) 1f else size.width / imageWidth,
                if (imageHeight == 0f) 1f else size.height / imageHeight
            )
            val safeFocus = focus.coerceToImage(imageWidth, imageHeight, 1f)
            val focusFitScale = min(
                if (safeFocus.width == 0f) fullFitScale else size.width / safeFocus.width,
                if (safeFocus.height == 0f) fullFitScale else size.height / safeFocus.height
            ) * CropFocusFillFraction
            val scale = focusFitScale
                .coerceAtLeast(fullFitScale)
                .coerceAtMost(fullFitScale * MaxFocusedCropScale)
            return MappingTarget(
                scale = scale,
                imageTopLeft = Offset(
                    size.width / 2f - safeFocus.center.x * scale,
                    size.height / 2f - safeFocus.center.y * scale
                )
            )
        }
    }
}

private fun minCropZoomFor(
    frame: Rect,
    imageWidth: Float,
    imageHeight: Float,
    baseScale: Float
): Float {
    if (imageWidth <= 0f || imageHeight <= 0f || baseScale <= 0f) return 1f
    val absoluteScale = max(frame.width / imageWidth, frame.height / imageHeight)
    return (absoluteScale / baseScale)
        .takeIf { it.isFinite() }
        ?.coerceIn(0.05f, 1f)
        ?: 1f
}

private fun minViewportZoom(
    baseScale: Float,
    size: IntSize,
    imageWidth: Float,
    imageHeight: Float
): Float {
    if (baseScale <= 0f) return 1f
    val fullScale = fullImageFitScale(size, imageWidth, imageHeight)
    return (fullScale / baseScale)
        .takeIf { it.isFinite() }
        ?.coerceIn(0.05f, 1f)
        ?: 1f
}

private fun fullImageFitScale(size: IntSize, imageWidth: Float, imageHeight: Float): Float {
    if (size.width <= 0 || size.height <= 0 || imageWidth <= 0f || imageHeight <= 0f) return 1f
    return min(size.width / imageWidth, size.height / imageHeight)
}

private fun List<androidx.compose.ui.input.pointer.PointerInputChange>.angleBetweenFirstPair(): Float {
    if (size < 2) return 0f
    val first = this[0].position
    val second = this[1].position
    return atan2(second.y - first.y, second.x - first.x) * 57.29578f
}

private fun angleDelta(previous: Float, current: Float): Float {
    var delta = current - previous
    while (delta > 180f) delta -= 360f
    while (delta < -180f) delta += 360f
    return delta
}

private class ImageMapping(
    private val size: IntSize,
    private val imageWidth: Float,
    private val imageHeight: Float,
    val scale: Float,
    val imageTopLeft: Offset
) {
    val imageScreenSize: Size

    init {
        imageScreenSize = Size(imageWidth * scale, imageHeight * scale)
    }

    fun toImage(point: Offset): Offset? {
        if (scale <= 0f) return null
        val x = (point.x - imageTopLeft.x) / scale
        val y = (point.y - imageTopLeft.y) / scale
        if (x !in 0f..imageWidth || y !in 0f..imageHeight) return null
        return Offset(x, y)
    }

    fun screenRectToImage(rect: Rect): Rect {
        val topLeft = toImage(rect.topLeft) ?: Offset.Zero
        val bottomRight = toImage(rect.bottomRight) ?: Offset(imageWidth, imageHeight)
        return Rect(topLeft, bottomRight)
    }

    fun copyWith(scale: Float, imageTopLeft: Offset): ImageMapping {
        return ImageMapping(size, imageWidth, imageHeight, scale, imageTopLeft)
    }

    fun toScreen(point: Offset): Offset = Offset(point.x * scale + imageTopLeft.x, point.y * scale + imageTopLeft.y)

    fun rectToScreen(rect: Rect): Rect {
        val topLeft = toScreen(Offset(rect.left, rect.top))
        val bottomRight = toScreen(Offset(rect.right, rect.bottom))
        return Rect(topLeft, bottomRight)
    }

    fun deltaToImage(delta: Offset): Offset = if (scale <= 0f) Offset.Zero else Offset(delta.x / scale, delta.y / scale)

    fun strokeToScreen(value: Float): Float = value * scale

    fun screenDistanceToImage(value: Float): Float = if (scale <= 0f) value else value / scale
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawEditorOverlay(
    source: Bitmap,
    mapping: ImageMapping,
    document: EditorDocument,
    tool: EditorTool,
    selectedTextId: Long,
    activeStroke: List<Offset>,
    activeMosaic: List<Offset>,
    activeColor: Color,
    activeWidth: Float,
    cropColor: Color,
    cropHandleColor: Color,
    cropHandleStrokeColor: Color,
    cropFrameOverride: Rect? = null
) {
    document.mosaicMarks.forEach { mark ->
        drawMosaicPreview(source, mapping, mark.points, mark.width)
    }
    document.highlighterStrokes.forEach { drawStrokePreview(mapping, it) }
    document.penStrokes.forEach { drawStrokePreview(mapping, it) }
    document.texts.forEach { mark ->
        val point = mapping.toScreen(mark.position)
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = mark.color.toArgb()
            textSize = mapping.strokeToScreen(mark.size)
            typeface = android.graphics.Typeface.create(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD)
            setShadowLayer(3.dp.toPx(), 0f, 1.dp.toPx(), android.graphics.Color.argb(120, 0, 0, 0))
        }
        drawContext.canvas.nativeCanvas.save()
        drawContext.canvas.nativeCanvas.rotate(mark.rotation, point.x, point.y)
        drawContext.canvas.nativeCanvas.drawText(mark.text, point.x, point.y, paint)
        drawContext.canvas.nativeCanvas.restore()
        if (mark.id == selectedTextId && tool == EditorTool.Text) {
            val bounds = mark.screenBounds(mapping)
            drawRoundRect(
                color = cropColor,
                topLeft = bounds.topLeft,
                size = bounds.size,
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(10.dp.toPx(), 10.dp.toPx()),
                style = Stroke(width = 2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(10.dp.toPx(), 8.dp.toPx())))
            )
        }
    }
    if (activeStroke.size > 1) {
        drawStrokePreview(
            mapping,
            StrokeMark(
                activeStroke,
                activeColor,
                if (tool == EditorTool.Highlighter) activeWidth * 1.8f else activeWidth,
                if (tool == EditorTool.Highlighter) 0.38f else 1f
            )
        )
    }
    activeMosaic.forEach {
        if (tool == EditorTool.Eraser) {
            drawCircle(Color.White.copy(alpha = 0.72f), radius = mapping.strokeToScreen(activeWidth), center = mapping.toScreen(it))
        }
    }
    if (tool == EditorTool.Mosaic && activeMosaic.isNotEmpty()) {
        drawMosaicPreview(source, mapping, activeMosaic, activeWidth * 2f)
    }

    val crop = cropFrameOverride ?: mapping.rectToScreen(document.crop)
    val mask = Color(0x66000000)
    drawRect(mask, topLeft = Offset.Zero, size = Size(size.width, crop.top.coerceAtLeast(0f)))
    drawRect(mask, topLeft = Offset(0f, crop.bottom), size = Size(size.width, (size.height - crop.bottom).coerceAtLeast(0f)))
    drawRect(mask, topLeft = Offset(0f, crop.top), size = Size(crop.left.coerceAtLeast(0f), crop.height))
    drawRect(mask, topLeft = Offset(crop.right, crop.top), size = Size((size.width - crop.right).coerceAtLeast(0f), crop.height))

    val cornerRadius = 14.dp.toPx().coerceAtMost(min(crop.width, crop.height) / 5f)
    drawRoundRect(
        color = Color.White.copy(alpha = 0.92f),
        topLeft = crop.topLeft,
        size = crop.size,
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(cornerRadius, cornerRadius),
        style = Stroke(width = 5.dp.toPx())
    )
    drawRoundRect(
        color = cropColor,
        topLeft = crop.topLeft,
        size = crop.size,
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(cornerRadius, cornerRadius),
        style = Stroke(width = 3.dp.toPx())
    )
    if (tool == EditorTool.Crop) {
        val gridColor = Color.White.copy(alpha = 0.38f)
        val gridWidth = 1.dp.toPx()
        val gridPathEffect = PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 8.dp.toPx()))
        listOf(crop.left + crop.width / 3f, crop.left + crop.width * 2f / 3f).forEach { x ->
            drawLine(gridColor, Offset(x, crop.top), Offset(x, crop.bottom), strokeWidth = gridWidth, pathEffect = gridPathEffect)
        }
        listOf(crop.top + crop.height / 3f, crop.top + crop.height * 2f / 3f).forEach { y ->
            drawLine(gridColor, Offset(crop.left, y), Offset(crop.right, y), strokeWidth = gridWidth, pathEffect = gridPathEffect)
        }

        val sideHandleWidth = 34.dp.toPx()
        val sideHandleHeight = 7.dp.toPx()
        val cornerHandleRadius = 10.dp.toPx()
        val strokeWidth = 2.dp.toPx()
        fun drawRoundHandle(center: Offset, width: Float, height: Float) {
            val topLeft = Offset(center.x - width / 2f, center.y - height / 2f)
            drawRoundRect(
                color = cropHandleColor,
                topLeft = topLeft,
                size = Size(width, height),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(height / 2f, height / 2f)
            )
            drawRoundRect(
                color = cropHandleStrokeColor.copy(alpha = 0.9f),
                topLeft = topLeft,
                size = Size(width, height),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(height / 2f, height / 2f),
                style = Stroke(width = strokeWidth)
            )
        }
        fun drawCornerHandle(center: Offset) {
            drawCircle(cropHandleColor, radius = cornerHandleRadius, center = center)
            drawCircle(cropHandleStrokeColor.copy(alpha = 0.9f), radius = cornerHandleRadius, center = center, style = Stroke(width = strokeWidth))
        }
        drawCornerHandle(crop.topLeft)
        drawRoundHandle(Offset(crop.center.x, crop.top), sideHandleWidth, sideHandleHeight)
        drawCornerHandle(crop.topRight)
        drawRoundHandle(Offset(crop.right, crop.center.y), sideHandleHeight, sideHandleWidth)
        drawCornerHandle(crop.bottomRight)
        drawRoundHandle(Offset(crop.center.x, crop.bottom), sideHandleWidth, sideHandleHeight)
        drawCornerHandle(crop.bottomLeft)
        drawRoundHandle(Offset(crop.left, crop.center.y), sideHandleHeight, sideHandleWidth)
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawMosaicPreview(
    source: Bitmap,
    mapping: ImageMapping,
    points: List<Offset>,
    width: Float
) {
    forEachMosaicBlock(source.width, source.height, points, width) { left, top, right, bottom, sampleX, sampleY ->
        val topLeft = mapping.toScreen(Offset(left.toFloat(), top.toFloat()))
        val bottomRight = mapping.toScreen(Offset(right.toFloat(), bottom.toFloat()))
        drawRect(
            color = Color(source.getPixel(sampleX, sampleY)),
            topLeft = topLeft,
            size = Size(
                width = (bottomRight.x - topLeft.x).coerceAtLeast(1f),
                height = (bottomRight.y - topLeft.y).coerceAtLeast(1f)
            )
        )
    }
}

private fun EditorDocument.findTextAt(point: Offset): TextMark? {
    return texts.lastOrNull { mark ->
        val width = (mark.text.length.coerceAtLeast(1) * mark.size * 0.62f).coerceAtLeast(64f)
        val height = mark.size * 1.35f
        point.x in (mark.position.x - 24f)..(mark.position.x + width + 24f) &&
            point.y in (mark.position.y - height - 24f)..(mark.position.y + 24f)
    }
}

private fun TextMark.screenBounds(mapping: ImageMapping): Rect {
    val topLeft = mapping.toScreen(Offset(position.x, position.y - size * 1.2f))
    val bottomRight = mapping.toScreen(Offset(position.x + (text.length.coerceAtLeast(1) * size * 0.62f), position.y + size * 0.25f))
    return Rect(topLeft, bottomRight).inflate(10f)
}

private fun Rect.inflate(value: Float): Rect = Rect(left - value, top - value, right + value, bottom + value)

private fun EditorDocument.eraseStrokes(points: List<Offset>, radius: Float): EditorDocument {
    return copy(
        penStrokes = penStrokes.flatMap { it.erasedBy(points, radius) },
        highlighterStrokes = highlighterStrokes.flatMap { it.erasedBy(points, radius) }
    )
}

private fun StrokeMark.erasedBy(eraserPoints: List<Offset>, radius: Float): List<StrokeMark> {
    val segments = mutableListOf<StrokeMark>()
    val current = mutableListOf<Offset>()
    points.forEach { strokePoint ->
        val erased = eraserPoints.any { eraserPoint -> strokePoint.distanceTo(eraserPoint) <= radius }
        if (erased) {
            if (current.size > 1) {
                segments += copy(points = current.toList())
            }
            current.clear()
        } else {
            current += strokePoint
        }
    }
    if (current.size > 1) {
        segments += copy(points = current.toList())
    }
    return segments
}

private fun Offset.distanceTo(other: Offset): Float {
    val dx = x - other.x
    val dy = y - other.y
    return sqrt(dx * dx + dy * dy)
}

private fun List<Offset>.averageOffset(): Offset {
    if (isEmpty()) return Offset.Zero
    val sum = fold(Offset.Zero) { acc, offset -> acc + offset }
    return Offset(sum.x / size, sum.y / size)
}

private fun List<androidx.compose.ui.input.pointer.PointerInputChange>.averageDistanceTo(center: Offset): Float {
    if (isEmpty()) return 0f
    return map { it.position.distanceTo(center) }.average().toFloat()
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawStrokePreview(
    mapping: ImageMapping,
    stroke: StrokeMark
) {
    if (stroke.points.size < 2) return
    val path = androidx.compose.ui.graphics.Path().apply {
        val first = mapping.toScreen(stroke.points.first())
        moveTo(first.x, first.y)
        stroke.points.drop(1).forEach {
            val point = mapping.toScreen(it)
            lineTo(point.x, point.y)
        }
    }
    drawPath(
        path = path,
        color = stroke.color.copy(alpha = stroke.alpha),
        style = Stroke(
            width = mapping.strokeToScreen(stroke.width),
            cap = androidx.compose.ui.graphics.StrokeCap.Round,
            join = androidx.compose.ui.graphics.StrokeJoin.Round
        )
    )
}

private fun hitCropHandle(crop: Rect, point: Offset, tolerance: Float): DragHandle {
    fun nearCorner(corner: Offset) = abs(point.x - corner.x) <= tolerance && abs(point.y - corner.y) <= tolerance
    when {
        nearCorner(crop.topLeft) -> return DragHandle.TopLeft
        nearCorner(crop.topRight) -> return DragHandle.TopRight
        nearCorner(crop.bottomRight) -> return DragHandle.BottomRight
        nearCorner(crop.bottomLeft) -> return DragHandle.BottomLeft
    }
    val insideHorizontalRange = point.x in (crop.left - tolerance)..(crop.right + tolerance)
    val insideVerticalRange = point.y in (crop.top - tolerance)..(crop.bottom + tolerance)
    when {
        insideHorizontalRange && abs(point.y - crop.top) <= tolerance -> return DragHandle.Top
        insideHorizontalRange && abs(point.y - crop.bottom) <= tolerance -> return DragHandle.Bottom
        insideVerticalRange && abs(point.x - crop.left) <= tolerance -> return DragHandle.Left
        insideVerticalRange && abs(point.x - crop.right) <= tolerance -> return DragHandle.Right
    }
    return if (crop.contains(point)) DragHandle.Move else DragHandle.None
}

@Composable
private fun AddTextDialog(
    color: Color,
    onDismiss: () -> Unit,
    onAdd: (String) -> Unit
) {
    var value by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.FormatColorText, contentDescription = null, tint = color) },
        title = { Text(stringResource(R.string.add_text_title)) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                singleLine = true,
                label = { Text(stringResource(R.string.text_label)) }
            )
        },
        confirmButton = {
            Button(onClick = { if (value.isNotBlank()) onAdd(value.trim()) }) {
                Text(stringResource(R.string.add))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}

@Composable
private fun EditTextDialog(
    mark: TextMark,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
    onDelete: () -> Unit
) {
    var value by rememberSaveable(mark.id) { mutableStateOf(mark.text) }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.Edit, contentDescription = null, tint = mark.color) },
        title = { Text(stringResource(R.string.edit_text_title)) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                singleLine = true,
                label = { Text(stringResource(R.string.text_label)) }
            )
        },
        confirmButton = {
            Button(onClick = { if (value.isNotBlank()) onSave(value.trim()) }) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDelete) {
                Icon(Icons.Rounded.Delete, contentDescription = null)
                Text(stringResource(R.string.delete))
            }
        }
    )
}
