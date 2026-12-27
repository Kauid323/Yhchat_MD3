@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class
)

package com.yhchat.canary.ui.discover

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.yhchat.canary.data.api.LakesideCard
import com.yhchat.canary.data.di.RepositoryFactory
import com.yhchat.canary.ui.base.SystemBarUtils
import com.yhchat.canary.ui.base.TransitionActivity
import com.yhchat.canary.ui.community.BoardDetailActivity
import com.yhchat.canary.ui.community.PostDetailActivity
import com.yhchat.canary.ui.components.ImageViewer
import com.yhchat.canary.ui.components.MarkdownText
import com.yhchat.canary.ui.group.GroupInfoActivity
import com.yhchat.canary.ui.theme.YhchatCanaryTheme
import java.text.DateFormat
import java.util.Date

class LakesideDetailActivity : TransitionActivity() {
    companion object {
        private const val EXTRA_CARD_ID = "lakeside_card_id"

        fun start(context: Context, cardId: String) {
            context.startActivity(Intent(context, LakesideDetailActivity::class.java).putExtra(EXTRA_CARD_ID, cardId))
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val cardId = intent.getStringExtra(EXTRA_CARD_ID)
        if (cardId.isNullOrBlank()) {
            Toast.makeText(this, "找不到这条湖畔内容", Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        enableEdgeToEdge()
        SystemBarUtils.setupTransparentSystemBars(this)
        setContent {
            val model: LakesideDetailViewModel = viewModel {
                LakesideDetailViewModel(cardId, RepositoryFactory.getLakesideRepository(applicationContext))
            }
            val state by model.uiState.collectAsStateWithLifecycle()
            YhchatCanaryTheme {
                MaterialExpressiveTheme(
                    colorScheme = MaterialTheme.colorScheme,
                    typography = MaterialTheme.typography,
                    motionScheme = MotionScheme.expressive()
                ) {
                    LakesideDetailScreen(state, onRetry = model::retry, onBack = { finish() })
                }
            }
        }
    }
}

@Composable
private fun LakesideDetailScreen(state: LakesideDetailState, onRetry: () -> Unit, onBack: () -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("湖畔详情") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                }
            )
        }
    ) { insets ->
        Box(Modifier.fillMaxSize().padding(insets), contentAlignment = Alignment.TopCenter) {
            when (state) {
                LakesideDetailState.Loading -> CenteredFeedState("正在加载湖畔详情…", loading = true)
                is LakesideDetailState.Error -> CenteredFeedState(state.message, onRetry = onRetry)
                is LakesideDetailState.Ready -> LakesideDetailContent(state.card)
            }
        }
    }
}

@Composable
private fun LakesideDetailContent(card: LakesideCard) {
    var preview by remember { mutableStateOf<String?>(null) }
    val title = cardTitle(card)
    val content = card.content
    val source = card.source
    val article = source?.content?.takeIf(String::isNotBlank)
    val descriptions = remember(card) {
        listOfNotNull(
            content?.caption, content?.introduction, content?.description,
            source?.introduction, card.group?.introduction?.takeIf { card.type == 1 }
        ).map(String::trim).filter { it.isNotBlank() && it != title && it != article }.distinct()
    }
    val screenshots = remember(content) { content?.screenshots.orEmpty().filter(String::isNotBlank) }
    LazyColumn(
        modifier = Modifier.widthIn(max = 760.dp).fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item { LakesideHeader(card, onPreview = { preview = it }) }
        items(descriptions) { text -> Text(text, style = MaterialTheme.typography.bodyLarge) }
        if (article != null) {
            item {
                if (source?.contentType == 2) {
                    MarkdownText(markdown = article, modifier = Modifier.fillMaxWidth(), onImageClick = { preview = it })
                } else {
                    Text(article, style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
        item { LakesideActions(card) }
        if (screenshots.isNotEmpty()) {
            item { Text("产品截图", style = MaterialTheme.typography.titleMedium) }
            items(screenshots) { url ->
                AsyncImage(
                    model = url,
                    contentDescription = "$title 截图",
                    modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp, max = 560.dp)
                        .clip(MaterialTheme.shapes.large).clickable { preview = url },
                    contentScale = ContentScale.Fit
                )
            }
        }
    }
    preview?.let { url ->
        val index = screenshots.indexOf(url)
        ImageViewer(
            imageUrls = if (index >= 0) screenshots else listOf(url),
            initialIndex = index.coerceAtLeast(0),
            onDismiss = { preview = null }
        )
    }
}

@Composable
private fun LakesideHeader(card: LakesideCard, onPreview: (String) -> Unit) {
    val title = cardTitle(card)
    val artwork = rememberLakesideArtwork(card)
    val source = card.source
    val publisher = card.publisher?.nickname?.takeIf(String::isNotBlank)
    val date = remember(card.publishTime) {
        if (card.publishTime > 0) DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
            .format(Date(card.publishTime * 1000L)) else null
    }
    val info = buildList {
        when (card.type) {
            1 -> {
                (card.group?.chatId ?: source?.chatId)?.takeIf(String::isNotBlank)?.let { add("群 ID：$it") }
                (card.group?.headcount ?: source?.headcount)?.let { add("$it 位成员") }
            }
            2 -> {
                (card.board?.memberCount ?: source?.memberCount)?.let { add("$it 位成员") }
                (card.board?.postCount ?: source?.postCount)?.let { add("$it 篇帖子") }
            }
            3 -> {
                source?.senderNickname?.takeIf { it.isNotBlank() && it != publisher }?.let { add("作者：$it") }
                source?.likeCount?.let { add("$it 赞") }
                source?.commentCount?.let { add("$it 条评论") }
            }
        }
    }
    Column(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.extraLarge)) {
        // Inline post images already appear in the rendered article.
        card.content?.banner?.takeIf(String::isNotBlank)?.let { url ->
            AsyncImage(
                model = url,
                contentDescription = "$title 封面",
                modifier = Modifier.fillMaxWidth().aspectRatio(1.9f).clickable { onPreview(url) },
                contentScale = ContentScale.Crop
            )
        }
        Column(
            modifier = Modifier.fillMaxWidth().lakesideGradient(artwork.paletteUrl).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                artwork.icon?.let { url ->
                    AsyncImage(
                        model = url,
                        contentDescription = null,
                        modifier = Modifier.size(60.dp).clip(MaterialTheme.shapes.large),
                        contentScale = ContentScale.Crop
                    )
                }
                Column(Modifier.weight(1f)) {
                    Text(lakesideTypeLabel(card.type), style = MaterialTheme.typography.labelLarge)
                    Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                }
            }
            if (info.isNotEmpty()) Text(info.joinToString(" · "), style = MaterialTheme.typography.bodyMedium)
            if (publisher != null || date != null) {
                Text(
                    listOfNotNull(publisher, date).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.86f)
                )
            }
        }
    }
}

@Composable
private fun LakesideActions(card: LakesideCard) {
    val context = LocalContext.current
    val source = card.source
    val title = cardTitle(card)
    val groupId = card.group?.chatId?.takeIf(String::isNotBlank)
        ?: source?.chatId?.takeIf { card.type == 1 && it.isNotBlank() }
        ?: card.content?.groupId?.takeIf(String::isNotBlank)
    val boardId = listOfNotNull(
        card.board?.id,
        source?.id?.toLongOrNull()?.takeIf { card.type == 2 },
        source?.boardId?.takeIf { card.type == 3 },
        card.content?.boardId
    ).firstOrNull { it in 1L..Int.MAX_VALUE.toLong() }?.toInt()
    val postId = source?.id?.toIntOrNull()?.takeIf { card.type == 3 && it > 0 }
    val url = card.content?.url?.trim()?.let(Uri::parse)?.takeIf {
        (it.scheme == "https" || it.scheme == "http") && !it.host.isNullOrBlank()
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (url != null) {
            Button(
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, url)) }.onFailure {
                        Toast.makeText(context, "无法打开链接", Toast.LENGTH_SHORT).show()
                    }
                }
            ) { Text("打开链接") }
        }
        if (postId != null) {
            Button(modifier = Modifier.fillMaxWidth(), onClick = {
                context.startActivity(Intent(context, PostDetailActivity::class.java)
                    .putExtra("post_id", postId).putExtra("post_title", title))
            }) { Text("查看原帖和评论") }
        }
        if (card.type != 1 && card.group != null) {
            val group = card.group
            val info = listOfNotNull(
                group?.nickname?.takeIf(String::isNotBlank), groupId?.let { "群 ID：$it" },
                group?.headcount?.let { "$it 位成员" }
            )
            if (info.isNotEmpty()) Text(info.joinToString(" · "), style = MaterialTheme.typography.bodyMedium)
        }
        if (groupId != null) {
            val name = card.group?.nickname ?: if (card.type == 1) title else "关联群聊"
            OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = {
                GroupInfoActivity.start(context, groupId, name)
            }) { Text(if (card.type == 1) "查看群资料" else "查看关联群聊") }
        }
        if (boardId != null) {
            val name = card.board?.name ?: if (card.type == 2) title else "所属社区"
            OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = {
                context.startActivity(Intent(context, BoardDetailActivity::class.java)
                    .putExtra("board_id", boardId).putExtra("board_name", name))
            }) { Text(if (card.type == 2) "进入社区" else "进入社区 · $name") }
        } else if (card.type != 2) {
            card.board?.name?.takeIf(String::isNotBlank)?.let { Text("所属社区：$it") }
        }
    }
}
