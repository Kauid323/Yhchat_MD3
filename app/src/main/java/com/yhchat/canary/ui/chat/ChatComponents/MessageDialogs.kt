package com.yhchat.canary.ui.chat.ChatComponents

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.weight
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.yhchat.canary.data.model.ChatMessage
import com.yhchat.canary.ui.chat.ChatViewModel
import com.yhchat.canary.ui.components.MessageTypeSelector

/**
 * 消息编辑历史：使用 ModalBottomSheet 展示每次编辑的类型和文本差异。
 * API 返回的是每次编辑前的旧内容，因此按时间排序后，用下一版内容作为比较目标。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditHistoryDialog(
    message: ChatMessage,
    onDismiss: () -> Unit
) {
    val viewModel: ChatViewModel = viewModel()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)
    var editRecords by remember(message.msgId) { mutableStateOf<List<com.yhchat.canary.data.model.MessageEditRecord>>(emptyList()) }
    var isLoading by remember(message.msgId) { mutableStateOf(true) }
    var errorMessage by remember(message.msgId) { mutableStateOf<String?>(null) }

    LaunchedEffect(message.msgId) {
        isLoading = true
        errorMessage = null
        viewModel.getMessageEditHistory(message.msgId).fold(
            onSuccess = { records ->
                editRecords = records.sortedBy { it.msgTime }
                isLoading = false
            },
            onFailure = { error ->
                errorMessage = error.message ?: "加载编辑历史失败"
                isLoading = false
            }
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = 2.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 220.dp, max = 720.dp)
                .padding(horizontal = 16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text("编辑历史", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(
                        "${editMessageTypeLabel(message.contentType)} · ${message.msgId.takeLast(8)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                TextButton(onClick = onDismiss) { Text("关闭") }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
                when {
                    isLoading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                    errorMessage != null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(errorMessage.orEmpty(), color = MaterialTheme.colorScheme.error)
                    }
                    editRecords.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("暂无编辑历史", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    else -> {
                        LazyColumn(
                            modifier = Modifier.fillMaxWidth(),
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            items(
                                items = editRecords,
                                key = { record -> "edit_${record.id}_${record.msgId}_${record.msgTime}_${record.contentOld.hashCode()}" }
                            ) { record ->
                                val index = editRecords.indexOf(record)
                                val next = editRecords.getOrNull(index + 1)
                                EditRecordItem(
                                    record = record,
                                    newContent = next?.contentOld ?: com.google.gson.Gson().toJson(message.content),
                                    newType = next?.contentType ?: message.contentType
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private data class EditDiff(val deleted: String, val added: String)

private fun editMessageTypeLabel(type: Int): String = when (type) {
    1 -> "文本消息"
    2 -> "图片消息"
    3 -> "Markdown消息"
    4 -> "文件消息"
    5 -> "表单消息"
    6 -> "文章消息"
    7 -> "表情消息"
    8 -> "HTML消息"
    10 -> "视频消息"
    11 -> "语音消息"
    13 -> "语音通话"
    14 -> "A2UI消息"
    else -> "消息类型 $type"
}

private fun editContentText(raw: String): String {
    val json = runCatching { org.json.JSONObject(raw) }.getOrNull() ?: return raw
    val keys = listOf("text", "title", "postTitle", "fileName", "url", "audioUrl", "imageUrl", "videoUrl", "content")
    return keys.firstNotNullOfOrNull { key -> json.optString(key).takeIf { it.isNotBlank() } }
        ?: raw.takeIf { it.isNotBlank() }.orEmpty()
}

private fun editDiff(old: String, new: String): EditDiff {
    if (old == new) return EditDiff("", "")
    var prefix = 0
    val limit = minOf(old.length, new.length)
    while (prefix < limit && old[prefix] == new[prefix]) prefix++
    var suffix = 0
    while (suffix < old.length - prefix && suffix < new.length - prefix &&
        old[old.length - 1 - suffix] == new[new.length - 1 - suffix]) suffix++
    val oldEnd = old.length - suffix
    val newEnd = new.length - suffix
    return EditDiff(old.substring(prefix, oldEnd), new.substring(prefix, newEnd))
}

/** One edit card with explicit deletion/addition sections instead of an opaque old-content dump. */
@Composable
private fun EditRecordItem(
    record: com.yhchat.canary.data.model.MessageEditRecord,
    newContent: String,
    newType: Int
) {
    val oldText = remember(record) { editContentText(record.contentOld) }
    val newText = remember(newContent) { editContentText(newContent) }
    val diff = remember(oldText, newText) { editDiff(oldText, newText) }
    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("编辑于 ${formatTimestamp(record.msgTime)}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                Text(
                    if (record.contentType == newType) editMessageTypeLabel(newType)
                    else "${editMessageTypeLabel(record.contentType)} → ${editMessageTypeLabel(newType)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (diff.deleted.isBlank() && diff.added.isBlank() && record.contentType == newType) {
                Text("内容没有文本变化", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                if (diff.deleted.isNotBlank()) {
                    DiffBlock("删除", diff.deleted, MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer)
                }
                if (diff.added.isNotBlank()) {
                    DiffBlock("新增", diff.added, MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer)
                }
                if (diff.deleted.isBlank() && diff.added.isBlank()) {
                    Text("消息类型发生变化", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun DiffBlock(label: String, text: String, background: androidx.compose.ui.graphics.Color, foreground: androidx.compose.ui.graphics.Color) {
    Surface(color = background, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 11.dp, vertical = 9.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = foreground)
            SelectionContainer { Text(text, style = MaterialTheme.typography.bodyMedium, color = foreground) }
        }
    }
}

/**
 * 语音转文字对话框
 */
@Composable
fun SpeechToTextDialog(
    isProcessing: Boolean,
    progress: String,
    result: String?,
    onDismiss: () -> Unit,
    onCopyResult: (String) -> Unit,
    onInsertToInput: (String) -> Unit
) {
    AlertDialog(
        onDismissRequest = { if (!isProcessing) onDismiss() },
        title = {
            Text(
                text = "语音转文字",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 100.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (isProcessing) {
                    // 处理中状态
                    CircularProgressIndicator(
                        modifier = Modifier.size(48.dp)
                    )
                    Text(
                        text = progress,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else if (result != null) {
                    // 识别成功
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = result,
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                } else {
                    // 识别失败
                    Text(
                        text = progress,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            if (!isProcessing && result != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { onCopyResult(result) }) {
                        Text("复制")
                    }
                    TextButton(onClick = { onInsertToInput(result) }) {
                        Text("插入输入框")
                    }
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isProcessing
            ) {
                Text(if (isProcessing) "后台运行" else "关闭")
            }
        }
    )
}

/**
 * 消息编辑对话框
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MessageEditDialog(
    message: ChatMessage,
    onDismiss: () -> Unit,
    onConfirm: (String, Int) -> Unit  // content, contentType
) {
    var editedContent by remember { mutableStateOf(message.content.text ?: "") }
    var selectedContentType by remember { mutableStateOf(message.contentType) }
    
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "编辑消息",
                style = MaterialTheme.typography.titleMedium
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                MessageTypeSelector(
                    selectedType = selectedContentType,
                    onTypeSelected = { selectedContentType = it }
                )
                
                // 消息内容输入框
                OutlinedTextField(
                    value = editedContent,
                    onValueChange = { editedContent = it },
                    label = { Text("消息内容") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(120.dp),
                    maxLines = 5,
                    singleLine = false
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (editedContent.isNotBlank()) {
                        onConfirm(editedContent.trim(), selectedContentType)
                    }
                },
                enabled = editedContent.isNotBlank()
            ) {
                Text("确定")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        }
    )
}

/**
 * 消息图片预览对话框
 */
@Composable
fun MessageImagePreviewDialog(
    bitmap: Bitmap,
    selectedCount: Int,
    chatName: String,
    onDismiss: () -> Unit,
    onSave: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "消息图片预览",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 500.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // 详细信息
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "来源: $chatName",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "共 $selectedCount 条消息",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "图片尺寸: ${bitmap.width} × ${bitmap.height}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                // 图片预览（可滚动）
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .clip(RoundedCornerShape(8.dp))
                        .border(
                            1.dp,
                            MaterialTheme.colorScheme.outline.copy(alpha = 0.3f),
                            RoundedCornerShape(8.dp)
                        )
                        .verticalScroll(rememberScrollState())
                ) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = "消息图片",
                        modifier = Modifier.fillMaxWidth(),
                        contentScale = ContentScale.FillWidth
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = onSave) {
                Icon(
                    imageVector = Icons.Default.Download,
                    contentDescription = "保存",
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text("保存到本地")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("关闭")
            }
        }
    )
}
