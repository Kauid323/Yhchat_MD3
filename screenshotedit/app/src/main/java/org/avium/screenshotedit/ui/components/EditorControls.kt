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

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.AutoFixOff
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.BorderColor
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.FormatPaint
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.avium.screenshotedit.R
import org.avium.screenshotedit.model.EditorTool
import org.avium.screenshotedit.ui.theme.ScreenshotEditTheme

internal val EditorColors = listOf(
    Color(0xFF00A7F7),
    Color(0xFFFF4D4D),
    Color(0xFFFFC107),
    Color(0xFF39B36E),
    Color(0xFF222222),
    Color.White
)

@Composable
internal fun EditorTopBar(
    canUndo: Boolean,
    canRedo: Boolean,
    saving: Boolean,
    showDelete: Boolean = true,
    onClose: () -> Unit,
    onDelete: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onShare: () -> Unit,
    onDone: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.cd_back))
            }
            if (showDelete) {
                FilledTonalIconButton(onClick = onDelete, enabled = !saving) {
                    Icon(Icons.Rounded.Delete, contentDescription = stringResource(R.string.cd_delete))
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onUndo, enabled = canUndo) {
                Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = stringResource(R.string.cd_undo))
            }
            IconButton(onClick = onRedo, enabled = canRedo) {
                Icon(Icons.AutoMirrored.Rounded.Redo, contentDescription = stringResource(R.string.cd_redo))
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onShare, enabled = !saving) {
                Icon(Icons.Rounded.Share, contentDescription = stringResource(R.string.cd_share))
            }
            FilledIconButton(onClick = onDone, enabled = !saving) {
                Icon(Icons.Rounded.Check, contentDescription = stringResource(R.string.cd_done))
            }
        }
    }
}

@Composable
internal fun EditorBottomBar(
    tool: EditorTool,
    color: Color,
    strokeWidth: Float,
    onToolChange: (EditorTool) -> Unit,
    onColorChange: (Color) -> Unit,
    onWidthChange: (Float) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        AnimatedVisibility(tool != EditorTool.Crop) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (tool != EditorTool.Mosaic) {
                    ColorStrip(color = color, onColorChange = onColorChange)
                }
                if (tool != EditorTool.Text && tool != EditorTool.Crop) {
                    val sliderState = remember { SliderState(strokeWidth, trackRange = 4f..64f) }
                    sliderState.value = strokeWidth
                    Slider(
                        state = sliderState,
                        onValueChange = onWidthChange,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 28.dp)
                    )
                }
            }
        }
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(30.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            ToolbarButton(Icons.Rounded.Palette, stringResource(R.string.tool_color), selected = false) {
                val currentIndex = EditorColors.indexOf(color).takeIf { it >= 0 } ?: 0
                onColorChange(EditorColors[(currentIndex + 1) % EditorColors.size])
            }
            ToolbarButton(Icons.Rounded.Crop, stringResource(R.string.tool_crop), tool == EditorTool.Crop) { onToolChange(EditorTool.Crop) }
            ToolbarButton(Icons.Rounded.Draw, stringResource(R.string.tool_pen), tool == EditorTool.Pen) { onToolChange(EditorTool.Pen) }
            ToolbarButton(Icons.Rounded.BorderColor, stringResource(R.string.tool_highlighter), tool == EditorTool.Highlighter) { onToolChange(EditorTool.Highlighter) }
            ToolbarButton(Icons.Rounded.BlurOn, stringResource(R.string.tool_mosaic), tool == EditorTool.Mosaic) { onToolChange(EditorTool.Mosaic) }
            ToolbarButton(Icons.Rounded.AutoFixOff, stringResource(R.string.tool_eraser), tool == EditorTool.Eraser) { onToolChange(EditorTool.Eraser) }
            ToolbarButton(Icons.Rounded.TextFields, stringResource(R.string.tool_text), tool == EditorTool.Text) { onToolChange(EditorTool.Text) }
        }
    }
}

@Composable
private fun ToolbarButton(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val scale by animateFloatAsState(if (selected) 1.08f else 1f, label = "toolScale")
    IconButton(
        onClick = onClick,
        modifier = Modifier.graphicsLayer(scaleX = scale, scaleY = scale),
        colors = if (selected) {
            IconButtonDefaults.iconButtonColors(
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
            )
        } else {
            IconButtonDefaults.iconButtonColors()
        }
    ) {
        Icon(icon, contentDescription = label)
    }
}

@Composable
private fun ColorStrip(color: Color, onColorChange: (Color) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        EditorColors.forEach { item ->
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(item)
                    .border(
                        width = if (item == color) 4.dp else 1.dp,
                        color = if (item == color) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                        shape = CircleShape
                    )
                    .pointerInput(item) {
                        detectTapGestures { onColorChange(item) }
                    }
            )
        }
    }
}

@Composable
internal fun ImportState(error: String?, onPick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(86.dp)
                .clip(RoundedCornerShape(26.dp))
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(42.dp))
        }
        Spacer(Modifier.height(18.dp))
        Text(stringResource(R.string.import_title), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(
            stringResource(R.string.import_subtitle),
            modifier = Modifier.padding(top = 6.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(22.dp))
        Button(onClick = onPick, contentPadding = PaddingValues(horizontal = 22.dp, vertical = 14.dp)) {
            Icon(Icons.Rounded.Image, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.pick_image))
        }
        if (error != null) {
            Spacer(Modifier.height(14.dp))
            Text(error, color = MaterialTheme.colorScheme.error)
        }
    }
}

@Composable
internal fun LoadingState() {
    AssistChip(
        onClick = {},
        label = { Text(stringResource(R.string.loading_image)) },
        leadingIcon = { Icon(Icons.Rounded.FormatPaint, contentDescription = null) }
    )
}

@Composable
internal fun ErrorBanner(message: String, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.errorContainer)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(message, color = MaterialTheme.colorScheme.onErrorContainer, fontSize = 14.sp)
        IconButton(onClick = onDismiss, modifier = Modifier.size(34.dp)) {
            Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.cd_close), tint = MaterialTheme.colorScheme.onErrorContainer)
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun ImportPreview() {
    ScreenshotEditTheme {
        ImportState(error = null, onPick = {})
    }
}
