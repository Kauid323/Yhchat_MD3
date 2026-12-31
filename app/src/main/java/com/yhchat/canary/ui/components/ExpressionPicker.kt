package com.yhchat.canary.ui.components

import android.content.Context
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import coil.compose.AsyncImage
import coil.decode.SvgDecoder
import coil.request.ImageRequest
import androidx.hilt.navigation.compose.hiltViewModel
import com.yhchat.canary.data.endpoint.expression.ListExpressions
import com.yhchat.canary.data.model.Expression
import com.yhchat.canary.data.model.StickerItem
import com.yhchat.canary.data.model.StickerPack
import com.yhchat.canary.data.endpoint.sticker.ListStickerPacks
import com.yhchat.canary.ui.sticker.StickerPackManagerActivity
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun defaultExpressionUrl(fileName: String): String =
    "file:///android_asset/fengtwemoji/${android.net.Uri.encode(fileName)}"

/**
 * 表情选择器
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ExpressionPicker(
    onExpressionClick: (Expression) -> Unit,  // 点击表情后的回调（传递完整的Expression对象）
    onStickerClick: (StickerItem) -> Unit = {},  // 点击表情包贴纸的回调
    onDefaultExpressionClick: (String) -> Unit = {}, // 点击默认表情的回调 (传递表情名称，如 [.书呆])
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    transparentBackground: Boolean = false
) {
    val context = LocalContext.current
    val viewModel: ExpressionPickerViewModel = hiltViewModel()
    val autoDismissAfterPick by rememberBooleanPreference(
        "display_settings",
        "auto_dismiss_expression_picker",
        true
    )
    
    DisposableEffect(viewModel) {
        viewModel.refresh()
        onDispose { viewModel.closePicker() }
    }

    val uiState by viewModel.uiState.collectAsState()
    var previewUrl by rememberSaveable { mutableStateOf<String?>(null) }
    var showSearch by rememberSaveable { mutableStateOf(false) }
    val tabs = remember(uiState.stickerPacks) {
        buildList<ExpressionPickerTab> {
            add(ExpressionPickerTab.DefaultExpressions)
            add(ExpressionPickerTab.FavoriteExpressions)
            uiState.stickerPacks.forEach { stickerPack ->
                add(ExpressionPickerTab.StickerPackTab(stickerPack))
            }
        }
    }
    val totalTabs = tabs.size
    val pagerState = rememberPagerState(
        initialPage = 0,
        pageCount = { totalTabs }
    )
    val coroutineScope = androidx.compose.runtime.rememberCoroutineScope()
    
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .height(300.dp),
        color = if (transparentBackground) androidx.compose.ui.graphics.Color.Transparent else MaterialTheme.colorScheme.surface,
        shadowElevation = if (transparentBackground) 0.dp else 2.dp
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Tab 切换
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = { StickerPackManagerActivity.start(context) }
                ) {
                    Icon(
                        imageVector = Icons.Default.Settings,
                        contentDescription = "表情包设置"
                    )
                }

                ExpressionPickerTabRow(
                    tabs = tabs,
                    selectedTabIndex = pagerState.currentPage,
                    onTabSelected = { index -> 
                        coroutineScope.launch { 
                            pagerState.animateScrollToPage(index) 
                        } 
                    },
                    modifier = Modifier.weight(1f)
                )

                IconButton(onClick = { showSearch = true }) {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = "搜索全部表情"
                    )
                }
            }
            
            // 内容区域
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
                                viewModel.refresh()
                            }) {
                                Text("重试")
                            }
                        }
                    }
                }
                
                else -> {
                    HorizontalPager(
                        state = pagerState,
                        modifier = Modifier.fillMaxSize()
                    ) { page ->
                        when {
                            page == 0 -> {
                                // 默认表情
                                if (uiState.defaultExpressions.isEmpty()) {
                                    Box(
                                        modifier = Modifier.fillMaxSize(),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "暂无默认表情",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                } else {
                                    LazyVerticalGrid(
                                        columns = GridCells.Fixed(7), // 默认表情显示更小，一行7个
                                        modifier = Modifier.fillMaxSize(),
                                        contentPadding = PaddingValues(8.dp),
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        items(uiState.defaultExpressions) { fileName ->
                                            // fileName example: [.书呆]​​.svg
                                            val name = fileName.substringBeforeLast(".svg").trim() // [.书呆]

                                            val url = defaultExpressionUrl(fileName)
                                            AsyncImage(
                                                model = ImageRequest.Builder(context)
                                                    .data(url)
                                                    .decoderFactory(SvgDecoder.Factory())
                                                    .build(),
                                                contentDescription = name,
                                                modifier = Modifier
                                                    .aspectRatio(1f)
                                                    .combinedClickable(
                                                        onLongClickLabel = "预览表情",
                                                        onLongClick = { previewUrl = url },
                                                        onClick = {
                                                            onDefaultExpressionClick(name)
                                                            if (autoDismissAfterPick) onDismiss()
                                                        }
                                                    ),
                                                contentScale = ContentScale.Fit
                                            )
                                        }
                                    }
                                }
                            }

                            page == 1 -> {
                                // 我的表情
                                if (uiState.expressions.isEmpty()) {
                                    Box(
                                        modifier = Modifier.fillMaxSize(),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "暂无收藏的表情\n长按聊天中的图片添加到表情收藏",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            textAlign = TextAlign.Center
                                        )
                                    }
                                } else {
                                    LazyVerticalGrid(
                                        columns = GridCells.Fixed(4),
                                        modifier = Modifier.fillMaxSize(),
                                        contentPadding = PaddingValues(8.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        items(uiState.expressions) { expression ->
                                            AsyncImage(
                                                model = expression.getFullUrl(),
                                                contentDescription = "表情",
                                                modifier = Modifier
                                                    .size(80.dp)
                                                    .combinedClickable(
                                                        onLongClickLabel = "预览表情",
                                                        onLongClick = { previewUrl = expression.getFullUrl() },
                                                        onClick = {
                                                            onExpressionClick(expression)
                                                            if (autoDismissAfterPick) onDismiss()
                                                        }
                                                    ),
                                                contentScale = ContentScale.Fit
                                            )
                                        }
                                    }
                                }
                            }

                            else -> {
                                // 表情包内容
                                val selectedStickerPack = uiState.stickerPacks.getOrNull(page - 2)
                                if (selectedStickerPack != null) {
                                    if (selectedStickerPack.stickerItems.isEmpty()) {
                                        Box(
                                            modifier = Modifier.fillMaxSize(),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = "该表情包暂无内容",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    } else {
                                        LazyVerticalGrid(
                                            columns = GridCells.Fixed(4),
                                            modifier = Modifier.fillMaxSize(),
                                            contentPadding = PaddingValues(8.dp),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalArrangement = Arrangement.spacedBy(12.dp)
                                        ) {
                                            items(selectedStickerPack.stickerItems) { stickerItem ->
                                                Column(
                                                    horizontalAlignment = Alignment.CenterHorizontally,
                                                    modifier = Modifier
                                                        .combinedClickable(
                                                            onLongClickLabel = "预览表情",
                                                            onLongClick = { previewUrl = stickerItem.getFullUrl() },
                                                            onClick = {
                                                                onStickerClick(stickerItem)
                                                                if (autoDismissAfterPick) onDismiss()
                                                            }
                                                        )
                                                ) {
                                                    AsyncImage(
                                                        model = ImageUtils.createStickerImageRequest(
                                                            context = context,
                                                            url = stickerItem.getFullUrl()
                                                        ),
                                                        contentDescription = stickerItem.name,
                                                        modifier = Modifier
                                                            .size(64.dp),
                                                        contentScale = ContentScale.Fit
                                                    )

                                                    Spacer(modifier = Modifier.height(4.dp))

                                                    Text(
                                                        text = stickerItem.name,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                        textAlign = TextAlign.Center
                                                    )
                                                }
                                            }
                                        }
                                    }
                                } else {
                                    Box(
                                        modifier = Modifier.fillMaxSize(),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "表情包加载失败",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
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

    if (showSearch) {
        ExpressionSearchSheet(
            uiState = uiState,
            onDismiss = { showSearch = false },
            onExpressionClick = onExpressionClick,
            onStickerClick = onStickerClick,
            onDefaultExpressionClick = onDefaultExpressionClick,
            onPreview = { previewUrl = it },
            onPicked = {
                if (autoDismissAfterPick) {
                    showSearch = false
                    onDismiss()
                }
            },
            onRetry = {
                viewModel.refresh()
            }
        )
    }
    previewUrl?.let { url -> ImageViewer(imageUrl = url, onDismiss = { previewUrl = null }) }
}

private sealed interface ExpressionPickerTab {
    data object DefaultExpressions : ExpressionPickerTab
    data object FavoriteExpressions : ExpressionPickerTab
    data class StickerPackTab(val stickerPack: StickerPack) : ExpressionPickerTab
}

@Composable
private fun ExpressionPickerTabRow(
    tabs: List<ExpressionPickerTab>,
    selectedTabIndex: Int,
    onTabSelected: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    
    LaunchedEffect(selectedTabIndex) {
        if (selectedTabIndex in tabs.indices) {
            // 简单的居中计算，或者至少滚动到该项
            listState.animateScrollToItem(selectedTabIndex, -100) // 稍微偏移以尽量居中
        }
    }

    LazyRow(
        state = listState,
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp),
        contentPadding = PaddingValues(horizontal = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        itemsIndexed(tabs) { index, tab ->
            ExpressionPickerTabItem(
                tab = tab,
                selected = selectedTabIndex == index,
                onClick = { onTabSelected(index) }
            )
        }
    }
}

@Composable
private fun ExpressionPickerTabItem(
    tab: ExpressionPickerTab,
    selected: Boolean,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    val containerColor = if (selected) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.62f)
    }
    val contentColor = if (selected) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(999.dp),
        color = containerColor,
        contentColor = contentColor,
        modifier = Modifier.height(40.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            when (tab) {
                ExpressionPickerTab.DefaultExpressions -> {
                    Text(
                        text = "默认",
                        style = MaterialTheme.typography.labelLarge,
                        color = contentColor,
                        maxLines = 1
                    )
                }

                ExpressionPickerTab.FavoriteExpressions -> {
                    Text(
                        text = "收藏",
                        style = MaterialTheme.typography.labelLarge,
                        color = contentColor,
                        maxLines = 1
                    )
                }

                is ExpressionPickerTab.StickerPackTab -> {
                    val previewSticker = tab.stickerPack.stickerItems.firstOrNull()
                    if (previewSticker != null) {
                        AsyncImage(
                            model = ImageUtils.createStickerImageRequest(
                                context = context,
                                url = previewSticker.getFullUrl()
                            ),
                            contentDescription = tab.stickerPack.name,
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape),
                            contentScale = ContentScale.Fit
                        )
                    } else {
                        Text(
                            text = tab.stickerPack.name.take(1).ifBlank { "包" },
                            style = MaterialTheme.typography.labelLarge,
                            color = contentColor,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

/**
 * 表情选择器ViewModel
 */
@HiltViewModel
class ExpressionPickerViewModel @Inject constructor(
    private val listExpressions: ListExpressions,
    private val listPacks: ListStickerPacks,
    @ApplicationContext private val context: Context
) : ViewModel() {
    private val _uiState = MutableStateFlow(ExpressionPickerUiState())
    val uiState: StateFlow<ExpressionPickerUiState> = _uiState.asStateFlow()
    private var loading: Job? = null

    fun refresh() {
        loading?.cancel()
        _uiState.value = _uiState.value.copy(
            isLoading = true, isLoadingStickerPacks = true, error = null, stickerPacksError = null
        )
        loading = viewModelScope.launch {
            launch {
                val result = listExpressions()
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    expressions = result.getOrNull().orEmpty(),
                    error = result.exceptionOrNull()?.let { it.message ?: "表情加载失败" }
                )
            }
            launch {
                val result = listPacks()
                _uiState.value = _uiState.value.copy(
                    isLoadingStickerPacks = false,
                    stickerPacks = result.getOrNull().orEmpty(),
                    stickerPacksError = result.exceptionOrNull()?.let { it.message ?: "表情包加载失败" }
                )
            }
            if (_uiState.value.defaultExpressions.isEmpty()) {
                val defaults = withContext(Dispatchers.IO) {
                    try {
                        context.assets.list("fengtwemoji").orEmpty().filter { it.endsWith(".svg") }.sorted()
                    } catch (_: IOException) {
                        emptyList()
                    }
                }
                _uiState.value = _uiState.value.copy(defaultExpressions = defaults)
            }
        }
    }

    fun closePicker() {
        loading?.cancel()
        _uiState.value = ExpressionPickerUiState(defaultExpressions = _uiState.value.defaultExpressions)
    }
}

data class ExpressionPickerUiState(
    val isLoading: Boolean = false,
    val expressions: List<Expression> = emptyList(),
    val stickerPacks: List<StickerPack> = emptyList(),
    val defaultExpressions: List<String> = emptyList(),
    val error: String? = null,
    val isLoadingStickerPacks: Boolean = false,
    val stickerPacksError: String? = null
)
