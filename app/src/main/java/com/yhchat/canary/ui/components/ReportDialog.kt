package com.yhchat.canary.ui.components

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Image
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import coil.compose.AsyncImage
import com.yhchat.canary.data.endpoint.report.CreateReport
import com.yhchat.canary.data.model.ReportRequest
import com.yhchat.canary.utils.upload.AttachmentUploader
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * 举报对话框
 */
@Composable
fun ReportDialog(
    chatId: String,
    chatType: Int,  // 1-用户，2-群聊，3-机器人
    chatName: String,
    onDismiss: () -> Unit,
    onSuccess: () -> Unit = {}
) {
    val viewModel: ReportViewModel = hiltViewModel(key = "report:$chatType:$chatId")
    DisposableEffect(viewModel) {
        onDispose { viewModel.closeForm() }
    }
    val uiState by viewModel.uiState.collectAsState()
    var reportContent by remember { mutableStateOf("") }
    val reportReasons = remember {
        listOf(
            "色情低俗",
            "时政不实消息",
            "垃圾广告",
            "青少年不宜",
            "辱骂攻击",
            "侵犯权益",
            "违法犯罪",
            "开盒网暴",
            "其他"
        )
    }
    var selectedReason by remember { mutableStateOf(reportReasons.first()) }
    var reasonMenuExpanded by remember { mutableStateOf(false) }
    
    // 图片选择器
    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        uri?.let(viewModel::uploadImage)
    }

    // 举报成功后自动关闭
    LaunchedEffect(uiState.submitSuccess) {
        if (uiState.submitSuccess) {
            onSuccess()
            onDismiss()
        }
    }
    
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text("举报${when(chatType) {
                1 -> "用户"
                2 -> "群聊"
                3 -> "机器人"
                else -> "对象"
            }}")
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "举报对象: $chatName",
                    style = MaterialTheme.typography.bodyMedium
                )

                Column {
                    OutlinedButton(
                        onClick = { if (!uiState.isLoading) reasonMenuExpanded = true },
                        enabled = !uiState.isLoading,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("举报原因: $selectedReason")
                    }
                    DropdownMenu(
                        expanded = reasonMenuExpanded,
                        onDismissRequest = { reasonMenuExpanded = false },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        reportReasons.forEach { reason ->
                            DropdownMenuItem(
                                text = { Text(reason) },
                                onClick = {
                                    selectedReason = reason
                                    reasonMenuExpanded = false
                                },
                                enabled = !uiState.isLoading
                            )
                        }
                    }
                }
                
                OutlinedTextField(
                    value = reportContent,
                    onValueChange = { reportContent = it },
                    label = { Text("举报内容") },
                    placeholder = { Text("请描述举报原因...") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(120.dp),
                    maxLines = 5,
                    enabled = !uiState.isLoading
                )
                
                Spacer(modifier = Modifier.height(8.dp))
                
                // 图片上传按钮
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = { imagePickerLauncher.launch("image/*") },
                        enabled = !uiState.isLoading
                    ) {
                        Icon(
                            imageVector = Icons.Default.Image,
                            contentDescription = "上传图片",
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(if (uiState.imageUrl != null) "已上传" else "上传图片")
                    }
                    
                    if (uiState.isLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp
                        )
                    }
                }
                
                // 显示已上传的图片
                if (uiState.imageUrl != null) {
                    AsyncImage(
                        model = uiState.imageUri,
                        contentDescription = "举报图片",
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(120.dp)
                    )
                }
                
                if (uiState.error != null) {
                    Text(
                        text = uiState.error ?: "",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (reportContent.isNotBlank()) {
                        viewModel.submitReport(
                            chatId = chatId,
                            chatType = chatType,
                            chatName = chatName,
                            content = reportContent,
                            reason = selectedReason
                        )
                    }
                },
                enabled = !uiState.isLoading && reportContent.isNotBlank()
            ) {
                if (uiState.isLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp
                    )
                } else {
                    Text("提交")
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !uiState.isLoading
            ) {
                Text("取消")
            }
        }
    )
}

@HiltViewModel
class ReportViewModel @Inject constructor(
    private val createReport: CreateReport,
    private val uploader: AttachmentUploader
) : ViewModel() {
    private val _uiState = MutableStateFlow(ReportUiState())
    val uiState: StateFlow<ReportUiState> = _uiState.asStateFlow()
    private var operation: Job? = null

    fun closeForm() {
        operation?.cancel()
        _uiState.value = ReportUiState()
    }

    fun uploadImage(uri: Uri) {
        if (_uiState.value.isLoading) return
        operation = viewModelScope.launch {
            _uiState.value = ReportUiState(isLoading = true)
            _uiState.value = uploader.image(uri).fold(
                onSuccess = { image ->
                    if (image.key.isNullOrBlank()) ReportUiState(error = "图片上传失败")
                    else ReportUiState(imageUri = uri, imageUrl = "https://chat-img.jwznb.com/${image.key}")
                },
                onFailure = { ReportUiState(error = it.message ?: "图片上传失败") }
            )
        }
    }

    fun submitReport(chatId: String, chatType: Int, chatName: String, content: String, reason: String) {
        val form = _uiState.value
        if (form.isLoading || form.submitSuccess || content.isBlank()) return
        operation = viewModelScope.launch {
            _uiState.value = form.copy(isLoading = true, error = null)
            val request = ReportRequest(
                chatId = chatId,
                chatType = chatType,
                chatName = chatName,
                content = content,
                url = form.imageUrl.orEmpty(),
                reason = reason
            )
            _uiState.value = createReport(request).fold(
                onSuccess = { ReportUiState(submitSuccess = true) },
                onFailure = { form.copy(error = it.message ?: "举报提交失败") }
            )
        }
    }
}

data class ReportUiState(
    val isLoading: Boolean = false,
    val submitSuccess: Boolean = false,
    val imageUri: Uri? = null,
    val imageUrl: String? = null,
    val error: String? = null
)
