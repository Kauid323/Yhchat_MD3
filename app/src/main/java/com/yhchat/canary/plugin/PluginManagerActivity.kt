package com.yhchat.canary.plugin

// Adapted from murexide-project/Murexide (GPL-3.0), commit 8d6819159dc0b723e4337643e68adbd66103056e.

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yhchat.canary.BuildConfig
import com.yhchat.canary.ui.base.BaseActivity
import com.yhchat.canary.ui.community.PostDetailActivity
import com.yhchat.canary.ui.theme.YhchatCanaryTheme
import java.io.File

class PluginManagerActivity : BaseActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            YhchatCanaryTheme {
                PluginManagerScreen(onBack = { finish() })
                PluginDialogHost()
            }
        }
    }

    companion object {
        fun start(context: Context) {
            context.startActivity(Intent(context, PluginManagerActivity::class.java))
        }
    }
}

private data class PendingPluginImport(val file: File, val manifest: PluginManifest)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PluginManagerScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext
    val manifests by PluginManager.manifests.collectAsState()
    var importing by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<PendingPluginImport?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val main = remember { android.os.Handler(android.os.Looper.getMainLooper()) }
    val alive = remember { java.util.concurrent.atomic.AtomicBoolean(true) }
    val latestPending by rememberUpdatedState(pending)
    DisposableEffect(Unit) {
        alive.set(true)
        onDispose {
            alive.set(false)
            latestPending?.file?.delete()
        }
    }

    fun work(block: () -> Unit) {
        PluginScripts.enqueue(app, "plugin") {
            runCatching(block).onFailure { failure ->
                main.post {
                    if (alive.get()) {
                        error = failure.message ?: "操作失败"
                        importing = false
                    }
                }
            }
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            importing = true
            work {
                val file = PluginManager.copyImport(app, uri)
                try {
                    val manifest = PluginManager.inspect(file)
                    require(manifest.minVersion <= BuildConfig.VERSION_CODE) {
                        "需要应用版本 ${manifest.minVersion}，当前 ${BuildConfig.VERSION_CODE}，无法安装"
                    }
                    main.post {
                        if (alive.get()) pending = PendingPluginImport(file, manifest) else file.delete()
                        importing = false
                    }
                } catch (failure: Throwable) {
                    file.delete()
                    throw failure
                }
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("插件管理") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回") }
                },
                actions = {
                    IconButton(onClick = {
                        context.startActivity(Intent(context, PostDetailActivity::class.java).apply {
                            putExtra("post_id", 48667)
                            putExtra("post_title", "插件开发文档")
                        })
                    }) {
                        Icon(Icons.Default.HelpOutline, "教程与开发文档")
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { if (!importing && pending == null) picker.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")) }) {
                if (importing) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                else Icon(Icons.Default.Add, "导入插件 ZIP")
            }
        }
    ) { padding ->
        if (manifests.isEmpty()) {
            Column(
                Modifier.fillMaxSize().padding(padding).padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(Icons.Default.Extension, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(16.dp))
                Text("还没有插件", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Text("点右下角按钮导入 ZIP 扩展应用功能", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(manifests, key = { it.id }) { manifest ->
                    var toggleBusy by remember(manifest.id) { mutableStateOf(false) }
                    val sizeText by produceState("读取中", manifest) {
                        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            runCatching { formatPluginSize(PluginManager.pluginDirSize(app, manifest.id)) }.getOrDefault("读取失败")
                        }
                    }
                    fun toggle() {
                        if (toggleBusy) return
                        toggleBusy = true
                        work {
                            try {
                                PluginManager.setEnabled(app, manifest.id, !manifest.enabled)
                                main.post {
                                    if (alive.get()) Toast.makeText(app, if (!manifest.enabled) "已启用 ${manifest.name}" else "已停用 ${manifest.name}", Toast.LENGTH_SHORT).show()
                                }
                            } finally {
                                main.post { toggleBusy = false }
                            }
                        }
                    }
                    Surface(
                        onClick = { toggle() },
                        enabled = !toggleBusy && !importing,
                        modifier = Modifier.fillMaxWidth().alpha(if (manifest.enabled) 1f else 0.6f),
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer
                    ) {
                        Column {
                            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                                Text(manifest.name, style = MaterialTheme.typography.titleMedium)
                                manifest.description?.takeIf { it.isNotBlank() }?.let {
                                    Spacer(Modifier.height(2.dp))
                                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis)
                                }
                                Spacer(Modifier.height(4.dp))
                                Text("v${manifest.version}${manifest.author?.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty()} · $sizeText", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                                TextButton(onClick = { PluginDetailActivity.start(context, manifest.id) }) {
                                    Icon(Icons.Default.Settings, null, Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("管理")
                                }
                                Switch(checked = manifest.enabled, onCheckedChange = { toggle() }, enabled = !toggleBusy && !importing)
                            }
                        }
                    }
                }
            }
        }
    }

    error?.let { message ->
        AlertDialog(
            onDismissRequest = { error = null },
            icon = { Icon(Icons.Default.Warning, null) },
            title = { Text("操作失败") },
            text = { Text(message) },
            confirmButton = { TextButton(onClick = { error = null }) { Text("知道了") } }
        )
    }
    pending?.let { candidate ->
        val manifest = candidate.manifest
        val existing = manifests.firstOrNull { it.id == manifest.id }
        fun dismiss() {
            candidate.file.delete()
            pending = null
        }
        AlertDialog(
            onDismissRequest = { dismiss() },
            icon = { Icon(Icons.Default.Shield, null) },
            title = { Text(if (existing != null) "覆盖安装 ${manifest.name}" else "安装 ${manifest.name}") },
            text = {
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("v${manifest.version}${manifest.author?.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty()}", style = MaterialTheme.typography.labelMedium)
                    manifest.description?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                    if (existing != null) {
                        Surface(color = MaterialTheme.colorScheme.errorContainer, shape = RoundedCornerShape(12.dp)) {
                            Text("已安装同 ID 插件 ${existing.name}（v${existing.version}）。继续将替换原插件，并清空旧插件的本地数据和日志；启用状态以新插件包为准。", Modifier.padding(12.dp), color = MaterialTheme.colorScheme.onErrorContainer, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    if (manifest.minVersion > 0) {
                        Surface(color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f), shape = RoundedCornerShape(12.dp)) {
                            Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Info, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.width(8.dp))
                                Text("要求应用版本 ≥ ${manifest.minVersion}（当前 ${BuildConfig.VERSION_CODE}）", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                    Text("该插件由第三方提供，安装后将获得以下权限：", style = MaterialTheme.typography.bodyMedium)
                    if (manifest.permissions.isEmpty()) Text("未请求任何权限", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    else manifest.permissions.sortedWith(compareByDescending<String> { PluginPermissions.risk(it) }.thenBy { PluginPermissions.label(it) }).forEach {
                        PluginPermissionRow(it)
                    }
                    if (manifest.permissions.any { PluginPermissions.risk(it) == 3 }) {
                        Surface(color = MaterialTheme.colorScheme.errorContainer, shape = RoundedCornerShape(12.dp)) {
                            Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Warning, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(if (PluginPermissions.ALL in manifest.permissions) "该插件申请了全部权限，包含以当前账号发送与撤回消息的能力，请确认来源可信后再安装。" else "该插件申请了用户 Bot 高危权限，可使用当前账号发送与撤回消息，请确认来源可信后再安装。", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    pending = null
                    importing = true
                    work {
                        try {
                            PluginManager.install(app, candidate.file).getOrThrow()
                            main.post { if (alive.get()) Toast.makeText(app, "导入成功", Toast.LENGTH_SHORT).show() }
                        } finally {
                            candidate.file.delete()
                            main.post { if (alive.get()) importing = false }
                        }
                    }
                }) { Text(if (existing != null) "覆盖安装" else "安装") }
            },
            dismissButton = { TextButton(onClick = { dismiss() }) { Text("取消") } }
        )
    }
}

internal fun formatPluginSize(bytes: Long): String = when {
    bytes >= 1024L * 1024L -> "%.1f MB".format(bytes / 1024.0 / 1024.0)
    bytes >= 1024L -> "%.1f KB".format(bytes / 1024.0)
    else -> "$bytes B"
}

@Composable
internal fun PluginPermissionRow(permission: String) {
    val accent = when (PluginPermissions.risk(permission)) {
        3 -> MaterialTheme.colorScheme.error
        2 -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.primary
    }
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp, horizontal = 12.dp), verticalAlignment = Alignment.Top) {
        Surface(color = accent.copy(alpha = 0.12f), shape = RoundedCornerShape(10.dp), modifier = Modifier.size(36.dp)) {
            Box(contentAlignment = Alignment.Center) {
                Icon(PluginPermissions.icon(permission), null, Modifier.size(20.dp), tint = accent)
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(PluginPermissions.label(permission), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(2.dp))
            Text(PluginPermissions.description(permission), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
