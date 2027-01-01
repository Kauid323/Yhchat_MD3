package com.yhchat.canary.ui.settings

import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yhchat.canary.data.translation.TranslationConfig
import com.yhchat.canary.data.translation.TranslationProtocol
import com.yhchat.canary.data.translation.TranslationProvider
import com.yhchat.canary.ui.base.BaseActivity
import com.yhchat.canary.ui.theme.YhchatCanaryTheme
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class TranslationSettingsActivity : BaseActivity() {
    private val viewModel: TranslationSettingsViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            YhchatCanaryTheme {
                SettingsHighlightProvider(
                    intent.getStringExtra(SettingsHighlightExtra),
                    intent.getStringExtra(SettingsHighlightSectionExtra)
                ) {
                    TranslationSettingsScreen(viewModel) { finish() }
                }
            }
        }
    }
}

private val TranslationProtocol.label get() = when (this) {
    TranslationProtocol.CHAT_COMPLETIONS -> "Chat Completions"
    TranslationProtocol.RESPONSES -> "Responses"
    TranslationProtocol.ANTHROPIC -> "Anthropic"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TranslationSettingsScreen(vm: TranslationSettingsViewModel, onBack: () -> Unit) {
    val draft = vm.draft
    val config = vm.config
    val listState = rememberLazyListState()
    val focus = LocalFocusManager.current
    val back = { if (draft == null) onBack() else vm.cancelEdit() }
    BackHandler(enabled = draft != null || vm.busy) { if (!vm.busy) back() }
    Scaffold(topBar = {
        TopAppBar(
            title = {
                val title = when {
                    draft == null -> "翻译 AI 设置"
                    draft.isNew -> "添加供应商"
                    else -> "编辑供应商"
                }
                Text(title, fontWeight = FontWeight.SemiBold)
            },
            navigationIcon = {
                IconButton(onClick = back, enabled = !vm.busy) {
                    if (draft == null) Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回")
                    else Icon(Icons.Default.Close, "取消编辑")
                }
            },
            actions = {
                if (draft != null) {
                    TextButton(
                        onClick = { focus.clearFocus(); vm.saveDraft() },
                        enabled = !vm.busy && !draft.fetching && draft.canSave
                    ) { Text("保存") }
                }
            }
        )
    }) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding()) {
            when {
                draft != null -> ProviderEditor(draft, !vm.busy && !draft.fetching, vm::fetchModels)
                config != null -> ProviderList(config, listState, vm)
                !vm.busy -> OutlinedButton(vm::load, Modifier.align(Alignment.Center)) { Text("重试") }
            }
            if (vm.busy || draft?.fetching == true) LinearProgressIndicator(Modifier.fillMaxWidth())
        }
    }
    vm.error?.let { message ->
        AlertDialog(
            onDismissRequest = { vm.error = null },
            title = { Text("操作失败") },
            text = { Text(message) },
            confirmButton = { TextButton(onClick = { vm.error = null }) { Text("知道了") } }
        )
    }
}

@Composable
private fun ProviderList(config: TranslationConfig, state: LazyListState, vm: TranslationSettingsViewModel) {
    var language by remember { mutableStateOf<String?>(null) }
    var deleting by remember { mutableStateOf<TranslationProvider?>(null) }
    val providers = config.providers
    LazyColumn(
        state = state, modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SettingsGroup(items = listOf(
                {
                    SettingsItemCell(Icons.Default.Translate, "目标语言", config.targetLanguage, {
                        if (!vm.busy) language = config.targetLanguage
                    })
                },
                {
                    SettingsItemCell(Icons.Default.Add, "添加供应商", "自定义 API 地址、协议和模型", { vm.edit() })
                }
            ))
            Column(Modifier.padding(horizontal = 20.dp).settingsSearchHighlight("翻译 AI 设置")) {
                Text("调用优先级", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                Text(
                    "仅当你点击「翻译」时，消息文字才会发送给已启用的第三方供应商。按从上到下的顺序调用，失败后尝试下一家。",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (providers.none { it.enabled }) {
                    Text("请先添加并启用供应商。", style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        itemsIndexed(providers, key = { _, item -> item.id }) { index, provider ->
            Surface(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh
            ) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("${index + 1}. ${provider.name}", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "${provider.protocol.label} · ${provider.model}", maxLines = 2,
                                overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = provider.enabled, enabled = !vm.busy,
                            modifier = Modifier.semantics { contentDescription = "启用${provider.name}" },
                            onCheckedChange = { checked -> vm.updateProviders { set(index, provider.copy(enabled = checked)) } }
                        )
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        IconButton(enabled = !vm.busy && index > 0, onClick = {
                            vm.updateProviders { add(index - 1, removeAt(index)) }
                        }) { Icon(Icons.Default.ArrowUpward, "上移") }
                        IconButton(enabled = !vm.busy && index < providers.lastIndex, onClick = {
                            vm.updateProviders { add(index + 1, removeAt(index)) }
                        }) { Icon(Icons.Default.ArrowDownward, "下移") }
                        IconButton(enabled = !vm.busy, onClick = { vm.edit(provider) }) { Icon(Icons.Default.Edit, "编辑") }
                        IconButton(enabled = !vm.busy, onClick = { deleting = provider }) { Icon(Icons.Default.Delete, "删除") }
                    }
                }
            }
        }
    }
    language?.let { value ->
        AlertDialog(
            onDismissRequest = { language = null },
            title = { Text("目标语言") },
            text = {
                OutlinedTextField(
                    value, { language = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    label = { Text("语言名称") }, placeholder = { Text("例如：简体中文") }
                )
            },
            confirmButton = {
                TextButton(enabled = value.isNotBlank(), onClick = {
                    vm.setLanguage(value)
                    language = null
                }) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { language = null }) { Text("取消") } }
        )
    }
    deleting?.let { provider ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("删除供应商？") },
            text = { Text("将删除「${provider.name}」及其保存的 API Key。") },
            confirmButton = {
                TextButton(onClick = {
                    vm.updateProviders { remove(provider) }
                    deleting = null
                }) { Text("删除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("取消") } }
        )
    }
}

@Composable
private fun ProviderEditor(draft: TranslationProviderDraft, enabled: Boolean, fetch: () -> Unit) {
    val provider = draft.provider
    val focus = LocalFocusManager.current
    val matches = remember(provider.models, draft.manualModel) {
        val query = draft.manualModel.trim()
        if (query.isEmpty()) provider.models else provider.models.filter { it.contains(query, ignoreCase = true) }
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            OutlinedTextField(
                provider.name, { draft.provider = draft.provider.copy(name = it) }, Modifier.fillMaxWidth(),
                enabled = enabled, label = { Text("供应商名称") }, singleLine = true
            )
        }
        item {
            OutlinedTextField(
                provider.baseUrl, draft::changeAddress, Modifier.fillMaxWidth(), enabled = enabled,
                label = { Text("API Base URL") }, placeholder = { Text("https://example.com/v1") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri), singleLine = true,
                supportingText = {
                    Text("仅支持 HTTPS。根地址自动补 /v1，其他前缀按原样使用，也可粘贴完整接口地址。更改地址后需重新填写密钥。")
                }
            )
        }
        item {
            OutlinedSecureTextField(
                state = draft.keyState, modifier = Modifier.fillMaxWidth(), enabled = enabled,
                label = { Text("API Key（可选）") },
                isError = draft.needsKeyDecision,
                textObfuscationMode = TextObfuscationMode.Hidden,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                supportingText = {
                    Text(when {
                        draft.needsKeyDecision -> "地址已更改，请填写新密钥或点「清空」"
                        !provider.hasApiKey -> "如无需密钥可留空"
                        draft.newKey.isNotBlank() -> "保存后替换原密钥"
                        draft.clearKey -> "保存后清空原密钥"
                        else -> "已设置，留空保留原密钥"
                    })
                },
                trailingIcon = if (provider.hasApiKey && draft.newKey.isBlank()) {
                    { TextButton(enabled = enabled, onClick = { draft.clearKey = !draft.clearKey }) {
                        Text(if (draft.clearKey) "撤销" else "清空")
                    } }
                } else null
            )
        }
        item {
            Text("协议", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            TranslationProtocol.entries.forEach { protocol ->
                ChoiceRow(protocol.label, protocol == provider.protocol, enabled) {
                    draft.provider = draft.provider.copy(protocol = protocol)
                }
            }
            OutlinedButton(
                onClick = { focus.clearFocus(); fetch() }, enabled = enabled && draft.canFetch,
                modifier = Modifier.fillMaxWidth()
            ) { Text(if (draft.fetching) "正在获取模型…" else "自动获取模型") }
        }
        item {
            OutlinedTextField(
                draft.manualModel, { draft.manualModel = it }, Modifier.fillMaxWidth(), enabled = enabled,
                label = { Text("搜索或手动添加模型 ID") }, singleLine = true,
                trailingIcon = {
                    TextButton(enabled = enabled && draft.manualModel.isNotBlank(), onClick = {
                        focus.clearFocus()
                        draft.addModels(listOf(draft.manualModel), selectFirst = true)
                    }) { Text("添加并选用") }
                }
            )
        }
        item {
            Text(
                if (provider.model.isBlank()) "请获取或手动添加模型" else "当前模型：${provider.model}",
                style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary
            )
        }
        items(matches, key = { it }) { model ->
            ChoiceRow(model, model == provider.model, enabled) {
                draft.provider = draft.provider.copy(model = model)
                draft.manualModel = ""
            }
        }
    }
}

@Composable
private fun ChoiceRow(label: String, selected: Boolean, enabled: Boolean, select: () -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = select)
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        RadioButton(selected = selected, onClick = null, enabled = enabled)
        Text(label)
    }
}
