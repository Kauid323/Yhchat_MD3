package com.yhchat.canary.ui.bot

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import com.yhchat.canary.ui.base.TransitionActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import com.yhchat.canary.ui.theme.YhchatCanaryTheme
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class InstructionEditActivity : TransitionActivity() {
    
    companion object {
        private const val EXTRA_BOT_ID = "bot_id"
        private const val EXTRA_BOT_NAME = "bot_name"
        private const val EXTRA_INSTRUCTION_ID = "instruction_id"
        
        fun start(context: Context, botId: String, botName: String, instructionId: Int?) {
            val intent = Intent(context, InstructionEditActivity::class.java).apply {
                putExtra(EXTRA_BOT_ID, botId)
                putExtra(EXTRA_BOT_NAME, botName)
                instructionId?.let { putExtra(EXTRA_INSTRUCTION_ID, it) }
            }
            context.startActivity(intent)
        }
    }
    
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        
        val botId = intent.getStringExtra(EXTRA_BOT_ID)?.takeIf { it.isNotBlank() } ?: run {
            Toast.makeText(this, "参数错误", Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        val botName = intent.getStringExtra(EXTRA_BOT_NAME) ?: "机器人"
        val instructionId = if (intent.hasExtra(EXTRA_INSTRUCTION_ID)) {
            intent.getIntExtra(EXTRA_INSTRUCTION_ID, -1).takeIf { it >= 0 } ?: run {
                Toast.makeText(this, "指令参数错误", Toast.LENGTH_SHORT).show()
                finish()
                return
            }
        } else null
        
        setContent {
            YhchatCanaryTheme {
                InstructionEditScreen(
                    botId = botId,
                    botName = botName,
                    instructionId = instructionId,
                    onBackClick = { finish() },
                    onSaveSuccess = { finish() }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InstructionEditScreen(
    botId: String,
    botName: String,
    instructionId: Int?,
    onBackClick: () -> Unit,
    onSaveSuccess: () -> Unit
) {
    val context = LocalContext.current
    val viewModel: InstructionEditViewModel = hiltViewModel()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val isEdit = instructionId != null
    val draft = uiState.draft

    LaunchedEffect(botId, instructionId) { viewModel.load(botId, instructionId) }
    LaunchedEffect(uiState.saved) {
        if (uiState.saved) {
            Toast.makeText(context, if (isEdit) "编辑成功" else "创建成功", Toast.LENGTH_SHORT).show()
            onSaveSuccess()
        }
    }
    LaunchedEffect(uiState.message) {
        uiState.message?.let {
            Toast.makeText(context, it, Toast.LENGTH_SHORT).show()
            viewModel.consumeMessage()
        }
    }
    
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = if (isEdit) "编辑指令 - $botName" else "创建指令 - $botName",
                        fontWeight = FontWeight.SemiBold
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "返回"
                        )
                    }
                },
                actions = {
                    Button(
                        onClick = viewModel::save,
                        enabled = uiState.canSave
                    ) {
                        if (uiState.isSaving) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                        }
                        Text(if (isEdit) "保存" else "创建")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    scrolledContainerColor = MaterialTheme.colorScheme.background
                )
            )
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            when {
                uiState.isLoading -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }
                }
                
                uiState.error != null -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = uiState.error.orEmpty(),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.error
                            )
                            Spacer(modifier = Modifier.height(16.dp))
                            Button(onClick = onBackClick) {
                                Text("返回")
                            }
                        }
                    }
                }
                
                else -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        // 基本信息卡片
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Text(
                                    text = "基本信息",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                
                                // 指令名称
                                OutlinedTextField(
                                    value = draft.name,
                                    onValueChange = { value -> viewModel.updateDraft { copy(name = value) } },
                                    label = { Text("指令名称") },
                                    modifier = Modifier.fillMaxWidth(),
                                    singleLine = true
                                )
                                
                                // 指令描述
                                OutlinedTextField(
                                    value = draft.desc,
                                    onValueChange = { value -> viewModel.updateDraft { copy(desc = value) } },
                                    label = { Text("指令描述") },
                                    modifier = Modifier.fillMaxWidth(),
                                    minLines = 2,
                                    maxLines = 4
                                )
                                
                                // 指令类型
                                Column {
                                    Text(
                                        text = "指令类型",
                                        style = MaterialTheme.typography.labelLarge,
                                        modifier = Modifier.padding(bottom = 8.dp)
                                    )
                                    
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            FilterChip(
                                                selected = draft.instructionType == 1,
                                                onClick = { viewModel.updateDraft { copy(instructionType = 1) } },
                                                label = { Text("普通指令") }
                                            )
                                            FilterChip(
                                                selected = draft.instructionType == 2,
                                                onClick = { viewModel.updateDraft { copy(instructionType = 2) } },
                                                label = { Text("直发指令") }
                                            )
                                            FilterChip(
                                                selected = draft.instructionType == 5,
                                                onClick = { viewModel.updateDraft { copy(instructionType = 5) } },
                                                label = { Text("自定义输入") }
                                            )
                                        }
                                    }
                                }
                                
                                // 对于普通指令和自定义输入指令，显示额外字段
                                if (draft.instructionType == 1 || draft.instructionType == 5) {
                                    OutlinedTextField(
                                        value = draft.hintText,
                                        onValueChange = { value -> viewModel.updateDraft { copy(hintText = value) } },
                                        label = { Text("输入框提示文字") },
                                        placeholder = { Text("例如: 请输入内容...") },
                                        modifier = Modifier.fillMaxWidth(),
                                        singleLine = true
                                    )
                                    
                                    OutlinedTextField(
                                        value = draft.defaultText,
                                        onValueChange = { value -> viewModel.updateDraft { copy(defaultText = value) } },
                                        label = { Text("输入框默认文字") },
                                        modifier = Modifier.fillMaxWidth(),
                                        singleLine = true
                                    )
                                }
                            }
                        }
                        
                        // 自定义字段配置（仅自定义输入指令）
                        if (draft.instructionType == 5) {
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "自定义字段",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold
                                        )
                                        
                                        var showAddFieldMenu by remember { mutableStateOf(false) }
                                        
                                        Box {
                                            IconButton(onClick = { showAddFieldMenu = true }) {
                                                Icon(
                                                    imageVector = Icons.Default.Add,
                                                    contentDescription = "添加字段"
                                                )
                                            }
                                            
                                            DropdownMenu(
                                                expanded = showAddFieldMenu,
                                                onDismissRequest = { showAddFieldMenu = false }
                                            ) {
                                                CustomFieldType.values().forEach { type ->
                                                    DropdownMenuItem(
                                                        text = { Text(type.displayName) },
                                                        onClick = {
                                                            viewModel.updateDraft {
                                                                copy(customFields = this.customFields + InstructionFormField(type = type))
                                                            }
                                                            showAddFieldMenu = false
                                                        }
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    
                                    if (draft.customFields.isEmpty()) {
                                        Text(
                                            text = "点击右上角 + 添加字段",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    } else {
                                        draft.customFields.forEachIndexed { index, field ->
                                            CustomFieldEditCard(
                                                field = field,
                                                onUpdate = { updated ->
                                                    viewModel.updateDraft {
                                                        copy(customFields = this.customFields.mapIndexed { i, f ->
                                                            if (i == index) updated else f
                                                        })
                                                    }
                                                },
                                                onRemove = {
                                                    viewModel.updateDraft {
                                                        copy(customFields = this.customFields.filterIndexed { i, _ -> i != index })
                                                    }
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CustomFieldEditCard(
    field: InstructionFormField,
    onUpdate: (InstructionFormField) -> Unit,
    onRemove: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = field.type.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                IconButton(onClick = onRemove) {
                    Icon(
                        imageVector = Icons.Default.Clear,
                        contentDescription = "删除字段",
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }
            
            OutlinedTextField(
                value = field.label,
                onValueChange = { onUpdate(field.copy(label = it)) },
                label = { Text("字段标签") },
                placeholder = { Text("例如：姓名 / 选择项") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
            
            if (field.type.supportsPlaceholder) {
                OutlinedTextField(
                    value = field.placeholder,
                    onValueChange = { onUpdate(field.copy(placeholder = it)) },
                    label = { Text("占位文本") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
            }
            
            if (field.type.requiresOptions) {
                OutlinedTextField(
                    value = field.options,
                    onValueChange = { onUpdate(field.copy(options = it)) },
                    label = { Text("选项（使用 # 分隔）") },
                    placeholder = { Text("北京#上海#广州") },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2,
                    maxLines = 3
                )
            }
            
            if (field.type == CustomFieldType.SWITCH) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("默认状态")
                    val checked = field.defaultValue == "1"
                    Switch(
                        checked = checked,
                        onCheckedChange = { onUpdate(field.copy(defaultValue = if (it) "1" else "0")) }
                    )
                }
            } else if (field.type.supportsDefault) {
                OutlinedTextField(
                    value = field.defaultValue,
                    onValueChange = { onUpdate(field.copy(defaultValue = it)) },
                    label = { Text("默认值") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
            }
        }
    }
}
