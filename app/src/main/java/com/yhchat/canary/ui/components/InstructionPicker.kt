@file:OptIn(ExperimentalMaterial3Api::class)
package com.yhchat.canary.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yhchat.canary.data.endpoint.instruction.GetBotInstructionList
import com.yhchat.canary.data.model.Instruction
import com.yhchat.canary.data.sync.GroupInstructionSync
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * 指令选择器（类似表情选择器）
 */
@Composable
fun InstructionPicker(
    groupId: String? = null,
    botId: String? = null,
    onInstructionClick: (Instruction) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    transparentBackground: Boolean = false
) {
    val viewModel: InstructionPickerViewModel = hiltViewModel(key = "instructions:$groupId:$botId")
    
    LaunchedEffect(groupId, botId) {
        when {
            groupId != null -> viewModel.loadGroupInstructions(groupId)
            botId != null -> viewModel.loadBotInstructions(botId)
        }
    }
    
    val uiState by viewModel.uiState.collectAsState()
    
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .height(300.dp),
        color = if (transparentBackground) androidx.compose.ui.graphics.Color.Transparent else MaterialTheme.colorScheme.surface,
        shadowElevation = if (transparentBackground) 0.dp else 2.dp
    ) {
        // 直接显示内容，去掉TabRow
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
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = uiState.error ?: "加载失败",
                                color = MaterialTheme.colorScheme.error
                            )
                            TextButton(onClick = {
                                when {
                                    groupId != null -> viewModel.loadGroupInstructions(groupId)
                                    botId != null -> viewModel.loadBotInstructions(botId)
                                }
                            }) {
                                Text("重试")
                            }
                        }
                    }
                }
                
                uiState.instructions.isEmpty() -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "暂无可用指令",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                
                else -> {
                    val groupedInstructions = remember(uiState.instructions) {
                        uiState.instructions.groupBy { it.botName.ifEmpty { "通用指令" } }
                    }
                    val tabNames = remember(groupedInstructions) { groupedInstructions.keys.toList() }
                    val pagerState = rememberPagerState(
                        initialPage = 0,
                        pageCount = { tabNames.size }
                    )
                    val coroutineScope = rememberCoroutineScope()

                    Column(modifier = Modifier.fillMaxSize()) {
                        // Tabs (only show if there is more than 1 bot)
                        if (tabNames.size > 1) {
                            val listState = rememberLazyListState()
                            LaunchedEffect(pagerState.currentPage) {
                                if (pagerState.currentPage in tabNames.indices) {
                                    listState.animateScrollToItem(pagerState.currentPage, -100)
                                }
                            }
                            LazyRow(
                                state = listState,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                itemsIndexed(tabNames) { index, tabName ->
                                    val selected = pagerState.currentPage == index
                                    val containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.62f)
                                    val contentColor = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                                    
                                    Surface(
                                        onClick = {
                                            coroutineScope.launch {
                                                pagerState.animateScrollToPage(index)
                                            }
                                        },
                                        shape = RoundedCornerShape(999.dp),
                                        color = containerColor,
                                        contentColor = contentColor,
                                        modifier = Modifier.height(36.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = tabName,
                                                style = MaterialTheme.typography.labelLarge,
                                                color = contentColor,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Pager
                        HorizontalPager(
                            state = pagerState,
                            modifier = Modifier.fillMaxSize()
                        ) { page ->
                            val currentTab = tabNames.getOrNull(page)
                            val instructionsForTab = currentTab?.let { groupedInstructions[it] } ?: emptyList()
                            
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                items(instructionsForTab) { instruction ->
                                    InstructionItem(
                                        instruction = instruction,
                                        onClick = {
                                            onInstructionClick(instruction)
                                            onDismiss()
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

/**
 * 指令项
 */
@Composable
private fun InstructionItem(
    instruction: Instruction,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = instruction.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium
                )
                
                // 权限标识
                if (instruction.auth > 0) {
                    Surface(
                        color = when (instruction.auth) {
                            2 -> MaterialTheme.colorScheme.primaryContainer
                            3 -> MaterialTheme.colorScheme.secondaryContainer
                            else -> MaterialTheme.colorScheme.tertiaryContainer
                        },
                        shape = MaterialTheme.shapes.small
                    ) {
                        Text(
                            text = when (instruction.auth) {
                                2 -> "群主"
                                3 -> "管理员"
                                else -> "禁用"
                            },
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            style = MaterialTheme.typography.labelSmall,
                            color = when (instruction.auth) {
                                2 -> MaterialTheme.colorScheme.onPrimaryContainer
                                3 -> MaterialTheme.colorScheme.onSecondaryContainer
                                else -> MaterialTheme.colorScheme.onTertiaryContainer
                            }
                        )
                    }
                }
            }
            
            if (instruction.desc.isNotEmpty()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = instruction.desc,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "来自: ${instruction.botName}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
            )
        }
    }
}

/**
 * 指令选择器ViewModel
 */
@HiltViewModel
class InstructionPickerViewModel @Inject constructor(
    private val groupInstructions: GroupInstructionSync,
    private val getBotInstructionList: GetBotInstructionList
) : ViewModel() {
    private val _uiState = MutableStateFlow(InstructionPickerUiState())
    val uiState: StateFlow<InstructionPickerUiState> = _uiState.asStateFlow()
    private var loading: Job? = null

    fun loadGroupInstructions(groupId: String) = load { groupInstructions.load(groupId) }

    fun loadBotInstructions(botId: String) = load { getBotInstructionList(botId) }

    private fun load(request: suspend () -> Result<List<Instruction>>) {
        loading?.cancel()
        loading = viewModelScope.launch {
            _uiState.value = InstructionPickerUiState(isLoading = true)
            _uiState.value = request().fold(
                onSuccess = { InstructionPickerUiState(instructions = it) },
                onFailure = { InstructionPickerUiState(error = it.message ?: "获取指令失败") }
            )
        }
    }
}

data class InstructionPickerUiState(
    val isLoading: Boolean = false,
    val instructions: List<Instruction> = emptyList(),
    val error: String? = null
)
