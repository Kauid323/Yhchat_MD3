@file:OptIn(
    androidx.compose.foundation.ExperimentalFoundationApi::class,
    androidx.compose.material3.ExperimentalMaterial3Api::class
)

package com.yhchat.canary.ui.discover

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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SecondaryScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.yhchat.canary.data.api.LakesideCard
import com.yhchat.canary.data.di.RepositoryFactory
import com.yhchat.canary.ui.components.ScrollAwareNavigationState
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter

private val LAKESIDE_FEED_TABS = listOf("推荐", "群聊", "社区", "产品")

@Composable
fun LakesideFeedPage(
    navigationState: ScrollAwareNavigationState? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val viewModel: LakesideViewModel = viewModel {
        LakesideViewModel(RepositoryFactory.getLakesideRepository(context.applicationContext))
    }
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val listState = key(uiState.selectedTab) { rememberLazyStaggeredGridState() }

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

    LaunchedEffect(listState, uiState.cards.size, uiState.hasMore, uiState.isLoading, uiState.isLoadingMore) {
        snapshotFlow {
            val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
            val total = listState.layoutInfo.totalItemsCount
            total > 0 && lastVisible >= total - 3
        }
            .distinctUntilChanged()
            .filter { it }
            .collectLatest { viewModel.loadMore() }
    }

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

        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier.size(42.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.WaterDrop,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text("湖畔", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(
                    "发现群聊、社区与好产品",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = viewModel::refresh) {
                Icon(Icons.Default.Refresh, contentDescription = "刷新湖畔")
            }
        }

        PullToRefreshBox(
            isRefreshing = uiState.isRefreshing,
            onRefresh = viewModel::refresh,
            state = rememberPullToRefreshState(),
            modifier = Modifier.weight(1f)
        ) {
            when {
                uiState.isLoading && uiState.cards.isEmpty() -> CenteredFeedState("正在打捞湖畔内容…", loading = true)
                uiState.error != null && uiState.cards.isEmpty() -> CenteredFeedState(
                    uiState.error ?: "湖畔内容加载失败",
                    onRetry = viewModel::refresh
                )
                uiState.cards.isEmpty() -> CenteredFeedState("这里还没有内容，稍后再来看看")
                else -> LazyVerticalStaggeredGrid(
                    columns = StaggeredGridCells.Adaptive(minSize = 144.dp),
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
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
                                onClick = if (uiState.hasMore) viewModel::loadMore else viewModel::refresh
                            ) {
                                Text(if (uiState.hasMore) "加载失败，点此重试" else "刷新失败，点此重试")
                            }
                        }
                    } else if (uiState.isLoadingMore) {
                        item(key = "lakeside-loading-more") {
                            Box(Modifier.fillMaxWidth().padding(18.dp), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(modifier = Modifier.size(26.dp), strokeWidth = 2.5.dp)
                            }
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
private fun LakesideFeedCard(card: LakesideCard, onClick: () -> Unit) {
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
