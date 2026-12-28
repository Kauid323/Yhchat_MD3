@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.yhchat.canary.ui.discover

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.yhchat.canary.data.di.RepositoryFactory
import com.yhchat.canary.data.repository.LakesideChoice
import com.yhchat.canary.ui.base.SystemBarUtils
import com.yhchat.canary.ui.base.TransitionActivity
import com.yhchat.canary.ui.theme.YhchatCanaryTheme

class LakesidePublishActivity : TransitionActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        SystemBarUtils.setupTransparentSystemBars(this)
        setContent {
            val model: LakesidePublishViewModel = viewModel {
                LakesidePublishViewModel(RepositoryFactory.getLakesideRepository(applicationContext))
            }
            val state by model.uiState.collectAsStateWithLifecycle()
            LaunchedEffect(state.outcome) {
                val message = state.outcome ?: return@LaunchedEffect
                setResult(Activity.RESULT_OK)
                Toast.makeText(this@LakesidePublishActivity, message, Toast.LENGTH_SHORT).show()
                if (state.publishedId == null) {
                    startActivity(Intent(this@LakesidePublishActivity, LakesideMineActivity::class.java))
                }
                finish()
            }
            YhchatCanaryTheme { LakesideEditor(state, model, onExit = { finish() }) }
        }
    }
}

@Composable
private fun LakesideEditor(state: LakesideEditorState, model: LakesidePublishViewModel, onExit: () -> Unit) {
    val picker = state.picker
    val form = state.form
    val context = LocalContext.current
    var discard by rememberSaveable { mutableStateOf(false) }
    val scroll = rememberScrollState()
    val back: () -> Unit = {
        when {
            state.sending -> Unit
            picker != null -> model.closePicker()
            form.copy(type = 1) != LakesideForm() -> discard = true
            else -> onExit()
        }
    }
    BackHandler(onBack = back)
    Scaffold(topBar = {
        TopAppBar(
            title = { Text(if (picker == null) "发布到湖畔" else "选择${lakesideTypeLabel(picker.type)}") },
            navigationIcon = {
                IconButton(onClick = back, enabled = !state.sending) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回") }
            },
            actions = {
                if (picker == null && !state.sending) {
                    TextButton(onClick = model::review) { Text("发布") }
                }
            }
        )
    }) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).imePadding(), contentAlignment = Alignment.TopCenter) {
            when {
                picker != null -> LakesideSourceList(picker, model::choose, model::loadChoices)
                state.sending -> CenteredFeedState("正在提交到湖畔…", loading = true)
                else -> Column(Modifier.widthIn(max = 720.dp).fillMaxSize()) {
                    state.error?.let { message ->
                        Surface(color = MaterialTheme.colorScheme.errorContainer) {
                            Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(message, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                if (state.uncertain) {
                                    TextButton(onClick = {
                                        context.startActivity(Intent(context, LakesideMineActivity::class.java))
                                    }) { Text("去核对") }
                                }
                            }
                        }
                    }
                    Column(
                        modifier = Modifier.fillMaxSize().verticalScroll(scroll).padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        LakesideOptions((1..4).map(::lakesideTypeLabel), form.type - 1) {
                            model.edit(form.copy(type = it + 1))
                        }
                        if (form.type == 4) {
                            LakesideProductFields(form, model::edit, model::openPicker)
                        } else {
                            val label = lakesideTypeLabel(form.type)
                            SourceButton("选择$label", form.origins[form.type], { model.openPicker(form.type) })
                            EditorField("推荐语", form.caption, lines = 4) { model.edit(form.copy(caption = it)) }
                            Text("封面样式", style = MaterialTheme.typography.titleMedium)
                            LakesideOptions(listOf("无图", "大图", "小图"), form.coverMode) {
                                model.edit(form.copy(coverMode = it))
                            }
                        }
                        Text(
                            "发布后，其他用户可以在湖畔看到这条分享。",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
    if (state.confirmation != null) {
        val name = if (form.type == 4) form.name.trim() else form.origins[form.type]?.title.orEmpty()
        AlertDialog(
            onDismissRequest = model::cancelReview,
            title = { Text("确认发布到湖畔？") },
            text = { Text("将公开分享${lakesideTypeLabel(form.type)}「$name」。", maxLines = 5, overflow = TextOverflow.Ellipsis) },
            confirmButton = { Button(onClick = model::publish) { Text("确认发布") } },
            dismissButton = { TextButton(onClick = model::cancelReview) { Text("继续编辑") } }
        )
    }
    if (discard) {
        AlertDialog(
            onDismissRequest = { discard = false },
            title = { Text("放弃本次编辑？") },
            text = { Text("退出后不会保存这次填写的内容。") },
            confirmButton = { TextButton(onClick = onExit) { Text("放弃") } },
            dismissButton = { TextButton(onClick = { discard = false }) { Text("继续编辑") } }
        )
    }
}

@Composable
private fun LakesideSourceList(state: LakesidePickerState, onSelect: (LakesideChoice) -> Unit, load: () -> Unit) {
    LazyColumn(Modifier.widthIn(max = 720.dp).fillMaxSize(), contentPadding = PaddingValues(bottom = 28.dp)) {
        item {
            Text(
                if (state.type == 1) "仅显示你创建且可公开推荐的群聊" else "仅显示你的公开${lakesideTypeLabel(state.type)}",
                Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        items(state.choices, key = { it.id }) { choice ->
            ListItem(
                headlineContent = { Text(choice.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                supportingContent = { Text("ID：${choice.id}") },
                modifier = Modifier.clickable { onSelect(choice) }
            )
        }
        item {
            Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                when {
                    state.loading -> CircularProgressIndicator()
                    state.error != null -> {
                        Text(state.error, color = MaterialTheme.colorScheme.error)
                        TextButton(onClick = load) { Text("重试") }
                    }
                    state.more -> TextButton(onClick = load) { Text("加载更多") }
                    state.choices.isEmpty() -> Text("没有可选的${lakesideTypeLabel(state.type)}")
                }
            }
        }
    }
}

@Composable
private fun SourceButton(label: String, choice: LakesideChoice?, select: () -> Unit, clear: (() -> Unit)? = null) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedButton(onClick = select, modifier = Modifier.weight(1f)) {
            Text(choice?.title ?: label, Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
        }
        if (choice != null && clear != null) TextButton(onClick = clear) { Text("移除") }
    }
}

@Composable
private fun LakesideProductFields(form: LakesideForm, edit: (LakesideForm) -> Unit, pick: (Int) -> Unit) {
    EditorField("产品名称", form.name) { edit(form.copy(name = it)) }
    EditorField("一句话介绍", form.introduction) { edit(form.copy(introduction = it)) }
    EditorField("详细介绍", form.description, lines = 4) { edit(form.copy(description = it)) }
    EditorField("产品链接（选填）", form.url) { edit(form.copy(url = it)) }
    Text("发布目的", style = MaterialTheme.typography.titleMedium)
    LakesideOptions(listOf("分享作品", "招募内测", "寻找合作", "征集反馈"), form.purpose - 1) {
        edit(form.copy(purpose = it + 1))
    }
    Text("产品图片", style = MaterialTheme.typography.titleMedium)
    EditorField("图标网址", form.icon) { edit(form.copy(icon = it)) }
    EditorField("横幅网址", form.banner) { edit(form.copy(banner = it)) }
    EditorField("截图网址，每行一个", form.screenshots, lines = 3) { edit(form.copy(screenshots = it)) }
    Text("关联内容（可选）", style = MaterialTheme.typography.titleMedium)
    for (type in 1..2) {
        SourceButton("关联${lakesideTypeLabel(type)}", form.links[type], { pick(type) }) {
            edit(form.copy(links = form.links - type))
        }
    }
}

@Composable
private fun EditorField(label: String, value: String, lines: Int = 1, change: (String) -> Unit) {
    OutlinedTextField(
        value = value, onValueChange = change, label = { Text(label) },
        modifier = Modifier.fillMaxWidth(), singleLine = lines == 1, minLines = lines,
        shape = MaterialTheme.shapes.large
    )
}

@Composable
private fun LakesideOptions(labels: List<String>, selected: Int, change: (Int) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        labels.forEachIndexed { index, label ->
            FilterChip(selected = index == selected, onClick = { change(index) }, label = { Text(label) })
        }
    }
}
