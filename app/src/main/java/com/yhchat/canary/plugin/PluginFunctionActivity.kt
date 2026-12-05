package com.yhchat.canary.plugin

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.yhchat.canary.ui.base.BaseActivity
import kotlinx.coroutines.flow.collect
import com.yhchat.canary.ui.theme.YhchatCanaryTheme

class PluginFunctionActivity : BaseActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val entryId = intent.getStringExtra("entry_id").orEmpty()
        setContent {
            YhchatCanaryTheme {
                PluginFunctionScreen(entryId) { finish() }
                PluginDialogHost()
            }
        }
    }
    companion object {
        fun start(context: Context, entryId: String) {
            context.startActivity(Intent(context, PluginFunctionActivity::class.java).putExtra("entry_id", entryId))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PluginFunctionScreen(entryId: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val plugins by PluginSession.plugins.collectAsState()
    val entries by PluginManager.functions.collectAsState()
    val tick by PluginSession.pageTick.collectAsState()
    val entry = entries.firstOrNull { it.id == entryId }
    val plugin = plugins.firstOrNull { owner -> owner.pages.any { it.id == entryId } }
    Scaffold(topBar = {
        TopAppBar(title = { Text(entry?.title ?: "插件页面") }, navigationIcon = {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回") }
        })
    }) { padding ->
        if (entry == null || plugin == null) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) { Text("入口不存在或插件已停用") }
        } else {
            var runtime by remember(plugin, entry) { mutableStateOf<PluginScriptSession?>(null) }
            DisposableEffect(context, plugin, entry) {
                val session = PluginScripts.openPage(context, plugin.manifest.id, entry)
                runtime = session
                onDispose { session.close() }
            }
            LaunchedEffect(tick, runtime) { runtime?.refresh() }
            runtime?.let { session ->
                val rendered by session.content.collectAsState()
                Column(Modifier.fillMaxSize().padding(padding)) {
                    rendered.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        PluginWidgetRenderer(rendered.widget, plugin.manifest.id, rendered.env)
                    }
                }
            }
        }
    }
}

@Composable
fun PluginDialogHost() {
    val context = LocalContext.current
    var pending by remember { mutableStateOf<PluginSession.PendingDialog?>(null) }
    LaunchedEffect(Unit) {
        PluginSession.dialogs.collect { pending = it }
    }
    pending?.let { dialog ->
        AlertDialog(
            onDismissRequest = {
                PluginSession.dismissPendingDialog(dialog.pluginId)
                pending = null
            },
            title = { Text(dialog.action.title.ifBlank { "提示" }) },
            text = { Text(dialog.action.message) },
            confirmButton = {
                TextButton(onClick = {
                    PluginSession.confirmPendingDialog(context, dialog.pluginId)
                    pending = null
                }) { Text(dialog.action.confirmText.ifBlank { "确定" }) }
            },
            dismissButton = {
                TextButton(onClick = {
                    PluginSession.dismissPendingDialog(dialog.pluginId)
                    pending = null
                }) { Text(dialog.action.cancelText.ifBlank { "取消" }) }
            }
        )
    }
}
