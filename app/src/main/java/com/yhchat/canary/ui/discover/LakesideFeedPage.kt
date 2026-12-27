@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.yhchat.canary.ui.discover

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material3.AlertDialog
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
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
import coil.compose.AsyncImage
import com.yhchat.canary.data.api.LakesideApiClient
import com.yhchat.canary.data.api.LakesideCard
import com.yhchat.canary.data.api.LakesideListRequest
import com.yhchat.canary.data.di.RepositoryFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first

private const val LAKESIDE_PAGE_SIZE = 20
private val LAKESIDE_FEED_TABS = listOf("推荐", "群聊", "社区", "产品")

@Composable
fun LakesideFeedPage(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val tokenRepository = remember(context) { RepositoryFactory.getTokenRepository(context) }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var selectedFeedTab by rememberSaveable { mutableIntStateOf(0) }
    var refreshVersion by rememberSaveable { mutableIntStateOf(0) }
    var cards by remember { mutableStateOf<List<LakesideCard>>(emptyList()) }
    var cursor by remember { mutableStateOf("") }
    var hasMore by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(true) }
    var isRefreshing by remember { mutableStateOf(false) }
    var isLoadingMore by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var selectedCard by remember { mutableStateOf<LakesideCard?>(null) }
    var loadMoreJob by remember { mutableStateOf<Job?>(null) }
    val currentTab by rememberUpdatedState(selectedFeedTab)

    LaunchedEffect(selectedFeedTab, refreshVersion) {
        loadMoreJob?.cancel()
        isLoading = true
        isRefreshing = true
        isLoadingMore = false
        cards = emptyList()
        cursor = ""
        hasMore = false
        error = null
        try {
            val token = tokenRepository.getToken().first()?.token
                ?.takeIf(String::isNotBlank)
                ?: throw IllegalStateException("请先登录后查看湖畔内容")
            val page = LakesideApiClient.list(
                token,
                LakesideListRequest(tab = selectedFeedTab, size = LAKESIDE_PAGE_SIZE)
            )
            cards = page.list.distinctBy { it.id }
            cursor = page.nextCursor
            hasMore = page.hasMore && page.nextCursor.isNotBlank()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (exception: Exception) {
            error = exception.message ?: "湖畔内容加载失败"
        } finally {
            isLoading = false
            isRefreshing = false
        }
    }

    fun loadMore(retryAfterError: Boolean = false) {
        val requestedTab = selectedFeedTab
        val requestedCursor = cursor
        if (isLoading || isLoadingMore || !hasMore || requestedCursor.isBlank() || (error != null && !retryAfterError)) return
        isLoadingMore = true
        error = null
        loadMoreJob = scope.launch {
            try {
                val token = tokenRepository.getToken().first()?.token
                    ?.takeIf(String::isNotBlank)
                    ?: throw IllegalStateException("请先登录后查看湖畔内容")
                val page = LakesideApiClient.list(
                    token,
                    LakesideListRequest(
                        tab = requestedTab,
                        cursor = requestedCursor,
                        size = LAKESIDE_PAGE_SIZE
                    )
                )
                if (currentTab != requestedTab || cursor != requestedCursor) return@launch
                val knownIds = cards.mapTo(mutableSetOf()) { it.id }
                cards = cards + page.list.filter { knownIds.add(it.id) }
                cursor = page.nextCursor
                hasMore = page.hasMore && page.nextCursor.isNotBlank() && page.nextCursor != requestedCursor
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (exception: Exception) {
                if (currentTab == requestedTab) error = exception.message ?: "加载更多失败"
            } finally {
                if (currentTab == requestedTab) isLoadingMore = false
            }
        }
    }

    LaunchedEffect(listState, cards.size, hasMore, isLoading, isLoadingMore, error, selectedFeedTab) {
        snapshotFlow {
            val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
            val total = listState.layoutInfo.totalItemsCount
            total > 0 && lastVisible >= total - 3
        }
            .distinctUntilChanged()
            .filter { it }
            .collectLatest { loadMore() }
    }

    Column(modifier = modifier.fillMaxSize()) {
        SecondaryScrollableTabRow(
            selectedTabIndex = selectedFeedTab,
            edgePadding = 16.dp
        ) {
            LAKESIDE_FEED_TABS.forEachIndexed { index, title ->
                Tab(
                    selected = selectedFeedTab == index,
                    onClick = { selectedFeedTab = index },
                    text = { Text(title, maxLines = 1) }
                )
            }
        }

        PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = { refreshVersion++ },
            state = rememberPullToRefreshState(),
            modifier = Modifier.fillMaxSize()
        ) {
            when {
                isLoading -> CenteredFeedState(label = "正在打捞湖畔内容…", loading = true)
                error != null && cards.isEmpty() -> CenteredFeedState(
                    label = error ?: "湖畔内容加载失败",
                    onRetry = { refreshVersion++ }
                )
                cards.isEmpty() -> CenteredFeedState(label = "这里还没有内容，稍后再来看看")
                else -> LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    item(key = "lakeside-intro") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 2.dp),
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
                            IconButton(onClick = { refreshVersion++ }) {
                                Icon(Icons.Default.Refresh, contentDescription = "刷新湖畔")
                            }
                        }
                    }

                    itemsIndexed(cards, key = { index, card -> card.id.ifBlank { "lakeside-$index" } }) { _, card ->
                        LakesideFeedCard(card = card, onClick = { selectedCard = card })
                    }

                    if (error != null) {
                        item(key = "lakeside-more-error") {
                            TextButton(onClick = { loadMore(retryAfterError = true) }, modifier = Modifier.fillMaxWidth()) {
                                Text("加载失败，点此重试")
                            }
                        }
                    } else if (isLoadingMore) {
                        item(key = "lakeside-loading-more") {
                            Box(Modifier.fillMaxWidth().padding(18.dp), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(modifier = Modifier.size(26.dp), strokeWidth = 2.5.dp)
                            }
                        }
                    } else if (!hasMore) {
                        item(key = "lakeside-end") {
                            Text(
                                "已经看到湖畔尽头",
                                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center
                            )
                        }
                    }
                }
            }
        }
    }

    selectedCard?.let { card ->
        LakesideCardDialog(card = card, onDismiss = { selectedCard = null })
    }
}

@Composable
private fun CenteredFeedState(
    label: String,
    loading: Boolean = false,
    onRetry: (() -> Unit)? = null
) {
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
    val title = cardTitle(card)
    val banner = content?.banner?.takeIf(String::isNotBlank)
    ElevatedCard(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        elevation = CardDefaults.elevatedCardElevation(defaultElevation = 1.dp, pressedElevation = 3.dp)
    ) {
        Column {
            if (banner != null) {
                AsyncImage(
                    model = banner,
                    contentDescription = "$title 封面",
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(156.dp)
                        .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)),
                    contentScale = ContentScale.Crop
                )
            }
            Column(
                modifier = Modifier.fillMaxWidth().padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val icon = content?.icon?.takeIf(String::isNotBlank)
                        ?: card.group?.avatarUrl?.takeIf(String::isNotBlank)
                        ?: card.board?.avatar?.takeIf(String::isNotBlank)
                    if (icon != null) {
                        AsyncImage(
                            model = icon,
                            contentDescription = null,
                            modifier = Modifier.size(44.dp).clip(MaterialTheme.shapes.medium),
                            contentScale = ContentScale.Crop
                        )
                        Spacer(Modifier.width(12.dp))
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
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                val summary = content?.introduction?.takeIf(String::isNotBlank)
                    ?: content?.caption?.takeIf(String::isNotBlank)
                    ?: card.group?.introduction?.takeIf(String::isNotBlank)
                    ?: card.source?.introduction?.takeIf(String::isNotBlank)
                if (summary != null) {
                    Text(
                        summary,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        card.publisher?.nickname?.takeIf(String::isNotBlank) ?: "湖畔用户",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val headcount = card.group?.headcount
                    if (headcount != null) {
                        Text(
                            "$headcount 人",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LakesideCardDialog(card: LakesideCard, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val content = card.content
    val title = cardTitle(card)
    val description = content?.description?.takeIf(String::isNotBlank)
        ?: content?.introduction?.takeIf(String::isNotBlank)
        ?: card.group?.introduction?.takeIf(String::isNotBlank)
        ?: card.source?.introduction?.takeIf(String::isNotBlank)
    val url = content?.url?.trim()?.takeIf { it.startsWith("https://") || it.startsWith("http://") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title)
                Text(lakesideTypeLabel(card.type), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            }
        },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                description?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                card.group?.let { group ->
                    val groupName = group.nickname?.takeIf(String::isNotBlank) ?: "关联群聊"
                    Text(groupName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    group.chatId?.let { Text("群 ID：$it", style = MaterialTheme.typography.bodySmall) }
                    group.headcount?.let { Text("群成员：$it", style = MaterialTheme.typography.bodySmall) }
                }
                card.board?.name?.let { Text("所属社区：$it", style = MaterialTheme.typography.bodySmall) }
                card.publisher?.nickname?.takeIf(String::isNotBlank)?.let { Text("发布者：$it", style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            if (url != null) {
                TextButton(onClick = {
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                }) { Text("打开链接") }
            }
            TextButton(onClick = onDismiss) { Text("关闭") }
        }
    )
}

private fun cardTitle(card: LakesideCard): String = when (card.type) {
    1 -> card.group?.nickname ?: card.source?.nickname ?: card.content?.name
    2 -> card.board?.name ?: card.source?.name ?: card.content?.name
    3 -> card.source?.title ?: card.content?.name ?: card.content?.caption
    4 -> card.content?.name
    else -> card.content?.name ?: card.content?.caption ?: card.source?.title
}?.takeIf(String::isNotBlank) ?: "湖畔分享"

private fun lakesideTypeLabel(type: Int): String = when (type) {
    1 -> "群聊"
    2 -> "社区"
    3 -> "文章"
    4 -> "产品"
    else -> "湖畔分享"
}
