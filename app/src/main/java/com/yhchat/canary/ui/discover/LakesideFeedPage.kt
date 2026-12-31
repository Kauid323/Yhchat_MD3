@file:OptIn(
    androidx.compose.foundation.ExperimentalFoundationApi::class,
    androidx.compose.material3.ExperimentalMaterial3Api::class
)

package com.yhchat.canary.ui.discover

import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.rememberScrollableState
import androidx.compose.foundation.gestures.scrollable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.itemsIndexed
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SecondaryScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.yhchat.canary.data.model.LakesideCard
import com.yhchat.canary.ui.components.ScrollAwareNavigationState
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter

private val LAKESIDE_FEED_TABS = listOf("推荐", "群聊", "社区", "产品")

@Composable
fun LakesideFeedPage(
    viewModel: LakesideViewModel,
    topBarConnection: NestedScrollConnection,
    navigationState: ScrollAwareNavigationState? = null,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val grids = rememberSaveableStateHolder()
    Column(modifier = modifier.fillMaxSize()) {
        SecondaryScrollableTabRow(selectedTabIndex = uiState.selectedTab, edgePadding = 16.dp) {
            LAKESIDE_FEED_TABS.forEachIndexed { index, title ->
                Tab(
                    selected = uiState.selectedTab == index,
                    onClick = { viewModel.selectTab(index) },
                    text = { Text(title, maxLines = 1) }
                )
            }
        }
        grids.SaveableStateProvider(uiState.selectedTab) {
            LakesideGrid(uiState, viewModel, topBarConnection, navigationState, Modifier.weight(1f))
        }
    }
}

@Composable
private fun LakesideGrid(
    uiState: LakesideUiState,
    viewModel: LakesideViewModel,
    topBarConnection: NestedScrollConnection,
    navigationState: ScrollAwareNavigationState?,
    modifier: Modifier
) {
    val context = LocalContext.current
    val listState = rememberLazyStaggeredGridState()

    if (navigationState != null) {
        var previousIndex by remember(listState) { mutableIntStateOf(listState.firstVisibleItemIndex) }
        var previousScrollOffset by remember(listState) { mutableIntStateOf(listState.firstVisibleItemScrollOffset) }
        LaunchedEffect(listState, navigationState) {
            snapshotFlow { listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset }
                .distinctUntilChanged()
                .collect { (currentIndex, currentOffset) ->
                    if (!listState.isScrollInProgress) {
                        previousIndex = currentIndex
                        previousScrollOffset = currentOffset
                        if (currentIndex == 0 && currentOffset == 0 && !navigationState.isVisible) {
                            navigationState.show()
                        }
                        return@collect
                    }
                    val indexDelta = previousIndex - currentIndex
                    val offsetDelta = previousScrollOffset - currentOffset
                    navigationState.onScroll(if (indexDelta != 0) indexDelta * 200 else offsetDelta)
                    if (currentIndex == 0 && currentOffset == 0 && !navigationState.isVisible) {
                        navigationState.show()
                    }
                    previousIndex = currentIndex
                    previousScrollOffset = currentOffset
                }
        }
    }

    val tab = uiState.selectedTab
    val cursor = uiState.cursor
    if (uiState.hasMore && !uiState.isRefreshing && !uiState.isLoadingMore && uiState.error == null) {
        LaunchedEffect(listState, tab, cursor, uiState.cards.size) {
            // Merely restoring a near-end position must not request a page. The footer also
            // allows manual pagination when the first page fits entirely on a large screen.
            snapshotFlow {
                listState.isScrollInProgress && listState.layoutInfo.visibleItemsInfo.any {
                    it.index >= uiState.cards.size - 3
                }
            }.filter { it }.collect { viewModel.loadMore(tab, cursor) }
        }
    }

    Box(modifier) {
        PullToRefreshBox(
            isRefreshing = uiState.isRefreshing,
            onRefresh = viewModel::refresh,
            state = rememberPullToRefreshState(),
            modifier = Modifier.fillMaxSize()
        ) {
            // Post-scroll travels from the grid to the app bar first. Only the distance
            // left after the bar fully expands reaches the pull-to-refresh parent.
            val scrollArea = Modifier.fillMaxSize().nestedScroll(topBarConnection)
            if (uiState.cards.isEmpty()) {
                // Keep the same drag path even when there is no scrollable grid.
                Box(scrollArea.scrollable(rememberScrollableState { 0f }, Orientation.Vertical)) {
                    when {
                        uiState.isLoading -> CenteredFeedState("正在打捞湖畔内容…", loading = true)
                        uiState.error != null -> CenteredFeedState(
                            uiState.error ?: "湖畔内容加载失败",
                            onRetry = viewModel::refresh
                        )
                        else -> CenteredFeedState("这里还没有内容，稍后再来看看")
                    }
                }
            } else {
                LazyVerticalStaggeredGrid(
                    columns = StaggeredGridCells.Adaptive(minSize = 144.dp),
                    state = listState,
                    modifier = scrollArea,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalItemSpacing = 12.dp
                ) {
                    itemsIndexed(
                        items = uiState.cards,
                        key = { index, card -> card.id.ifBlank { "lakeside-$index" } }
                    ) { _, card ->
                        LakesideFeedCard(card) { LakesideDetailActivity.start(context, card.id) }
                    }
                    if (uiState.error != null) {
                        item(key = "lakeside-more-error") {
                            TextButton(
                                onClick = {
                                    if (uiState.loadMoreFailed) viewModel.loadMore(tab, cursor, retry = true)
                                    else viewModel.refresh()
                                }
                            ) {
                                Text(if (uiState.loadMoreFailed) "加载失败，点此重试" else "刷新失败，点此重试")
                            }
                        }
                    } else if (uiState.isLoadingMore) {
                        item(key = "lakeside-loading-more") {
                            Box(Modifier.fillMaxWidth().padding(18.dp), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(modifier = Modifier.size(26.dp), strokeWidth = 2.5.dp)
                            }
                        }
                    } else if (uiState.hasMore && !uiState.isRefreshing) {
                        item(key = "lakeside-next-page") {
                            TextButton(onClick = { viewModel.loadMore(tab, cursor) }) { Text("加载更多") }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun CenteredFeedState(label: String, loading: Boolean = false, onRetry: (() -> Unit)? = null) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier.padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (loading) CircularProgressIndicator()
            else Icon(
                Icons.Default.WaterDrop,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.size(34.dp)
            )
            Text(label, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            onRetry?.let { TextButton(onClick = it) { Text("再试一次") } }
        }
    }
}

@Composable
internal fun LakesideFeedCard(card: LakesideCard, onClick: () -> Unit) {
    val content = card.content
    val source = card.source
    val title = cardTitle(card)
    val (banner, icon, paletteUrl) = rememberLakesideArtwork(card)
    val cardForeground = MaterialTheme.colorScheme.onSurface
    val cardMutedForeground = cardForeground.copy(alpha = 0.86f)

    ElevatedCard(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            contentColor = cardForeground
        ),
        elevation = CardDefaults.elevatedCardElevation(defaultElevation = 1.dp, pressedElevation = 3.dp)
    ) {
        Column {
            if (banner != null) {
                AsyncImage(
                    model = banner,
                    contentDescription = "$title 封面",
                    modifier = Modifier.fillMaxWidth().height(156.dp)
                        .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)),
                    contentScale = ContentScale.Crop
                )
            }
            Column(
                modifier = Modifier.fillMaxWidth().lakesideGradient(paletteUrl).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (icon != null) {
                        AsyncImage(
                            model = icon,
                            contentDescription = null,
                            modifier = Modifier.size(42.dp).clip(MaterialTheme.shapes.medium),
                            contentScale = ContentScale.Crop
                        )
                        Spacer(Modifier.width(10.dp))
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            lakesideTypeLabel(card.type),
                            style = MaterialTheme.typography.labelMedium,
                            color = cardForeground
                        )
                    }
                }
                val summary = content?.introduction?.takeIf(String::isNotBlank)
                    ?: content?.description?.takeIf(String::isNotBlank)
                    ?: content?.caption?.takeIf(String::isNotBlank)
                    ?: card.group?.introduction?.takeIf(String::isNotBlank)
                    ?: source?.introduction?.takeIf(String::isNotBlank)
                    ?: source?.content?.takeIf(String::isNotBlank)?.replace(Regex("\\s+"), " ")?.take(180)
                if (summary != null) {
                    Text(
                        summary,
                        style = MaterialTheme.typography.bodyMedium,
                        color = cardMutedForeground,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        card.publisher?.nickname?.takeIf(String::isNotBlank)
                            ?: source?.senderNickname?.takeIf(String::isNotBlank)
                            ?: "湖畔用户",
                        style = MaterialTheme.typography.labelMedium,
                        color = cardMutedForeground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val countLabel = when (card.type) {
                        1 -> (card.group?.headcount ?: source?.headcount)?.let { "$it 人" }
                        2 -> (card.board?.memberCount ?: source?.memberCount)?.let { "$it 人" }
                        3 -> source?.likeCount?.takeIf { it > 0 }?.let { "$it 赞" }
                        else -> null
                    }
                    countLabel?.let {
                        Text(it, style = MaterialTheme.typography.labelMedium, color = cardMutedForeground)
                    }
                }
            }
        }
    }
}
