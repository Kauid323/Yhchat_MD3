package com.yhchat.canary.ui.settings

import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.yhchat.canary.ui.chat.ChatBlurMap
import com.yhchat.canary.ui.chat.mappedWallpaperBlur
import com.yhchat.canary.ui.chat.rememberChatBlurMap
import com.yhchat.canary.ui.chat.saveChatBlurMap
import com.yhchat.canary.ui.chat.validateBlurMapSource
import com.yhchat.canary.ui.components.ControlledSlider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private val mapModes = mapOf(
    "legacy" to "使用原有设置", "linear" to "自定义线性渐变", "vertical" to "垂直", "horizontal" to "水平",
    "radial" to "径向", "shader" to "自定义着色器"
)

private val draftSaver = listSaver<ChatBlurMap, Any>(
    save = { listOf(it.mode, it.start, it.end, it.centerX, it.centerY, it.source, it.angle) },
    restore = { ChatBlurMap(it[0] as String, it[1] as Float, it[2] as Float,
        it[3] as Float, it[4] as Float, it[5] as String, it.getOrNull(6) as? Float ?: 0f) }
)

@Composable
fun ChatBlurMapEditor(target: String, title: String, enabled: Boolean) {
    var editorOpen by rememberSaveable(target, enabled) { mutableStateOf(false) }
    OutlinedButton(onClick = { editorOpen = true }, enabled = enabled,
        modifier = Modifier.fillMaxWidth().settingsSearchHighlight(title)) { Text(title) }
    if (!editorOpen || !enabled) return

    val context = LocalContext.current
    val saved = rememberChatBlurMap(target)
    var draft by rememberSaveable(target, stateSaver = draftSaver) { mutableStateOf(saved) }
    var menu by remember { mutableStateOf(false) }
    val wallpaperReverse = if (target == "wallpaper") {
        com.yhchat.canary.ui.components.rememberBooleanPreference(
            "layout_settings", "chat_wallpaper_blur_reverse", false
        ).value
    } else false
    val reverse = target == "top" || wallpaperReverse
    val shader = draft.mode == "shader"
    val supportsShader = Build.VERSION.SDK_INT >= 33
    val source = draft.source
    var checked by remember(source, shader) { mutableStateOf(false) }
    var error by remember(source, shader) { mutableStateOf<String?>(null) }
    LaunchedEffect(shader, source) {
        if (shader && supportsShader) {
            delay(350)
            error = withContext(Dispatchers.Default) { validateBlurMapSource(source) }
            checked = true
        }
    }
    val canSave = !shader || (supportsShader && checked && error == null)

    AlertDialog(
        onDismissRequest = { editorOpen = false },
        title = { Text(title) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box {
                    OutlinedButton(onClick = { menu = true }) {
                        Text("模糊分布：${mapModes[draft.mode] ?: draft.mode}")
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        mapModes.forEach { (mode, label) ->
                            DropdownMenuItem(text = { Text(label) }, onClick = {
                                draft = draft.copy(mode = mode)
                                menu = false
                            })
                        }
                    }
                }
                if (draft.mode in listOf("linear", "vertical", "horizontal", "radial")) {
                    Text(if (reverse) "起点最模糊，终点清晰。起点大于终点时，方向反转。"
                        else "起点清晰，终点最模糊。起点大于终点时，方向反转。")
                    if (draft.mode == "linear") {
                        Text("渐变方向　${draft.angle.roundToInt()}°")
                        ControlledSlider(value = draft.angle, valueRange = 0f..360f,
                            onValueChange = { draft = draft.copy(angle = it) },
                            modifier = Modifier.semantics { contentDescription = "渐变方向" })
                    }
                    BlurMapSlider("起点", draft.start) { draft = draft.copy(start = it) }
                    BlurMapSlider("终点", draft.end) { draft = draft.copy(end = it) }
                    if (draft.mode == "radial") {
                        BlurMapSlider("中心 X", draft.centerX) { draft = draft.copy(centerX = it) }
                        BlurMapSlider("中心 Y", draft.centerY) { draft = draft.copy(centerY = it) }
                    }
                }
                if (shader) {
                    Text("自定义着色器需要 Android 13（API 33）或更高版本。")
                    Text("实现 float blurMap(float2 uv, float time)，返回 0（清晰）到 1（最模糊）。")
                    OutlinedTextField(
                        value = source, onValueChange = { draft = draft.copy(source = it) },
                        modifier = Modifier.fillMaxWidth(), minLines = 3, maxLines = 8,
                        label = { Text("AGSL 源码") }, isError = error != null,
                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)
                    )
                    Text(
                        text = error ?: when {
                            !supportsShader -> "当前系统无法验证或应用着色器。"
                            !checked -> "正在验证…"
                            else -> "验证通过"
                        },
                        color = if (error != null) MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (supportsShader && canSave && draft.mode != "legacy") {
                    Text("效果预览", style = MaterialTheme.typography.labelMedium)
                    BlurMapPreview(draft, reverse)
                }
            }
        },
        confirmButton = {
            TextButton(enabled = canSave, onClick = {
                saveChatBlurMap(context, target, draft)
                editorOpen = false
            }) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = { editorOpen = false }) { Text("取消") } }
    )
}

@Composable
private fun BlurMapSlider(label: String, value: Float, onChange: (Float) -> Unit) {
    Text("$label　${(value * 100).roundToInt()}%")
    ControlledSlider(value = value, onValueChange = onChange,
        modifier = Modifier.semantics { contentDescription = label })
}

@Composable
private fun BlurMapPreview(map: ChatBlurMap, reverse: Boolean) {
    val light = MaterialTheme.colorScheme.primaryContainer
    val dark = MaterialTheme.colorScheme.onPrimaryContainer
    Canvas(Modifier.fillMaxWidth().height(96.dp).clip(MaterialTheme.shapes.medium)
        .mappedWallpaperBlur(map, 12f, reverse)) {
        drawRect(light)
        val cell = 8.dp.toPx()
        for (row in 0..(size.height / cell).toInt()) {
            for (column in (row % 2)..(size.width / cell).toInt() step 2) {
                drawRect(dark, Offset(column * cell, row * cell), Size(cell, cell))
            }
        }
    }
}
