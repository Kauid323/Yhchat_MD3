package com.yhchat.canary.plugin

// Adapted from murexide-project/Murexide (GPL-3.0), commit 8d6819159dc0b723e4337643e68adbd66103056e.

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.yhchat.canary.ui.base.BaseActivity
import com.yhchat.canary.ui.theme.YhchatCanaryTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class PluginDetailActivity : BaseActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pluginId = intent.getStringExtra(EXTRA_PLUGIN_ID)
        if (pluginId.isNullOrBlank()) {
            finish()
            return
        }
        PluginManager.init(applicationContext)
        enableEdgeToEdge()
        setContent {
            YhchatCanaryTheme {
                val manifests by PluginManager.manifests.collectAsState()
                val manifest = manifests.firstOrNull { it.id == pluginId }
                if (manifest == null) {
                    LaunchedEffect(pluginId) { finish() }
                } else {
                    PluginDetailScreen(manifest, onDismiss = { finish() })
                }
                PluginDialogHost()
            }
        }
    }

    companion object {
        private const val EXTRA_PLUGIN_ID = "plugin_id"
        fun start(context: Context, pluginId: String) {
            context.startActivity(Intent(context, PluginDetailActivity::class.java).putExtra(EXTRA_PLUGIN_ID, pluginId))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PluginDetailScreen(manifest: PluginManifest, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext
    val scope = rememberCoroutineScope()
    var selectedTab by rememberSaveable(manifest.id) { mutableIntStateOf(0) }
    var logsText by remember(manifest.id) { mutableStateOf<String?>(null) }
    var logsBusy by remember(manifest.id) { mutableStateOf(false) }
    var logsError by remember(manifest.id) { mutableStateOf<String?>(null) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var deleteError by remember { mutableStateOf<String?>(null) }
    var deleteBusy by remember { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }
    val main = remember { android.os.Handler(android.os.Looper.getMainLooper()) }
    val alive = remember { java.util.concurrent.atomic.AtomicBoolean(true) }
    DisposableEffect(Unit) {
        alive.set(true)
        onDispose { alive.set(false) }
    }
    val sizeText by produceState("读取中", manifest.id, logsText) {
        value = withContext(Dispatchers.IO) {
            runCatching { formatPluginSize(PluginManager.pluginDirSize(app, manifest.id)) }.getOrDefault("读取失败")
        }
    }

    fun refreshLogs(clear: Boolean = false) {
        if (logsBusy) return
        logsBusy = true
        logsError = null
        scope.launch {
            try {
                // Serialize with Lua writes and install/uninstall operations.
                kotlinx.coroutines.suspendCancellableCoroutine<Unit> { continuation ->
                    PluginScripts.enqueue(app, manifest.id) {
                        val result = runCatching {
                            if (clear) PluginLogger.clear(app, manifest.id)
                            PluginLogger.read(app, manifest.id)
                        }
                        main.post {
                            if (alive.get()) result.onSuccess { logsText = it }.onFailure {
                                logsError = "${if (clear) "清空" else "读取"}日志失败：${it.message ?: "未知错误"}"
                            }
                            if (continuation.isActive) continuation.resumeWith(Result.success(Unit))
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } finally {
                logsBusy = false
            }
        }
    }

    LaunchedEffect(selectedTab, manifest.id) {
        if (selectedTab == 2) refreshLogs()
    }
    val titles = listOf("详情", "所需权限", "日志", "调用轨迹")
    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    title = { Text(manifest.name) },
                    navigationIcon = {
                        IconButton(onClick = onDismiss) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回") }
                    },
                    actions = {
                        Box {
                            IconButton(onClick = { showMoreMenu = true }) { Icon(Icons.Default.MoreVert, "更多") }
                            DropdownMenu(expanded = showMoreMenu, onDismissRequest = { showMoreMenu = false }) {
                                DropdownMenuItem(
                                    text = { Text("删除插件") },
                                    onClick = { showMoreMenu = false; deleteError = null; showDeleteConfirm = true },
                                    leadingIcon = { Icon(Icons.Default.Delete, null, Modifier.size(20.dp)) },
                                    colors = MenuDefaults.itemColors(textColor = MaterialTheme.colorScheme.error, leadingIconColor = MaterialTheme.colorScheme.error)
                                )
                            }
                        }
                    }
                )
                PrimaryScrollableTabRow(selectedTabIndex = selectedTab, edgePadding = 8.dp) {
                    titles.forEachIndexed { index, title ->
                        Tab(selected = selectedTab == index, onClick = { selectedTab = index }, text = { Text(title) })
                    }
                }
            }
        }
    ) { padding ->
        if (selectedTab == 3) {
            PluginCallTracePage(Modifier.fillMaxSize(), manifest.id, padding)
        } else key(selectedTab) {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when (selectedTab) {
                    0 -> {
                        item { PluginDetailRow("插件 ID", manifest.id) }
                        item { PluginDetailRow("版本", "v${manifest.version}") }
                        item { PluginDetailRow("作者", manifest.author?.takeIf { it.isNotBlank() } ?: "未提供") }
                        item { PluginDetailRow("状态", if (manifest.enabled) "已启用" else "已停用") }
                        item { PluginDetailRow("占用空间", sizeText) }
                        item { PluginDetailRow("最低应用版本", if (manifest.minVersion > 0) "${manifest.minVersion}（仅供参考，不限制安装）" else "未限制") }
                        item { PluginDetailRow("描述", manifest.description?.takeIf { it.isNotBlank() } ?: "暂无描述") }
                    }
                    1 -> {
                        if (manifest.permissions.isEmpty()) {
                            item { Text("未请求任何权限", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        } else {
                            items(manifest.permissions.sortedWith(compareByDescending<String> { PluginPermissions.risk(it) }.thenBy { PluginPermissions.label(it) }), key = { it }) { PluginPermissionRow(it) }
                        }
                    }
                    2 -> {
                        item {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                TextButton(onClick = { refreshLogs() }, enabled = !logsBusy) { Text("刷新") }
                                TextButton(onClick = { refreshLogs(clear = true) }, enabled = !logsBusy && !logsText.isNullOrEmpty()) { Text("清空") }
                            }
                        }
                        if (logsBusy) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                        logsError?.let { message -> item { Text(message, color = MaterialTheme.colorScheme.error) } }
                        item {
                            SelectionContainer {
                                Text(logsText?.ifBlank { "暂无日志" } ?: if (logsBusy) "正在读取日志…" else "暂无日志", style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { if (!deleteBusy) showDeleteConfirm = false },
            icon = { Icon(Icons.Default.Delete, null) },
            title = { Text("删除 ${manifest.name}？") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("将停用并删除此插件及其本地数据、日志和调用轨迹，此操作无法撤销。")
                    if (deleteBusy) LinearProgressIndicator(Modifier.fillMaxWidth())
                    deleteError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !deleteBusy,
                    onClick = {
                        deleteBusy = true
                        deleteError = null
                        PluginScripts.enqueue(app, manifest.id) {
                            val result = runCatching {
                                PluginManager.uninstall(app, manifest.id)
                                check(PluginManager.manifestById(manifest.id) == null) { "插件未能完整删除，请重试" }
                            }
                            main.post {
                                if (alive.get()) {
                                    deleteBusy = false
                                    result.onSuccess {
                                        showDeleteConfirm = false
                                        onDismiss()
                                        Toast.makeText(app, "已删除 ${manifest.name}", Toast.LENGTH_SHORT).show()
                                    }.onFailure { deleteError = it.message ?: "删除失败，请重试" }
                                }
                            }
                        }
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) { Text("删除") }
            },
            dismissButton = { TextButton(onClick = { showDeleteConfirm = false }, enabled = !deleteBusy) { Text("取消") } }
        )
    }
}

@Composable
private fun PluginDetailRow(label: String, value: String) {
    Column(Modifier.padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        SelectionContainer { Text(value, style = MaterialTheme.typography.bodyMedium) }
    }
}
