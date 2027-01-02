package com.yhchat.canary.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider

// The article and the preview live in different windows. Compare screen coordinates, not root offsets.
private fun previewOrigin(source: LayoutCoordinates?, target: LayoutCoordinates): Rect? {
    if (source == null || !source.isAttached || !target.isAttached) return null
    val from = source.localToScreen(Offset.Zero)
    val to = target.localToScreen(Offset.Zero)
    if (!from.isSpecified || !to.isSpecified) return null
    val delta = from - to
    val bounds = Rect(delta.x, delta.y, delta.x + source.size.width, delta.y + source.size.height)
    val visible = bounds.intersect(Rect(0f, 0f, target.size.width.toFloat(), target.size.height.toFloat()))
    return visible.takeUnless { it.isEmpty }
}

@Composable
internal fun CodePreviewScreen(
    source: LayoutCoordinates?, title: String, language: String?, content: AnnotatedString,
    selectable: Boolean, copied: Boolean, onCopy: () -> Unit, onClosed: () -> Unit
) {
    var closing by remember { mutableStateOf(false) }
    val close = { closing = true }
    Dialog(onDismissRequest = close, properties = DialogProperties(
        usePlatformDefaultWidth = false, decorFitsSystemWindows = false, dismissOnClickOutside = false
    )) {
        val view = LocalView.current
        DisposableEffect(view) {
            val window = (view.parent as? DialogWindowProvider)?.window
            window?.setDimAmount(0f)
            window?.setWindowAnimations(0)
            onDispose { }
        }
        val progress = remember { Animatable(0f) }
        var origin by remember { mutableStateOf<Rect?>(null) }
        var laidOut by remember { mutableStateOf(false) }
        LaunchedEffect(laidOut, closing) {
            if (closing) {
                progress.animateTo(0f, tween(230))
                onClosed()
            } else if (laidOut) progress.animateTo(1f, tween(310))
        }
        Box(Modifier.fillMaxSize().onGloballyPositioned {
            origin = previewOrigin(source, it)
            laidOut = true
        }) {
            Box(Modifier.matchParentSize().graphicsLayer { alpha = progress.value * 0.32f }.background(Color.Black))
            Column(Modifier.fillMaxSize().graphicsLayer {
                val remaining = 1f - progress.value
                val rect = origin
                transformOrigin = TransformOrigin(0f, 0f)
                translationX = (rect?.left ?: 0f) * remaining
                translationY = (rect?.top ?: 0f) * remaining
                scaleX = 1f - remaining * (1f - (rect?.width ?: size.width) / size.width.coerceAtLeast(1f))
                scaleY = 1f - remaining * (1f - (rect?.height ?: size.height) / size.height.coerceAtLeast(1f))
                alpha = (progress.value * 4f).coerceAtMost(1f)
                shape = RoundedCornerShape((16f * remaining).dp)
                clip = true
            }.background(MaterialTheme.colorScheme.surfaceContainerLow).safeDrawingPadding()) {
                var fontSize by rememberSaveable { mutableIntStateOf(16) }
                Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer),
                    verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = close) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回文章") }
                    CodeLanguageIcon(language)
                    Text(title, Modifier.weight(1f).padding(horizontal = 8.dp), maxLines = 1,
                        overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                    IconButton(onClick = { fontSize-- }, enabled = fontSize > 10) {
                        Icon(Icons.Default.Remove, "缩小字号")
                    }
                    Text("$fontSize", style = MaterialTheme.typography.labelLarge)
                    IconButton(onClick = { fontSize++ }, enabled = fontSize < 32) {
                        Icon(Icons.Default.Add, "放大字号")
                    }
                    IconButton(onClick = onCopy) {
                        Icon(if (copied) Icons.Default.Check else Icons.Default.ContentCopy,
                            if (copied) "已复制" else "复制全部代码")
                    }
                }
                HorizontalDivider()
                Box(Modifier.fillMaxSize().clipToBounds().verticalScroll(rememberScrollState())
                    .horizontalScroll(rememberScrollState()).padding(16.dp)) {
                    val code: @Composable () -> Unit = {
                        Text(content, softWrap = false, color = MaterialTheme.colorScheme.onSurface,
                            fontFamily = FontFamily.Monospace, fontSize = fontSize.sp,
                            lineHeight = (fontSize * 1.55f).sp, letterSpacing = 0.sp)
                    }
                    if (selectable) SelectionContainer { code() } else code()
                }
            }
        }
    }
}
