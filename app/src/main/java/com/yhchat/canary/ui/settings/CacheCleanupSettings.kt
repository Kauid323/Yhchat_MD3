package com.yhchat.canary.ui.settings

import android.content.SharedPreferences
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.yhchat.canary.cache.CacheCleanup
import com.yhchat.canary.cache.CleanupStats
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private const val CLEANUP_TITLE = "缓存自动清理"
private val intervalUnits = listOf("分钟" to 1L, "小时" to 60L, "天" to 1440L)
private val capacityUnits = listOf("MB" to 1L, "GB" to 1024L)

private fun Long.asQuantity(units: List<Pair<String, Long>>): String {
    val (unit, factor) = units.last { this % it.second == 0L }
    return "${this / factor} $unit"
}

private fun bytes(value: Long): String = when {
    value < 0L -> "未知"
    value < 1024L -> "$value B"
    value < 1024L * 1024L -> String.format(Locale.getDefault(), "%.1f KB", value / 1024.0)
    value < 1024L * 1024L * 1024L -> String.format(Locale.getDefault(), "%.1f MB", value / 1048576.0)
    else -> String.format(Locale.getDefault(), "%.2f GB", value / 1073741824.0)
}

/** A single SettingsGroup item; observing the preferences also picks up background worker results. */
@Composable
internal fun CacheCleanupSettings() {
    val app = LocalContext.current.applicationContext
    val prefs = remember(app) { CacheCleanup.preferences(app) }
    val scope = rememberCoroutineScope()
    var expanded by rememberSaveable { mutableStateOf(false) }
    var editor by rememberSaveable { mutableStateOf<String?>(null) }
    var rules by remember(prefs) { mutableStateOf(CacheCleanup.rules(prefs)) }
    var records by remember(prefs) { mutableStateOf(CacheCleanup.records(prefs)) }
    var usage by remember { mutableStateOf<CleanupStats?>(null) }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    DisposableEffect(prefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
            rules = CacheCleanup.rules(prefs)
            records = CacheCleanup.records(prefs)
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    LaunchedEffect(expanded, records) {
        if (!expanded) return@LaunchedEffect
        try {
            usage = CacheCleanup.usage(app)
            failed = false
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            failed = true
        }
    }
    val interval = rules.minutes.asQuantity(intervalUnits)
    val threshold = rules.megabytes.asQuantity(capacityUnits)
    val summary = listOfNotNull(
        if (rules.byTime) "每 $interval" else null,
        if (rules.bySize) "达到 $threshold" else null
    ).joinToString(" 或 ").ifEmpty { "已关闭，可按时间或容量清理" }

    Column {
        SettingsCustomItem(title = CLEANUP_TITLE, onClick = { expanded = !expanded }) {
            Row(
                Modifier.fillMaxWidth().padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.CleaningServices, null, Modifier.size(24.dp), tint = MaterialTheme.colorScheme.primary)
                Column(Modifier.weight(1f)) {
                    Text(CLEANUP_TITLE, style = MaterialTheme.typography.titleMedium)
                    Hint(summary)
                }
                Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, if (expanded) "收起" else "展开")
            }
        }
        if (expanded) {
            SettingsSwitchItem(
                icon = Icons.Default.Schedule, title = "按时间清理", subtitle = "每 $interval",
                checked = rules.byTime, onCheckedChange = { CacheCleanup.configure(app, rules.copy(byTime = it)) }
            )
            SettingsSwitchItem(
                icon = Icons.Default.Storage, title = "按容量清理", subtitle = "可清理缓存达到 $threshold",
                checked = rules.bySize, onCheckedChange = { CacheCleanup.configure(app, rules.copy(bySize = it)) }
            )
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row {
                    TextButton(onClick = { editor = "interval" }) { Text("设置间隔") }
                    TextButton(onClick = { editor = "capacity" }) { Text("设置容量") }
                }
                Hint("任一条件达到时清理。后台约每 15 分钟检查一次，系统省电策略可能延后执行。")
                HorizontalDivider()
                Text(when {
                    failed -> "暂时无法读取缓存容量"
                    usage == null -> "正在统计缓存…"
                    else -> "可清理 ${bytes(usage!!.total)}"
                }, style = MaterialTheme.typography.titleSmall)
                usage?.takeUnless { failed }?.let { stats ->
                    Hint("图片 ${bytes(stats.images)}（上限 ${bytes(stats.imageLimit)}） · 音频和实况照片副本 ${bytes(stats.media)}")
                    if (rules.bySize && rules.megabytes * 1048576L > stats.imageLimit) {
                        Hint("设定的容量高于图片缓存上限，仅靠图片缓存不会触发清理。")
                    }
                }
                Hint("只清理可重新加载的图片及超过 24 小时的音频和实况照片缓存，不影响聊天记录、草稿和已保存的文件。")
                Button(enabled = !busy, onClick = {
                    busy = true
                    scope.launch {
                        try { CacheCleanup.check(app, manual = true) } finally { busy = false }
                    }
                }) { Text(if (busy) "清理中…" else "立即清理") }
                HorizontalDivider()
                Text("最近清理记录", style = MaterialTheme.typography.titleSmall)
                if (records.isEmpty()) Hint("暂无清理记录")
                val formatter = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT) }
                records.forEach { item ->
                    val released = if (item.failed) "未全部清理" else "释放 ${bytes((item.before - item.after).coerceAtLeast(0L))}"
                    Column {
                        Text("${formatter.format(Date(item.at))} · ${item.reason}", style = MaterialTheme.typography.bodyMedium)
                        Hint("${bytes(item.before)} → ${bytes(item.after)} · $released")
                    }
                }
            }
        }
    }
    editor?.let { field ->
        val time = field == "interval"
        CleanupValueDialog(time, if (time) rules.minutes else rules.megabytes, onDismiss = { editor = null }) { value ->
            CacheCleanup.configure(app, if (time) rules.copy(minutes = value) else rules.copy(megabytes = value))
            editor = null
        }
    }
}

@Composable
private fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun CleanupValueDialog(time: Boolean, current: Long, onDismiss: () -> Unit, save: (Long) -> Unit) {
    val units = if (time) intervalUnits else capacityUnits
    val range = if (time) 15L..525600L else 1L..1048576L
    var factor by rememberSaveable { mutableStateOf(units.last { current % it.second == 0L }.second) }
    var text by rememberSaveable { mutableStateOf((current / factor).toString()) }
    val value = text.toLongOrNull()?.takeIf { it <= range.last / factor }?.times(factor)?.takeIf { it in range }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (time) "清理间隔" else "清理容量阈值") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = text, onValueChange = { if (it.length <= 7 && it.all(Char::isDigit)) text = it },
                    label = { Text(if (time) "间隔" else "容量") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), isError = value == null
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    units.forEach { (name, unit) ->
                        FilterChip(selected = factor == unit, onClick = { factor = unit }, label = { Text(name) })
                    }
                }
                Hint(if (time) "15 分钟至 365 天，修改后重新计时。" else "1 MB 至 1024 GB，按可清理缓存的合计容量判断。")
            }
        },
        confirmButton = { TextButton(enabled = value != null, onClick = { value?.let(save) }) { Text("保存") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}
