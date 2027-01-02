package com.yhchat.canary.ui.settings

import android.content.Context
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.OpenMultipleDocuments
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.yhchat.canary.ui.components.MtsxEntry
import com.yhchat.canary.ui.components.MtsxStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

// Keep potentially large sources out of the saved-instance-state Bundle.
private class MtsxDraft(val entry: MtsxEntry?) {
    private val initial = entry?.source ?: """
        {
            name: ["示例", ".demo"]
            contains: [
                {match: keywordsToRegex("if else return"), 0: "keyword"}
                {builtin: #QUOTED_STRING#}
                {number: "10|F"}
            ]
        }
    """.trimIndent()
    var source by mutableStateOf(initial)
    val changed get() = source != initial
}

private class MtsxScreenModel(private val context: Context) : ViewModel() {
    var draft by mutableStateOf<MtsxDraft?>(null)
    var error by mutableStateOf<String?>(null)
    var busy by mutableStateOf(false)
        private set
    var loaded by mutableStateOf(false)
        private set
    val messages = SnackbarHostState()

    init { load() }

    fun load() = perform("加载") {
        MtsxStore.load(context)
        loaded = true
    }

    fun importFiles(uris: List<Uri>) {
        if (uris.isEmpty()) return
        perform("导入") {
            val failures = mutableListOf<String>()
            uris.forEachIndexed { index, uri ->
                try {
                    MtsxStore.importFile(context, uri)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    failures += "第 ${index + 1} 项：${e.localizedMessage ?: "无法读取文件"}"
                }
            }
            if (failures.isEmpty()) {
                viewModelScope.launch { messages.showSnackbar("已导入 ${uris.size} 个文件") }
            } else {
                error = "成功 ${uris.size - failures.size} 个，失败 ${failures.size} 个\n\n" +
                    failures.joinToString("\n")
            }
        }
    }

    fun save(editor: MtsxDraft) = perform("保存") {
        MtsxStore.save(context, editor.entry?.id, editor.source)
        draft = null
    }

    fun remove(entry: MtsxEntry) = perform("删除") {
        MtsxStore.remove(context, entry.id)
    }

    fun toggle(entry: MtsxEntry, enabled: Boolean) = perform("更新") {
        MtsxStore.setEnabled(context, entry.id, enabled)
    }

    private fun perform(action: String, block: suspend () -> Unit) {
        if (busy) return
        busy = true
        viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = "$action 失败：${e.localizedMessage ?: "请重试"}"
            } finally {
                busy = false
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MtsxScreen(onBack: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val model = viewModel { MtsxScreenModel(context) }
    val entries by MtsxStore.entries.collectAsStateWithLifecycle()
    val picker = rememberLauncherForActivityResult(OpenMultipleDocuments(), model::importFiles)
    val editor = model.draft
    val ready = model.loaded && !model.busy
    var deleting by remember { mutableStateOf<MtsxEntry?>(null) }
    var discarding by remember { mutableStateOf(false) }

    fun back() {
        when {
            model.busy -> return
            editor == null -> onBack()
            editor.changed -> discarding = true
            else -> model.draft = null
        }
    }
    BackHandler { back() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        if (editor == null) "MTSX 管理" else editor.entry?.name ?: "新建 MTSX",
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    IconButton(onClick = ::back, enabled = !model.busy) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回")
                    }
                },
                actions = {
                    if (editor != null) {
                        Button(
                            onClick = { model.save(editor) },
                            shapes = ButtonDefaults.shapes(),
                            enabled = ready && (editor.entry == null || editor.changed) && editor.source.isNotBlank(),
                            modifier = Modifier.padding(end = 12.dp)
                        ) { Text("保存") }
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(model.messages) }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding()) {
            if (model.busy) LinearWavyProgressIndicator(modifier = Modifier.fillMaxWidth())
            if (editor != null) {
                OutlinedTextField(
                    value = editor.source,
                    onValueChange = { editor.source = it },
                    readOnly = model.busy,
                    modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 8.dp),
                    label = { Text(if (editor.changed) "MTSX 源码 · 未保存" else "MTSX 源码") },
                    textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, autoCorrectEnabled = false),
                    shape = MaterialTheme.shapes.large
                )
            } else if (!model.loaded) {
                if (!model.busy) {
                    Button(onClick = model::load, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                        Text("重新加载")
                    }
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text(if (entries.isEmpty()) "可多选 .mtsx 文件，导入后按名称或扩展名匹配代码块。"
                                     else "已启用 ${entries.count { it.enabled }} / ${entries.size}  ·  点按语法编辑副本",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        shapes = ButtonDefaults.shapes(),
                                        onClick = {
                                            try {
                                                picker.launch(arrayOf("*/*"))
                                            } catch (e: Exception) {
                                                model.error = e.localizedMessage ?: "无法打开文件选择器"
                                            }
                                        },
                                        enabled = ready,
                                        modifier = Modifier.weight(1f),
                                        contentPadding = PaddingValues(8.dp)
                                    ) {
                                        Icon(Icons.Default.FileOpen, null, Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("导入")
                                    }
                                    FilledTonalButton(
                                        shapes = ButtonDefaults.shapes(),
                                        onClick = { model.draft = MtsxDraft(null) },
                                        enabled = ready,
                                        modifier = Modifier.weight(1f),
                                        contentPadding = PaddingValues(8.dp)
                                    ) {
                                        Icon(Icons.Default.Add, null, Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("新建")
                                    }
                                }
                        }
                        Spacer(Modifier.height(18.dp))
                    }
                    itemsIndexed(entries, key = { _, item -> item.id }) { index, entry ->
                        val top = if (index == 0) 24.dp else 4.dp
                        val bottom = if (index == entries.lastIndex) 24.dp else 4.dp
                        Surface(
                            onClick = { model.draft = MtsxDraft(entry) },
                            enabled = ready,
                            shape = RoundedCornerShape(top, top, bottom, bottom),
                            color = MaterialTheme.colorScheme.surfaceContainer
                        ) {
                            Row(
                                Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f).padding(end = 8.dp)) {
                                    Text(entry.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        entry.extensions.joinToString(" · ").ifBlank { "未指定扩展名" },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2, overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Switch(
                                    checked = entry.enabled,
                                    onCheckedChange = { model.toggle(entry, it) },
                                    enabled = ready,
                                    modifier = Modifier.semantics { contentDescription = "启用 ${entry.name}" }
                                )
                                IconButton(onClick = { deleting = entry }, enabled = ready) {
                                    Icon(Icons.Default.Delete, "删除 ${entry.name}", tint = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    val target = deleting
    if (target != null || discarding) {
        fun dismiss() {
            deleting = null
            discarding = false
        }
        AlertDialog(
            onDismissRequest = ::dismiss,
            title = { Text(if (target != null) "删除语法规则？" else "放弃更改？") },
            text = { Text(if (target != null) "删除「${target.name}」后无法恢复。" else "尚未保存的源码更改将丢失。") },
            confirmButton = {
                TextButton(onClick = {
                    dismiss()
                    if (target != null) model.remove(target) else model.draft = null
                }) { Text(if (target != null) "删除" else "放弃", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = ::dismiss) { Text("取消") } }
        )
    }
    model.error?.let { message ->
        AlertDialog(
            onDismissRequest = { model.error = null },
            title = { Text("操作未完成") },
            text = { Text(message, Modifier.verticalScroll(rememberScrollState())) },
            confirmButton = { TextButton(onClick = { model.error = null }) { Text("知道了") } }
        )
    }
}
