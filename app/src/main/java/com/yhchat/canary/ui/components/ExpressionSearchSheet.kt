package com.yhchat.canary.ui.components

import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.decode.SvgDecoder
import coil.request.ImageRequest
import com.yhchat.canary.data.model.Expression
import com.yhchat.canary.data.model.StickerItem

/** A single searchable list, including every item from every picker category. */
private sealed interface SearchableExpression {
    val key: String
    val name: String

    data class Default(val fileName: String) : SearchableExpression {
        override val key = "default:$fileName"
        override val name = fileName.substringBeforeLast(".svg").trim()
    }

    // The favorites API has no name field; use the persistent ID as its label.
    data class Favorite(val expression: Expression) : SearchableExpression {
        override val key = "favorite:${expression.id}"
        override val name = "收藏表情 ${expression.id}"
    }

    data class Sticker(val sticker: StickerItem, val packId: Long) : SearchableExpression {
        override val key = "sticker:$packId:${sticker.id}"
        override val name = sticker.name
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ExpressionSearchSheet(
    uiState: ExpressionPickerUiState,
    onDismiss: () -> Unit,
    onExpressionClick: (Expression) -> Unit,
    onStickerClick: (StickerItem) -> Unit,
    onDefaultExpressionClick: (String) -> Unit,
    onPreview: (String) -> Unit,
    onPicked: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    val queryState = rememberTextFieldState()
    val query = queryState.text.toString()
    val allExpressions = remember(uiState.defaultExpressions, uiState.expressions, uiState.stickerPacks) {
        buildList<SearchableExpression> {
            uiState.defaultExpressions.forEach { add(SearchableExpression.Default(it)) }
            uiState.expressions.forEach { add(SearchableExpression.Favorite(it)) }
            uiState.stickerPacks.forEach { pack ->
                pack.stickerItems.forEach { add(SearchableExpression.Sticker(it, pack.id)) }
            }
        }
    }
    val results = remember(allExpressions, query) {
        val keyword = query.trim()
        if (keyword.isEmpty()) allExpressions else allExpressions.filter {
            it.name.contains(keyword, ignoreCase = true)
        }
    }
    val gridState = rememberLazyGridState()
    LaunchedEffect(query) { gridState.scrollToItem(0) }
    val keyboard = LocalSoftwareKeyboardController.current
    val loading = uiState.isLoading || uiState.isLoadingStickerPacks
    val error = uiState.error ?: uiState.stickerPacksError
    val sheetHeight = LocalConfiguration.current.screenHeightDp.dp * 0.8f

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
        ),
        // Keep the handle inside the measured content so the whole sheet is about 80% tall.
        dragHandle = null,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(modifier = modifier.fillMaxWidth().height(sheetHeight)) {
            Box(
                modifier = Modifier.fillMaxWidth().height(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    modifier = Modifier.size(width = 32.dp, height = 4.dp),
                    shape = RoundedCornerShape(2.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                ) {}
            }
            Surface(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().height(44.dp).padding(start = 12.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    BasicTextField(
                        state = queryState,
                        modifier = Modifier.weight(1f).padding(vertical = 10.dp),
                        lineLimits = TextFieldLineLimits.SingleLine,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            color = MaterialTheme.colorScheme.onSurface
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        onKeyboardAction = KeyboardActionHandler { keyboard?.hide() },
                        decorator = { innerTextField ->
                            Box(contentAlignment = Alignment.CenterStart) {
                                if (query.isEmpty()) {
                                    Text(
                                        text = "搜索表情名称",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                innerTextField()
                            }
                        }
                    )
                    if (query.isNotEmpty()) {
                        IconButton(onClick = queryState::clearText, modifier = Modifier.size(40.dp)) {
                            Icon(Icons.Default.Close, contentDescription = "清空搜索", modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
            if (loading || error != null) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (loading) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Text("正在加载表情…", style = MaterialTheme.typography.labelSmall)
                    } else {
                        Text(
                            text = "部分表情加载失败",
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error
                        )
                        TextButton(onClick = onRetry) { Text("重试") }
                    }
                }
            }
            if (results.isEmpty()) {
                Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    Text(
                        text = when {
                            loading -> "正在加载表情…"
                            query.isNotBlank() -> "没有找到匹配的表情"
                            else -> "暂无表情"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(5),
                    state = gridState,
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(results, key = { it.key }, contentType = { "expression" }) { item ->
                        SearchExpressionCell(
                            item = item,
                            onPreview = onPreview,
                            onClick = {
                                when (item) {
                                    is SearchableExpression.Default -> onDefaultExpressionClick(item.name)
                                    is SearchableExpression.Favorite -> onExpressionClick(item.expression)
                                    is SearchableExpression.Sticker -> onStickerClick(item.sticker)
                                }
                                onPicked()
                            }
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SearchExpressionCell(
    item: SearchableExpression,
    onPreview: (String) -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val url = remember(item) {
        when (item) {
            is SearchableExpression.Default -> defaultExpressionUrl(item.fileName)
            is SearchableExpression.Favorite -> item.expression.getFullUrl()
            is SearchableExpression.Sticker -> item.sticker.getFullUrl()
        }
    }
    val model = remember(context, item, url) {
        when (item) {
            is SearchableExpression.Default -> ImageRequest.Builder(context)
                .data(url)
                .decoderFactory(SvgDecoder.Factory())
                .build()
            is SearchableExpression.Favorite -> url
            is SearchableExpression.Sticker -> ImageUtils.createStickerImageRequest(context, url)
        }
    }
    Column(
        modifier = modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).combinedClickable(
            onLongClickLabel = "预览表情", onLongClick = { onPreview(url) }, onClick = onClick
        ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        AsyncImage(
            model = model,
            contentDescription = null,
            modifier = Modifier.fillMaxWidth().aspectRatio(1f).padding(3.dp),
            contentScale = ContentScale.Fit
        )
        Text(
            text = item.name,
            modifier = Modifier.fillMaxWidth(),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}
