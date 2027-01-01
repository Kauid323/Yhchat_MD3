package com.yhchat.canary.ui.settings

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.yhchat.canary.ui.components.ControlledSlider
import com.yhchat.canary.ui.components.rememberStringPreference
import kotlin.math.roundToInt

@Composable
internal fun GradientColorSetting(title: String, key: String) {
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("layout_settings", Context.MODE_PRIVATE) }
    val saved by rememberStringPreference("layout_settings", key, "#FF6750A4")
    var dialogVisible by rememberSaveable { mutableStateOf(false) }
    val color = remember(saved) { parseEffectColor(saved) ?: Color(0xFF6750A4) }
    EffectPreferenceRow(title, saved, onClick = { dialogVisible = true }, trailing = {
        Box(Modifier.size(28.dp).clip(MaterialTheme.shapes.small)
            .background(MaterialTheme.colorScheme.outlineVariant).padding(2.dp)
            .clip(MaterialTheme.shapes.small).background(color))
    })
    if (dialogVisible) EffectColorDialog(title, color, onDismiss = { dialogVisible = false }, onSave = {
        prefs.edit().putString(key, it).apply()
        dialogVisible = false
    })
}

private fun parseEffectColor(text: String): Color? {
    val normalized = text.trim().removePrefix("#")
    if ((normalized.length != 6 && normalized.length != 8) || normalized.any { it.digitToIntOrNull(16) == null }) return null
    return normalized.toLongOrNull(16)?.let {
        Color((if (normalized.length == 6) it or 0xFF000000 else it).toInt())
    }
}

@Composable
private fun EffectColorDialog(title: String, initial: Color, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    val initialHsv = remember(initial) { FloatArray(3).also { android.graphics.Color.colorToHSV(initial.toArgb(), it) } }
    var hue by rememberSaveable { mutableFloatStateOf(initialHsv[0]) }
    var saturation by rememberSaveable { mutableFloatStateOf(initialHsv[1]) }
    var brightness by rememberSaveable { mutableFloatStateOf(initialHsv[2]) }
    var alpha by rememberSaveable { mutableFloatStateOf(initial.alpha) }
    fun colorFor(h: Float, s: Float, v: Float, a: Float) = Color(android.graphics.Color.HSVToColor((a * 255).roundToInt(), floatArrayOf(h, s, v)))
    val current = colorFor(hue, saturation, brightness, alpha)
    var hex by rememberSaveable { mutableStateOf("#%08X".format(initial.toArgb())) }
    fun update(h: Float = hue, s: Float = saturation, v: Float = brightness, a: Float = alpha) {
        hue = h; saturation = s; brightness = v; alpha = a
        hex = "#%08X".format(colorFor(h, s, v, a).toArgb())
    }
    val parsed = parseEffectColor(hex)
    val pickColor by rememberUpdatedState<(Float, Float) -> Unit> { s, v -> update(s = s, v = v) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(title) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            EffectHint("在色板上点选或拖动，再调整色相和不透明度。也可以输入任意 RGB / ARGB 色值。")
            val hueColor = colorFor(hue, 1f, 1f, 1f)
            Canvas(Modifier.fillMaxWidth().height(150.dp).clip(MaterialTheme.shapes.medium)
                .semantics { contentDescription = "饱和度与明度色板，下方滑块也可调整" }
                .pointerInput(hue) {
                    detectTapGestures { point -> pickColor((point.x / size.width).coerceIn(0f, 1f), 1f - (point.y / size.height).coerceIn(0f, 1f)) }
                }
                .pointerInput(hue) {
                    detectDragGestures { change, _ ->
                        change.consume()
                        pickColor((change.position.x / size.width).coerceIn(0f, 1f), 1f - (change.position.y / size.height).coerceIn(0f, 1f))
                    }
                }) {
                drawRect(Brush.horizontalGradient(listOf(Color.White, hueColor)))
                drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))
                val point = Offset(saturation * size.width, (1f - brightness) * size.height)
                drawCircle(Color.Black, 7.dp.toPx(), point)
                drawCircle(Color.White, 5.dp.toPx(), point, style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()))
            }
            Text("色相 · ${hue.roundToInt()}°", style = MaterialTheme.typography.labelLarge)
            ControlledSlider(hue, { update(h = it) }, valueRange = 0f..360f,
                modifier = Modifier.semantics { contentDescription = "色相" })
            Text("饱和度 · ${(saturation * 100).roundToInt()}%", style = MaterialTheme.typography.labelLarge)
            ControlledSlider(saturation, { update(s = it) }, modifier = Modifier.semantics { contentDescription = "饱和度" })
            Text("明度 · ${(brightness * 100).roundToInt()}%", style = MaterialTheme.typography.labelLarge)
            ControlledSlider(brightness, { update(v = it) }, modifier = Modifier.semantics { contentDescription = "明度" })
            Text("不透明度 · ${(alpha * 100).roundToInt()}%", style = MaterialTheme.typography.labelLarge)
            ControlledSlider(alpha, { update(a = it) }, modifier = Modifier.semantics { contentDescription = "颜色不透明度" })
            Box(Modifier.fillMaxWidth().height(40.dp).clip(MaterialTheme.shapes.small)
                .background(MaterialTheme.colorScheme.surfaceVariant).background(current))
            OutlinedTextField(value = hex, onValueChange = { text ->
                hex = text
                parseEffectColor(text)?.let { color ->
                    val hsv = FloatArray(3)
                    android.graphics.Color.colorToHSV(color.toArgb(), hsv)
                    hue = hsv[0]; saturation = hsv[1]; brightness = hsv[2]; alpha = color.alpha
                }
            }, label = { Text("#RRGGBB 或 #AARRGGBB") }, singleLine = true,
                isError = parsed == null, modifier = Modifier.fillMaxWidth(),
                supportingText = { if (parsed == null) Text("请输入 6 位颜色值或含不透明度的 8 位颜色值") })
        }
    }, confirmButton = {
        TextButton(enabled = parsed != null, onClick = { parsed?.let { onSave("#%08X".format(it.toArgb())) } }) { Text("保存") }
    }, dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } })
}
