package com.yhchat.canary.ui.chat.ChatComponents

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.yhchat.canary.data.model.ChatMessage
import com.yhchat.canary.data.model.MessageEditRecord
import com.yhchat.canary.ui.chat.ChatViewModel
import com.yhchat.canary.ui.components.MessageTypeSelector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject

private data class EditComparison(
    val time: Long,
    val oldType: Int,
    val newType: Int,
    val before: String,
    val after: String,
    val diff: MessageEditDiff
)

// Each record holds the version BEFORE that edit. Pair chronologically, then show newest first.
private suspend fun editComparisons(records: List<MessageEditRecord>, message: ChatMessage) =
    withContext(Dispatchers.Default) {
        val ordered = records.sortedWith(compareBy<MessageEditRecord> { it.msgTime }.thenBy { it.createTime }.thenBy { it.id })
        val text = ordered.map { editContentText(it.contentOld) }
        val latest = message.content.run {
            this.text ?: listOfNotNull(postTitle, postContent).takeIf { it.isNotEmpty() }?.joinToString("\n")
                ?: fileName ?: imageUrl ?: audioUrl ?: videoUrl ?: stickerUrl ?: fileUrl.orEmpty()
        }
        ordered.mapIndexed { index, record ->
            ensureActive()
            val before = text[index]
            val after = text.getOrNull(index + 1) ?: latest
            EditComparison(
                record.msgTime, record.contentType, ordered.getOrNull(index + 1)?.contentType ?: message.contentType,
                before, after, messageEditDiff(before, after)
            )
        }.asReversed()
    }

private fun editContentText(raw: String): String {
    val json = runCatching { JSONObject(raw) }.getOrNull() ?: return raw
    fun field(vararg names: String) = names.firstNotNullOfOrNull { json.opt(it) as? String }
    field("text")?.let { return it }
    val post = listOfNotNull(field("postTitle", "post_title", "title"), field("postContent", "post_content", "content"))
    if (post.isNotEmpty()) return post.joinToString("\n")
    return field("fileName", "file_name", "url", "imageUrl", "image_url", "audioUrl", "audio_url",
        "videoUrl", "video_url", "stickerUrl", "sticker_url", "fileUrl", "file_url") ?: raw
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditHistoryDialog(message: ChatMessage, onDismiss: () -> Unit) {
    val viewModel: ChatViewModel = hiltViewModel()
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
    )
    var history by remember(message.msgId, message.editTime) { mutableStateOf<Result<List<EditComparison>>?>(null) }
    var retry by remember(message.msgId) { mutableStateOf(0) }
    LaunchedEffect(message.msgId, message.editTime, retry) {
        history = null
        val records = viewModel.getMessageEditHistory(message.msgId)
        ensureActive()
        history = records.map { editComparisons(it, message) }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        val result = history
        val edits = result?.getOrNull().orEmpty()
        val styles = editMarkStyles()
        Column(Modifier.fillMaxWidth().heightIn(min = 220.dp, max = 720.dp).padding(horizontal = 16.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("编辑历史", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                TextButton(onClick = onDismiss) { Text("关闭") }
            }
            if (edits.isNotEmpty()) {
                Row(Modifier.padding(top = 4.dp, bottom = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    EditLegend("修改", styles.getValue(EditKind.Modified))
                    EditLegend("删除", styles.getValue(EditKind.Removed))
                    EditLegend("新增", styles.getValue(EditKind.Added))
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Box(Modifier.fillMaxWidth().weight(1f, fill = false), contentAlignment = Alignment.Center) {
                when {
                    result == null -> CircularProgressIndicator(Modifier.padding(36.dp))
                    result.isFailure -> Column(
                        Modifier.padding(vertical = 24.dp), horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(result.exceptionOrNull()?.message ?: "加载编辑历史失败", color = MaterialTheme.colorScheme.error)
                        TextButton(onClick = { retry++ }) { Text("重试") }
                    }
                    edits.isEmpty() -> Text("暂无编辑历史", Modifier.padding(36.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    else -> LazyColumn(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(20.dp)
                    ) {
                        itemsIndexed(edits) { index, edit ->
                            EditRecordItem(edit, latest = index == 0, styles = styles)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun editMarkStyles(): Map<EditKind, SpanStyle> {
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    return remember(dark) {
        mapOf(
            EditKind.Modified to SpanStyle(
                color = if (dark) Color(0xFFFFE2A3) else Color(0xFF654000),
                background = if (dark) Color(0xFF59431A) else Color(0xFFFFE6A5),
                fontWeight = FontWeight.Bold
            ),
            EditKind.Removed to SpanStyle(
                color = if (dark) Color(0xFFFFDAD6) else Color(0xFF891D27),
                background = if (dark) Color(0xFF63252B) else Color(0xFFFFDAD8),
                textDecoration = TextDecoration.LineThrough
            ),
            EditKind.Added to SpanStyle(
                color = if (dark) Color(0xFFADFFD1) else Color(0xFF075430),
                background = if (dark) Color(0xFF124D36) else Color(0xFFC5F5D9),
                textDecoration = TextDecoration.Underline
            )
        )
    }
}

@Composable
private fun EditLegend(label: String, style: SpanStyle) {
    Surface(color = style.background, shape = RoundedCornerShape(6.dp)) {
        Text(
            label, Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelMedium, color = style.color,
            fontWeight = style.fontWeight, textDecoration = style.textDecoration
        )
    }
}

@Composable
private fun EditRecordItem(edit: EditComparison, latest: Boolean, styles: Map<EditKind, SpanStyle>) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                formatTimestamp(edit.time), Modifier.weight(1f),
                style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (latest) Text("最近一次", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        }
        Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
            Column(Modifier.padding(horizontal = 14.dp)) {
                EditVersion("编辑前", edit.oldType, edit.before, edit.diff.before, styles)
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                EditVersion("编辑后", edit.newType, edit.after, edit.diff.after, styles)
                val hint = when {
                    edit.before == edit.after && edit.oldType != edit.newType -> "仅消息类型发生变化"
                    edit.before == edit.after -> "文本内容未变"
                    edit.diff.before.all { edit.before.substring(it.start, it.end).isBlank() } &&
                        edit.diff.after.all { edit.after.substring(it.start, it.end).isBlank() } -> "仅空白或换行发生变化"
                    else -> null
                }
                if (hint != null) Text(
                    hint, Modifier.padding(bottom = 12.dp), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun EditVersion(label: String, type: Int, text: String, marks: List<EditRange>, styles: Map<EditKind, SpanStyle>) {
    val annotated = remember(text, marks, styles) {
        buildAnnotatedString {
            append(text)
            for (mark in marks) addStyle(styles.getValue(mark.kind), mark.start, mark.end)
        }
    }
    Column(Modifier.fillMaxWidth().padding(vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            "$label · ${editMessageTypeLabel(type)}", style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (text.isEmpty()) {
            Text("（空消息）", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            SelectionContainer {
                Text(annotated, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
            }
        }
    }
}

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
