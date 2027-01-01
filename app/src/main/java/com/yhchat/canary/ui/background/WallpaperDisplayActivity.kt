package com.yhchat.canary.ui.background

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.yhchat.canary.ui.base.BaseActivity
import com.yhchat.canary.ui.components.ControlledSlider
import com.yhchat.canary.ui.theme.YhchatCanaryTheme
import kotlin.math.max

class WallpaperDisplayActivity : BaseActivity() {
    companion object {
        private const val EXTRA_URL = "wallpaper_url"

        fun start(context: Context, wallpaperUrl: String) {
            context.startActivity(Intent(context, WallpaperDisplayActivity::class.java).apply {
                putExtra(EXTRA_URL, wallpaperUrl)
            })
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val url = intent.getStringExtra(EXTRA_URL)
        if (url.isNullOrBlank()) {
            finish()
            return
        }
        setContent {
            YhchatCanaryTheme {
                WallpaperDisplayScreen(url, onClose = { finish() })
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WallpaperDisplayScreen(wallpaperUrl: String, onClose: () -> Unit) {
    val context = LocalContext.current
    val storageKey = remember(wallpaperUrl) { wallpaperCropKey(wallpaperUrl) }
    val initial = remember(storageKey) { loadWallpaperCrop(context, storageKey) }
    var zoom by rememberSaveable(wallpaperUrl) { mutableFloatStateOf(initial.zoom) }
    var positionX by rememberSaveable(wallpaperUrl) { mutableFloatStateOf(initial.x) }
    var positionY by rememberSaveable(wallpaperUrl) { mutableFloatStateOf(initial.y) }
    var sourceSize by remember(wallpaperUrl) { mutableStateOf(Size.Zero) }
    var viewport by remember { mutableStateOf(IntSize.Zero) }
    var failed by remember(wallpaperUrl) { mutableStateOf(false) }
    var loaded by remember(wallpaperUrl) { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    val crop = WallpaperCrop(zoom, positionX, positionY)

    BoxWithConstraints(Modifier.fillMaxSize()) {
        // The preview fits the editor but retains the full window's aspect ratio.
        val windowAspect = (maxWidth / maxHeight).coerceAtLeast(0.1f)
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text("壁纸显示区域") },
                    navigationIcon = {
                        IconButton(onClick = onClose) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "取消并返回")
                        }
                    },
                    actions = {
                        TextButton(
                            enabled = loaded,
                            onClick = {
                                context.getSharedPreferences(WALLPAPER_CROP_PREFERENCES, Context.MODE_PRIVATE)
                                    .edit().putString(storageKey, crop.encode()).apply()
                                onClose()
                            }
                        ) { Text("保存") }
                    }
                )
            }
        ) { padding ->
            Column(
                Modifier.fillMaxSize().padding(padding).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("拖动图片调整位置，双指或滑块缩放。保存后应用到使用这张壁纸的聊天。", style = MaterialTheme.typography.bodySmall)
                BoxWithConstraints(
                    Modifier.fillMaxWidth().weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    val previewWidth = minOf(maxWidth, maxHeight * windowAspect)
                    Box(
                        Modifier.size(previewWidth, previewWidth / windowAspect)
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .border(1.dp, MaterialTheme.colorScheme.outline)
                            .onSizeChanged { viewport = it }
                            .pointerInput(sourceSize, viewport, loaded) {
                                if (!loaded || sourceSize.width <= 0f || sourceSize.height <= 0f || viewport.width <= 0 || viewport.height <= 0) return@pointerInput
                                detectTransformGestures { centroid, pan, gestureZoom, _ ->
                                    val oldZoom = zoom
                                    val newZoom = (oldZoom * gestureZoom).coerceIn(1f, 4f)
                                    val base = max(viewport.width / sourceSize.width, viewport.height / sourceSize.height)
                                    val oldWidth = sourceSize.width * base * oldZoom
                                    val oldHeight = sourceSize.height * base * oldZoom
                                    val newWidth = sourceSize.width * base * newZoom
                                    val newHeight = sourceSize.height * base * newZoom
                                    val ratio = newZoom / oldZoom
                                    val left = (-(oldWidth - viewport.width) * positionX - centroid.x) * ratio + centroid.x + pan.x
                                    val top = (-(oldHeight - viewport.height) * positionY - centroid.y) * ratio + centroid.y + pan.y
                                    positionX = if (newWidth - viewport.width > 0.5f) (-left / (newWidth - viewport.width)).coerceIn(0f, 1f) else 0.5f
                                    positionY = if (newHeight - viewport.height > 0.5f) (-top / (newHeight - viewport.height)).coerceIn(0f, 1f) else 0.5f
                                    zoom = newZoom
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        key(wallpaperUrl, retry) {
                            WallpaperImageContent(
                                wallpaperUrl = wallpaperUrl,
                                crop = crop,
                                modifier = Modifier.fillMaxSize(),
                                onLoading = { loaded = false; failed = false },
                                onSuccess = { size ->
                                    sourceSize = size
                                    loaded = size.width > 0f && size.height > 0f
                                    failed = !loaded
                                },
                                onError = { loaded = false; failed = true }
                            )
                        }
                        if (failed) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("图片加载失败", color = MaterialTheme.colorScheme.onSurfaceVariant)
                                TextButton(onClick = { retry++ }) { Text("重试") }
                            }
                        } else if (!loaded) {
                            CircularProgressIndicator()
                        }
                    }
                }
                Text("缩放：${(zoom * 100).toInt()}%", style = MaterialTheme.typography.labelLarge)
                ControlledSlider(value = zoom, onValueChange = { zoom = it }, valueRange = 1f..4f, enabled = loaded)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = { zoom = 1f; positionX = 0.5f; positionY = 0.5f }) { Text("重置为居中") }
                    TextButton(onClick = onClose) { Text("取消") }
                }
                Text("仅调整本机显示；横屏或分屏时会按窗口比例重新适配。", style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}
