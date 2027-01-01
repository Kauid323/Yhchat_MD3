@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class
)

package com.yhchat.canary.ui.settings

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import com.yhchat.canary.ui.components.ControlledSlider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.yhchat.canary.data.local.AvatarFrameResource
import com.yhchat.canary.data.local.AvatarFrameStore
import com.yhchat.canary.ui.base.BaseActivity
import com.yhchat.canary.ui.components.AvatarFrameLayout
import com.yhchat.canary.ui.components.AvatarFramePrefsKey
import com.yhchat.canary.ui.components.rememberBooleanPreference
import com.yhchat.canary.ui.theme.YhchatCanaryTheme
import java.io.File
import java.util.Locale

class AvatarFrameSettingsActivity : BaseActivity() {
    companion object {
        fun start(context: Context) {
            context.startActivity(Intent(context, AvatarFrameSettingsActivity::class.java).apply {
                if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            YhchatCanaryTheme {
                MaterialExpressiveTheme(
                    colorScheme = MaterialTheme.colorScheme,
                    typography = MaterialTheme.typography
                ) {
                    SettingsHighlightProvider(
                        intent.getStringExtra(SettingsHighlightExtra),
                        intent.getStringExtra(SettingsHighlightSectionExtra)
                    ) {
                        val model: AvatarFrameSettingsViewModel = viewModel()
                        AvatarFrameSettingsScreen(model, onBack = { finish() })
                    }
                }
            }
        }
    }
}

@Composable
private fun AvatarFrameSettingsScreen(model: AvatarFrameSettingsViewModel, onBack: () -> Unit) {
    val frames by model.frames.collectAsStateWithLifecycle()
    val editor by model.editor.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val showFrames by rememberBooleanPreference("display_settings", AvatarFramePrefsKey, true)
    val selected = frames.selected
    var previewScale by rememberSaveable(selected?.id, selected?.scale) {
        mutableStateOf(selected?.scale ?: AvatarFrameStore.DEFAULT_SCALE)
    }
    val busy = editor.importing || editor.deletingId != null
    var showSupport by rememberSaveable { mutableStateOf(false) }
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    var removeId by rememberSaveable { mutableStateOf<String?>(null) }
    var renameId by rememberSaveable { mutableStateOf<String?>(null) }
    var renameDraft by rememberSaveable { mutableStateOf("") }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        model.importFrames(uris)
    }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(rememberTopAppBarState())
    val target = LocalSettingsHighlightTarget.current
    val gridState = rememberLazyGridState(initialFirstVisibleItemIndex = when (target?.title) {
        "添加头像框", "选择头像框资源说明" -> 2
        else -> 0
    })

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        topBar = {
            LargeTopAppBar(
                title = { Text("头像框设置") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回") }
                },
                actions = {
                    IconButton(onClick = { showSupport = true }) { Icon(Icons.Default.Info, "选择头像框资源说明") }
                },
                scrollBehavior = scrollBehavior,
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer
                )
            )
        }
    ) { padding ->
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 144.dp),
            state = gridState,
            modifier = Modifier.fillMaxSize().padding(padding).nestedScroll(scrollBehavior.nestedScrollConnection),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 32.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "preview", span = { GridItemSpan(maxLineSpan) }) {
                Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.primaryContainer) {
                    Column(modifier = Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("你的头像，自己搭配", style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer)
                        AvatarFramePreview(
                            file = selected?.let(model.store::fileFor),
                            scale = previewScale,
                            frame = selected,
                            editor = editor
                        )
                        Text(editor.accountName, style = MaterialTheme.typography.titleMedium)
                        if (editor.profileLoading) {
                            Text("正在读取当前账号资料…", style = MaterialTheme.typography.bodySmall)
                        }
                        editor.profileError?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                        TextButton(onClick = model::refreshProfile, enabled = !editor.profileLoading) { Text("刷新头像") }
                        Text(if (selected == null) "尚未选用头像框" else "已选用 · ${selected.name}",
                            style = MaterialTheme.typography.labelLarge)
                        AvatarFrameSizeControl(
                            selected = selected,
                            scale = previewScale,
                            onScaleChange = { previewScale = it },
                            onScaleFinished = { id, scale -> model.setScale(id, scale) }
                        )
                        FilledTonalButton(onClick = { editingId = selected?.id }, enabled = selected != null && !busy) {
                            Text("裁剪与位置 · 手势调整")
                        }
                    }
                }
            }
            item(key = "enabled", span = { GridItemSpan(maxLineSpan) }) {
                Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                    SettingsSwitchItem(
                        icon = Icons.Default.Person,
                        title = "显示头像框",
                        subtitle = "应用于本机聊天中自己发送消息的头像，不修改云湖账号头像",
                        checked = showFrames,
                        onCheckedChange = { context.getSharedPreferences("display_settings", Context.MODE_PRIVATE)
                            .edit().putBoolean(AvatarFramePrefsKey, it).apply() }
                    )
                }
            }
            item(key = "import", span = { GridItemSpan(maxLineSpan) }) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { picker.launch(arrayOf("image/*")) },
                        enabled = !busy && frames.frames.size < 50,
                        modifier = Modifier.fillMaxWidth().settingsSearchHighlight("添加头像框"),
                        contentPadding = PaddingValues(20.dp),
                        shape = CircleShape
                    ) {
                        if (editor.importing) {
                            LoadingIndicator(modifier = Modifier.size(24.dp))
                        } else {
                            Icon(Icons.Default.AddPhotoAlternate, null)
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(if (editor.importing) "正在导入…" else "添加头像框 · 支持多选")
                    }
                    FilledTonalButton(
                        onClick = { showSupport = true },
                        modifier = Modifier.fillMaxWidth().settingsSearchHighlight("选择头像框资源说明"),
                        shape = CircleShape
                    ) { Icon(Icons.Default.Info, null); Spacer(Modifier.width(8.dp)); Text("选择头像框资源说明") }
                }
            }
            item(key = "library_title", span = { GridItemSpan(maxLineSpan) }) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("我的头像框 · ${frames.frames.size}/50", style = MaterialTheme.typography.titleLarge)
                    FilterChip(selected = selected == null, onClick = { model.select(null) }, label = { Text("不使用") })
                }
            }
            if (frames.frames.isEmpty()) {
                item(key = "empty", span = { GridItemSpan(maxLineSpan) }) {
                    Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                        Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("从喜欢的透明素材开始", style = MaterialTheme.typography.titleMedium)
                            Text("使用上方按钮从系统选择器导入图片。支持 PNG、JPEG、WebP、GIF、BMP、SVG 及系统可解码的其他格式。可以保存多个头像框，每次选用一个。",
                                style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
            items(frames.frames, key = { it.id }, contentType = { "avatar_frame" },
                span = { GridItemSpan(maxLineSpan) }) { frame ->
                AvatarFrameResourceCard(
                    frame = frame,
                    file = model.store.fileFor(frame),
                    selected = selected?.id == frame.id,
                    editor = editor,
                    busy = busy,
                    onSelect = { model.select(frame.id) },
                    onRename = { renameId = frame.id; renameDraft = frame.name },
                    onRemove = { removeId = frame.id }
                )
            }
        }
    }
    val editing = frames.frames.firstOrNull { it.id == editingId }
    if (editing != null) {
        key(editing.id) {
            AvatarFrameTransformDialog(
                frame = editing,
                file = model.store.fileFor(editing),
                editor = editor,
                onDismiss = { editingId = null },
                onSave = { scale, x, y, rotation, crop ->
                    model.setTransform(editing.id, scale, x, y, rotation, crop)
                    editingId = null
                }
            )
        }
    }
    editor.feedback?.let { message ->
        AlertDialog(
            onDismissRequest = model::dismissFeedback,
            title = { Text("头像框导入与管理") },
            text = { Text(message, modifier = Modifier.verticalScroll(rememberScrollState())) },
            confirmButton = { TextButton(onClick = model::dismissFeedback) { Text("知道了") } }
        )
    }
    val renaming = frames.frames.firstOrNull { it.id == renameId }
    if (renaming != null) {
        AlertDialog(
            onDismissRequest = { renameId = null },
            title = { Text("修改头像框名称") },
            text = {
                OutlinedTextField(
                    value = renameDraft,
                    onValueChange = { renameDraft = it.filterNot { char -> char.isISOControl() }.take(120) },
                    label = { Text("头像框名称") },
                    singleLine = true,
                    isError = renameDraft.isBlank(),
                    supportingText = { Text(if (renameDraft.isBlank()) "名称不能为空" else "${renameDraft.length}/120") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = { model.rename(renaming.id, renameDraft); renameId = null },
                    enabled = !busy && renameDraft.isNotBlank()
                ) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { renameId = null }) { Text("取消") } }
        )
    }
    val removing = frames.frames.firstOrNull { it.id == removeId }
    if (removing != null) {
        AlertDialog(
            onDismissRequest = { removeId = null },
            title = { Text("移除头像框？") },
            text = { Text("移除「${removing.name}」及它保存的尺寸。只移除应用内副本，系统中的原文件会保留。") },
            confirmButton = {
                TextButton(onClick = { model.remove(removing.id); removeId = null }, enabled = !busy) { Text("移除") }
            },
            dismissButton = { TextButton(onClick = { removeId = null }) { Text("取消") } }
        )
    }
    if (showSupport) {
        ModalBottomSheet(onDismissRequest = { showSupport = false }) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text("选择头像框资源说明", style = MaterialTheme.typography.headlineSmall)
                Text("支持 PNG、JPEG、WebP、GIF、BMP、SVG，以及设备系统可解码的 HEIF/HEIC、AVIF 等格式；动态图片按图片加载器与系统能力显示。格式按文件内容识别，不依赖文件名后缀。")
                Text("透明素材中间留出透明区域，头像会从下面透出来。不透明 JPG、白底或黑底图片也可导入，但背景会盖住头像；导入不会自动抠图。")
                Text("推荐正方形 512 × 512 px 或 1024 × 1024 px；也支持长方形。最长边不超过 2048 px，每个文件不超过 10 MiB，最多保存 50 个。SVG 需要提供有效的尺寸或 viewBox。")
                Text("通过系统文件选择器可一次选中多个资源。图片会复制到应用私有目录，导入后不依赖原文件的位置；卸载应用或清除数据会删除这些副本。")
                Text("资源列表左侧显示真实头像预览，中间显示名称，点击名称可修改并保存；最右侧单选按钮用于切换，每次使用一个。尺寸按每个资源分别保存，选择「不使用」可暂时取消。")
                Text("尺寸从 75% 到 300% 连续调节，百分比表示头像框画布最长边相对头像直径的比例。原内置素材为 512 × 512 px，历史显示比例为 180%，可作为起点。")
                Text("拖动时实时预览，松手自动保存。预览使用当前登录账号的真实头像；头像加载失败时会明确提示，可点击「刷新头像」重试。预览可在显示开关关闭时试配。")
                Text("点击「裁剪与位置 · 手势调整」后，自己的头像固定在底层，单指拖动头像框，双指缩放和旋转。点击保存后，大小、偏移、角度和边缘裁剪按每个资源独立存到本机，切换资源或重新进入页面会恢复；取消会放弃本次手势调整。")
                FilledTonalButton(onClick = { showSupport = false }, modifier = Modifier.fillMaxWidth()) { Text("明白了") }
            }
        }
    }
}

@Composable
private fun AvatarFrameSizeControl(
    selected: AvatarFrameResource?,
    scale: Float,
    onScaleChange: (Float) -> Unit,
    onScaleFinished: (String, Float) -> Unit
) {
        Column(Modifier.fillMaxWidth().settingsSearchHighlight("头像框尺寸").padding(top = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween) {
                Text("头像框尺寸", style = MaterialTheme.typography.titleLarge)
                Text(String.format(Locale.getDefault(), "%.1f%%", scale * 100f), style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary)
            }
            Text(if (selected == null) "先添加并选用一个头像框" else "每个资源单独保存 · 松手自动保存",
                style = MaterialTheme.typography.bodySmall)
            ControlledSlider(
                value = scale,
                onValueChange = onScaleChange,
                onValueChangeFinished = { selected?.let { onScaleFinished(it.id, scale) } },
                valueRange = AvatarFrameStore.MIN_SCALE..AvatarFrameStore.MAX_SCALE,
                steps = 0,
                enabled = selected != null
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically) {
                Text("75%—300%", style = MaterialTheme.typography.labelMedium)
                TextButton(onClick = {
                    onScaleChange(AvatarFrameStore.DEFAULT_SCALE)
                    selected?.let { onScaleFinished(it.id, AvatarFrameStore.DEFAULT_SCALE) }
                }, enabled = selected != null) { Text("重置为 180%") }
            }
        }
}

@Composable
private fun AvatarFramePreview(file: File?, scale: Float, frame: AvatarFrameResource?, editor: AvatarFrameEditorState) {
    var imageFailed by remember(editor.avatarUrl, editor.profileRevision) { mutableStateOf(false) }
    BoxWithConstraints(Modifier.fillMaxWidth().height(256.dp), contentAlignment = Alignment.Center) {
        val avatarSize = minOf(80.dp, maxWidth / AvatarFrameStore.MAX_SCALE, maxHeight / AvatarFrameStore.MAX_SCALE)
        AvatarFrameLayout(
            avatarSize = avatarSize, frameFile = file, frameScale = scale,
            frameOffsetX = frame?.offsetX ?: 0f, frameOffsetY = frame?.offsetY ?: 0f,
            frameRotationDegrees = frame?.rotationDegrees ?: 0f, frameCropInset = frame?.cropInset ?: 0f,
            reserveFrameSpace = false
        ) {
            CurrentUserAvatar(editor = editor, size = avatarSize, onFailureChange = { imageFailed = it })
        }
    }
    if (imageFailed) {
        Text("头像加载失败，请点击“刷新头像”重试", style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error)
    }
}

@Composable
private fun AvatarFrameTransformDialog(
    frame: AvatarFrameResource,
    file: File,
    editor: AvatarFrameEditorState,
    onDismiss: () -> Unit,
    onSave: (Float, Float, Float, Float, Float) -> Unit
) {
    var scale by rememberSaveable { mutableStateOf(frame.scale) }
    var x by rememberSaveable { mutableStateOf(frame.offsetX) }
    var y by rememberSaveable { mutableStateOf(frame.offsetY) }
    var rotation by rememberSaveable { mutableStateOf(frame.rotationDegrees) }
    var crop by rememberSaveable { mutableStateOf(frame.cropInset) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("裁剪与位置") },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("下层是你的头像。单指拖动上层头像框，双指缩放、旋转；保存后应用到聊天。")
                BoxWithConstraints(
                    Modifier.fillMaxWidth().height(280.dp).clip(MaterialTheme.shapes.large),
                    contentAlignment = Alignment.Center
                ) {
                    val avatarSize = minOf(88.dp, maxWidth / 3f)
                    val diameter = with(LocalDensity.current) { avatarSize.toPx() }
                    Box(
                        Modifier.fillMaxSize().pointerInput(file, diameter) {
                            detectTransformGestures { centroid, pan, zoom, turn ->
                                val newScale = (scale * zoom).coerceIn(AvatarFrameStore.MIN_SCALE, AvatarFrameStore.MAX_SCALE)
                                val ratio = newScale / scale
                                val angle = Math.toRadians(turn.toDouble())
                                val center = Offset(size.width / 2f, size.height / 2f)
                                val relative = center + Offset(x * diameter, y * diameter) - centroid
                                val transformed = Offset(
                                    (relative.x * kotlin.math.cos(angle) - relative.y * kotlin.math.sin(angle)).toFloat(),
                                    (relative.x * kotlin.math.sin(angle) + relative.y * kotlin.math.cos(angle)).toFloat()
                                ) * ratio
                                val moved = centroid + transformed + pan - center
                                x = (moved.x / diameter).coerceIn(-AvatarFrameStore.MAX_OFFSET, AvatarFrameStore.MAX_OFFSET)
                                y = (moved.y / diameter).coerceIn(-AvatarFrameStore.MAX_OFFSET, AvatarFrameStore.MAX_OFFSET)
                                scale = newScale
                                rotation = wrapFrameRotation(rotation + turn)
                            }
                        },
                        contentAlignment = Alignment.Center
                    ) {
                        AvatarFrameLayout(
                            avatarSize = avatarSize, frameFile = file, frameScale = scale,
                            frameOffsetX = x, frameOffsetY = y, frameRotationDegrees = rotation, frameCropInset = crop,
                            reserveFrameSpace = false
                        ) { CurrentUserAvatar(editor, avatarSize) }
                    }
                }
                Text("大小 · ${(scale * 100f).toInt()}%")
                ControlledSlider(value = scale, onValueChange = { scale = it }, valueRange = AvatarFrameStore.MIN_SCALE..AvatarFrameStore.MAX_SCALE)
                Text("旋转 · ${rotation.toInt()}°")
                ControlledSlider(value = rotation, onValueChange = { rotation = it }, valueRange = -180f..180f)
                Text("边缘裁剪 · 每边 ${(crop * 100f).toInt()}%")
                ControlledSlider(value = crop, onValueChange = { crop = it }, valueRange = 0f..AvatarFrameStore.MAX_CROP_INSET)
                Text("裁去画布四周多余区域，保留原图，可随时恢复。", style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = { scale = AvatarFrameStore.DEFAULT_SCALE; x = 0f; y = 0f; rotation = 0f; crop = 0f }) {
                    Text("重置位置、大小、旋转和裁剪")
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(scale, x, y, rotation, crop) }) { Text("保存") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}

private fun wrapFrameRotation(degrees: Float): Float {
    val wrapped = (degrees + 180f) % 360f
    return (if (wrapped < 0f) wrapped + 360f else wrapped) - 180f
}

@Composable
private fun AvatarFrameResourceCard(
    frame: AvatarFrameResource,
    file: File,
    selected: Boolean,
    editor: AvatarFrameEditorState,
    busy: Boolean,
    onSelect: () -> Unit,
    onRename: () -> Unit,
    onRemove: () -> Unit
) {
    OutlinedCard(
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(if (selected) 2.dp else 1.dp,
            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth()
                .selectable(selected = selected, onClick = onSelect, role = Role.RadioButton)
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(80.dp), contentAlignment = Alignment.Center) {
                AvatarFrameLayout(
                    avatarSize = 24.dp, frameFile = file, frameScale = frame.scale,
                    frameOffsetX = frame.offsetX, frameOffsetY = frame.offsetY,
                    frameRotationDegrees = frame.rotationDegrees, frameCropInset = frame.cropInset, reserveFrameSpace = false
                ) {
                    CurrentUserAvatar(editor, 24.dp)
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = frame.name,
                    modifier = Modifier.fillMaxWidth()
                        .clickable(enabled = !busy, role = Role.Button, onClickLabel = "修改头像框名称", onClick = onRename)
                        .padding(vertical = 12.dp),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                Text("点击名称修改", style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("${frame.width} × ${frame.height} px", style = MaterialTheme.typography.labelMedium)
            }
            IconButton(onClick = onRemove, enabled = !busy) {
                Icon(Icons.Default.DeleteOutline, "移除 ${frame.name}")
            }
            RadioButton(selected = selected, onClick = null)
        }
    }
}

/** 不使用示例头像；加载失败的轮廓图标有明确状态说明。 */
@Composable
private fun CurrentUserAvatar(
    editor: AvatarFrameEditorState,
    size: Dp,
    onFailureChange: (Boolean) -> Unit = {}
) {
    val context = LocalContext.current
    var failed by remember(editor.avatarUrl, editor.profileRevision) { mutableStateOf(false) }
    var loading by remember(editor.avatarUrl, editor.profileRevision) { mutableStateOf(editor.avatarUrl != null) }
    val request = remember(context, editor.avatarUrl, editor.profileRevision) {
        ImageRequest.Builder(context)
            .data(editor.avatarUrl)
            .setHeader("Referer", "https://myapp.jwznb.com")
            .setHeader("User-Agent", "Mozilla/5.0 (Linux; Android 10; Mobile) AppleWebKit/537.36")
            .crossfade(true)
            .build()
    }
    Box(Modifier.size(size).clip(CircleShape), contentAlignment = Alignment.Center) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surfaceContainerHighest) {}
        if (editor.avatarUrl == null || failed) {
            Icon(Icons.Default.Person, if (failed) "当前账号头像加载失败，请刷新" else "当前账号头像尚不可用",
                modifier = Modifier.size(size * 0.6f), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (editor.avatarUrl != null) {
            key(editor.avatarUrl, editor.profileRevision) {
                AsyncImage(
                    model = request,
                    contentDescription = "${editor.accountName}的真实头像",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                    onLoading = { loading = true },
                    onSuccess = { loading = false; failed = false; onFailureChange(false) },
                    onError = { loading = false; failed = true; onFailureChange(true) }
                )
            }
        }
        if (loading) CircularProgressIndicator(modifier = Modifier.size(size * 0.3f), strokeWidth = 2.dp)
    }
}
