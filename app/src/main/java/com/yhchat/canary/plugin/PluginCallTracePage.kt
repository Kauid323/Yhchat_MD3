package com.yhchat.canary.plugin

// Adapted from murexide-project/Murexide (GPL-3.0), commit 8d6819159dc0b723e4337643e68adbd66103056e.

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Article
import androidx.compose.material.icons.automirrored.filled.NavigateNext
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun PluginCallTracePage(
    modifier: Modifier = Modifier,
    pluginId: String,
    innerPadding: PaddingValues
) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var traces by remember(pluginId) { mutableStateOf(emptyList<PluginCallTrace>()) }
    var busy by remember(pluginId) { mutableStateOf(false) }
    var error by remember(pluginId) { mutableStateOf<String?>(null) }
    var hasMore by remember(pluginId) { mutableStateOf(false) }
    val dateFormat = remember { SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()) }
    val timeFormat = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }

    fun load(reset: Boolean) {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            try {
                val beforeId = if (reset) Long.MAX_VALUE else traces.lastOrNull()?.id ?: Long.MAX_VALUE
                val page = withContext(Dispatchers.IO) {
                    val storage = PluginCallTraceStorage.getInstance(context)
                    storage.read(pluginId, beforeId)
                }
                traces = if (reset) page else traces + page
                hasMore = page.size == 100
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = "读取调用轨迹失败：${e.message ?: "未知错误"}"
            } finally {
                busy = false
            }
        }
    }

    LaunchedEffect(pluginId) { load(true) }

    Column(modifier.padding(innerPadding)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(Modifier.weight(1f)) {
                Text("调用时间线", style = MaterialTheme.typography.titleSmall)
                Text("最新调用在前 · 已加载 ${traces.size} 条", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            FilledTonalIconButton(onClick = { load(true) }, enabled = !busy) {
                Icon(Icons.Default.Refresh, "刷新调用轨迹")
            }
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        error?.let { message ->
            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                Text(message, color = MaterialTheme.colorScheme.error)
                TextButton(onClick = { load(true) }, enabled = !busy) { Text("重试") }
            }
        }
        if (traces.isEmpty() && !busy && error == null) {
            Column(
                Modifier.fillMaxSize().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(Icons.Default.History, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(16.dp))
                Text("暂无调用轨迹", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Text("插件调用函数后会记录在这里", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentPadding = PaddingValues(start = 4.dp, end = 4.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                traces.forEachIndexed { index, trace ->
                    val date = dateFormat.format(Date(trace.timestamp * 1000L))
                    val previousDate = traces.getOrNull(index - 1)?.let { dateFormat.format(Date(it.timestamp * 1000L)) }
                    if (date != previousDate) {
                        item(key = "date_${trace.id}") {
                            Row(Modifier.animateItem().padding(start = 12.dp, top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.CalendarToday, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.width(8.dp))
                                Text(date, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                    item(key = "call_${trace.id}") {
                        PluginCallTraceRow(trace.function, timeFormat.format(Date(trace.timestamp * 1000L)), index == traces.lastIndex && !hasMore, Modifier.animateItem())
                    }
                }
                if (hasMore) {
                    item(key = "load_more") {
                        TextButton(onClick = { load(false) }, enabled = !busy, modifier = Modifier.animateItem().fillMaxWidth()) {
                            Icon(Icons.Default.ExpandMore, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("加载更早的调用")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PluginCallTraceRow(function: String, time: String, isLast: Boolean, modifier: Modifier = Modifier) {
    val permission = tracePermission(function)
    val accent = when (permission?.let(PluginPermissions::risk) ?: 1) {
        3 -> MaterialTheme.colorScheme.error
        2 -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.primary
    }
    Row(modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.Top) {
        Column(Modifier.width(40.dp).heightIn(min = 64.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Surface(Modifier.size(36.dp), shape = CircleShape, color = accent.copy(alpha = 0.12f)) {
                Box(contentAlignment = Alignment.Center) { Icon(traceIcon(function), null, Modifier.size(19.dp), tint = accent) }
            }
            if (!isLast) Box(Modifier.width(2.dp).height(24.dp).padding(top = 4.dp).background(MaterialTheme.colorScheme.outlineVariant))
        }
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f).padding(top = 2.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(function, style = MaterialTheme.typography.bodyMedium, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Medium, color = accent)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(traceCategory(function), style = MaterialTheme.typography.labelSmall, color = accent)
                Text(time, style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

private fun tracePermission(function: String): String? = when (function) {
    "sendMessage", "recallMessage" -> PluginPermissions.USER_BOT
    "Http" -> PluginPermissions.NETWORK
    "readData", "writeData" -> PluginPermissions.STORAGE
    "getValue", "setValue" -> PluginPermissions.READ_SETTINGS
    "OpenChat" -> PluginPermissions.OPEN_CHAT
    "StartActivity" -> PluginPermissions.START_ACTIVITY
    "RestartApp" -> PluginPermissions.RESTART
    "OpenUrl" -> PluginPermissions.OPEN_URL
    "Copy" -> PluginPermissions.CLIPBOARD
    "Share" -> PluginPermissions.SHARE
    "Toast", "Alert", "Notify" -> PluginPermissions.NOTIFICATION
    "Vibrate" -> PluginPermissions.VIBRATE
    "Log" -> PluginPermissions.LOG
    else -> null
}

private fun traceCategory(function: String): String = when (function) {
    "sendMessage", "recallMessage" -> "消息操作"
    "Toast", "Alert", "Notify", "Copy", "Share" -> "交互反馈"
    "Http", "OpenUrl" -> "网络访问"
    "readData", "writeData", "getValue", "setValue" -> "数据与设置"
    "OpenChat", "StartActivity", "RestartApp" -> "应用控制"
    "Vibrate" -> "设备功能"
    "Log" -> "日志"
    "addFloatingView", "removeFloatingView" -> "界面"
    else -> "其他"
}

private fun traceIcon(function: String): ImageVector = when (function) {
    "sendMessage" -> Icons.AutoMirrored.Filled.Send
    "recallMessage" -> Icons.AutoMirrored.Filled.Undo
    "Toast", "Alert", "Notify" -> Icons.Default.Notifications
    "Copy" -> Icons.Default.ContentCopy
    "Share" -> Icons.Default.Share
    "OpenUrl" -> Icons.Default.Link
    "Http" -> Icons.Default.Cloud
    "Log" -> Icons.AutoMirrored.Filled.Article
    "Vibrate" -> Icons.Default.Phone
    "RestartApp" -> Icons.Default.Refresh
    "OpenChat" -> Icons.Default.ChatBubble
    "StartActivity" -> Icons.AutoMirrored.Filled.NavigateNext
    "readData", "writeData" -> Icons.Default.Storage
    "getValue", "setValue" -> Icons.Default.Tune
    "addFloatingView", "removeFloatingView" -> Icons.Default.Layers
    else -> Icons.Default.Code
}
