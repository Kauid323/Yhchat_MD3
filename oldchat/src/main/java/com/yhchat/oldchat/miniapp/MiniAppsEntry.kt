package com.yhchat.oldchat.miniapp

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import kotlinx.coroutines.*

@Composable
fun MiniAppsEntry(account: String) = key(account) {
    var open by rememberSaveable { mutableStateOf(false) }
    TextButton(onClick = { open = true }) { Text("小程序") }
    if (open) {
        var active by remember { mutableStateOf<MiniPackage?>(null) }
        val pkg = active
        Dialog(onDismissRequest = { if (pkg == null) open = false },
            properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false, dismissOnBackPress = pkg == null)) {
            Surface(Modifier.fillMaxSize()) {
                if (pkg == null) Library(account, { open = false }) { active = it }
                else Player(pkg) { active = null }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Library(account: String, close: () -> Unit, launch: (MiniPackage) -> Unit) {
    val context = LocalContext.current.applicationContext
    val store = remember(account) { MiniPackages(context, account) }
    val scope = rememberCoroutineScope()
    var packages by remember { mutableStateOf(emptyList<MiniPackage>()) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var removing by remember { mutableStateOf<MiniPackage?>(null) }
    var importing by remember { mutableStateOf(false) }
    fun refresh(action: () -> Unit = {}) {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            try { packages = withContext(Dispatchers.IO) { action(); store.installed() } }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { error = e.message ?: "读取小程序失败" }
            finally { busy = false }
        }
    }
    LaunchedEffect(store) { refresh() }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) refresh {
            require(uri.scheme == "content") { "请从系统文件选择器选择小程序包" }
            checkNotNull(context.contentResolver.openInputStream(uri)) { "无法读取文件" }.use { store.install(it) }
        }
    }
    Column {
        TopAppBar(title = { Text("小程序") }, navigationIcon = {
            IconButton(onClick = close) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回") }
        }, actions = { TextButton(enabled = !busy, onClick = { importing = true }) { Text("导入 .cip") } })
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        error?.let { Text(it, Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error) }
        if (packages.isEmpty() && !busy) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("还没有小程序，点右上角导入本地 .cip 包")
        }
        LazyColumn {
            items(packages, key = { it.id }) { pkg ->
                ListItem(modifier = Modifier.clickable(enabled = !busy) { launch(pkg) },
                    headlineContent = { Text(pkg.name) },
                    supportingContent = { Text(listOf(pkg.versionName, pkg.description).filter { it.isNotBlank() }.joinToString(" · "), maxLines = 2, overflow = TextOverflow.Ellipsis) },
                    leadingContent = { if (pkg.icon != null) AsyncImage(pkg.icon, null, Modifier.size(44.dp)) else Text(pkg.name.take(1)) },
                    trailingContent = { TextButton(enabled = !busy, onClick = { removing = pkg }) { Text("卸载") } })
            }
        }
    }
    if (importing) AlertDialog(onDismissRequest = { importing = false }, title = { Text("导入本地小程序") },
        text = { Text("只导入可信来源的包。相同 ID 的包会替换已安装版本，并可读取该小程序保存的数据。") },
        confirmButton = { TextButton(onClick = { importing = false; picker.launch(arrayOf("*/*")) }) { Text("选择文件") } },
        dismissButton = { TextButton(onClick = { importing = false }) { Text("取消") } })
    removing?.let { pkg ->
        AlertDialog(onDismissRequest = { removing = null }, title = { Text("卸载${pkg.name}？") },
            text = { Text("本地数据会保留，重新安装相同 ID 的包后仍可读取。") },
            confirmButton = { TextButton(onClick = { removing = null; refresh { store.remove(pkg) } }) { Text("卸载") } },
            dismissButton = { TextButton(onClick = { removing = null }) { Text("取消") } })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Player(pkg: MiniPackage, close: () -> Unit) {
    val context = LocalContext.current.applicationContext
    var generation by remember { mutableIntStateOf(0) }
    val runtime = remember(pkg, generation) { MiniRuntime(context, pkg, close) }
    DisposableEffect(runtime) {
        runtime.start()
        onDispose { runtime.dispose() }
    }
    val page = runtime.page
    val error = runtime.errorText
    val back: () -> Unit = { if (error != null || page == null) close() else runtime.signal("back") }
    androidx.activity.compose.BackHandler(onBack = back)
    Column(Modifier.fillMaxSize().imePadding()) {
        TopAppBar(title = {
            Column {
                Text(page?.props?.get("title") as? String ?: pkg.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                (page?.props?.get("subtitle") as? String)?.let { Text(it, style = MaterialTheme.typography.labelSmall, maxLines = 1) }
            }
        }, navigationIcon = { IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回") } }, actions = {
            if (page != null) (page.props["actions"] as? List<*>)?.take(3)?.forEachIndexed { index, action ->
                TextButton(onClick = { page.event("_action", index + 1) }) { Text(action.toString().take(6)) }
            }
            IconButton(onClick = close) { Icon(Icons.Default.Close, "关闭小程序") }
        })
        when {
            error != null -> Column(Modifier.padding(16.dp)) {
                Text("小程序运行出错", style = MaterialTheme.typography.titleMedium)
                Button(onClick = { generation++ }) { Text("重新加载") }
                Text(error, maxLines = 15, overflow = TextOverflow.Ellipsis)
            }
            page == null -> CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))
            else -> key(page) { MiniWidget(page, Modifier.weight(1f).fillMaxWidth()) }
        }
    }
    runtime.prompt?.let { request -> key(request) { Prompt(request) } }
}

@Composable
private fun Prompt(request: MiniPrompt) {
    var value by remember { mutableStateOf(request.text) }
    val cancel = { request.answer(if (request.kind == "confirm") false else null) }
    AlertDialog(onDismissRequest = cancel, title = { Text(request.title) }, text = {
        Column {
            if (request.message.isNotEmpty()) Text(request.message)
            if (request.kind == "prompt") OutlinedTextField(value, { value = it.take(request.max) }, placeholder = { Text(request.hint) })
            LazyColumn(Modifier.heightIn(max = 320.dp)) {
                items(request.choices.size) { i -> TextButton(onClick = { request.answer(i + 1) }, modifier = Modifier.fillMaxWidth()) { Text(request.choices[i]) } }
            }
        }
    }, confirmButton = {
        if (request.choices.isEmpty()) TextButton(onClick = { request.answer(if (request.kind == "prompt") value else true) }) { Text(request.ok) }
    }, dismissButton = { if (request.kind != "alert") TextButton(onClick = cancel) { Text(request.cancel) } })
}
