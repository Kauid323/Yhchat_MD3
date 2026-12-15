package com.yhchat.canary.ui.community

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.text.ClickableText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Comment
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.MonetizationOn
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.MonetizationOn
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.yhchat.canary.crash.CrashHandler
import com.yhchat.canary.data.di.RepositoryFactory
import com.yhchat.canary.data.model.CommunityBoard
import com.yhchat.canary.data.model.CommunityComment
import com.yhchat.canary.data.model.CommunityPost
import com.yhchat.canary.ui.base.BaseActivity
import com.yhchat.canary.ui.components.ImageUtils
import com.yhchat.canary.ui.components.ImageViewer
import com.yhchat.canary.ui.components.MarkdownText
import com.yhchat.canary.ui.components.htmltext.AdvancedHtmlRenderer
import com.yhchat.canary.ui.components.htmltext.HtmlParseLimits
import com.yhchat.canary.ui.components.LocalRenderedTextSearch
import com.yhchat.canary.ui.components.RenderedTextSearchState
import com.yhchat.canary.ui.components.rememberRenderedTextSearchBinding
import com.yhchat.canary.ui.components.highlightRenderedText
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import com.yhchat.canary.ui.share.SendToChatActivity
import com.yhchat.canary.ui.share.SendToChatContent
import com.yhchat.canary.ui.components.LocalPageScroll
import com.yhchat.canary.ui.components.pageScroll
import com.yhchat.canary.ui.components.rememberPageScrollState
import com.yhchat.canary.ui.components.rememberScrollProgress
import com.yhchat.canary.ui.theme.YhchatCanaryTheme
import com.yhchat.canary.ui.user.UserDetailActivity
import com.yhchat.canary.utils.UnifiedLinkHandler
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import java.text.DecimalFormat
import java.util.regex.Pattern
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.input.nestedscroll.nestedScroll

private fun TextUnit.scaledOrUnspecified(multiplier: Float): TextUnit {
    return if (this == TextUnit.Unspecified) {
        TextUnit.Unspecified
    } else {
        this * multiplier
    }
}

/**
 * 文章详情Activity
 */
@AndroidEntryPoint
class PostDetailActivity : BaseActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        
        // 首先尝试处理深度链接
        var postId = intent.getIntExtra("post_id", 0)
        var postTitle = intent.getStringExtra("post_title") ?: "文章详情"
        // 处理深度链接
        if (postId == 0 && intent.data != null) {
            val deepLinkPostId = UnifiedLinkHandler.extractPostIdFromLink(intent.data.toString())
            if (deepLinkPostId != null) {
                postId = deepLinkPostId
                postTitle = "文章详情"
            }
        }
        
        setContent {
            YhchatCanaryTheme {
                val viewModel: PostDetailViewModel = viewModel {
                    PostDetailViewModel(
                        communityRepository = RepositoryFactory.getCommunityRepository(this@PostDetailActivity),
                        tokenRepository = RepositoryFactory.getTokenRepository(this@PostDetailActivity),
                        userRepository = RepositoryFactory.getUserRepository(this@PostDetailActivity),
                        friendRepository = RepositoryFactory.getFriendRepository(this@PostDetailActivity)
                    )
                }
                
                PostDetailScreen(
                    postId = postId,
                    postTitle = postTitle,
                    viewModel = viewModel,
                    onBackClick = { finish() }
                )
            }
        }
    }
}

/**
 * 文章内容卡片
 */
@Composable
fun PostContentCard(
    post: CommunityPost,
    board: CommunityBoard? = null,
    token: String = "",
    onLikeClick: () -> Unit,
    onCollectClick: () -> Unit,
    onCommentClick: () -> Unit = {},
    onRewardClick: () -> Unit = {},
    onReportClick: () -> Unit = {},
    searchQuery: String = "",
    renderAsHtml: Boolean = false,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var showImageViewer by remember { mutableStateOf(false) }
    var currentImageUrl by remember { mutableStateOf("") }
    val trimmedSearchQuery = searchQuery.trim()

    
    // 版式照 Oolong 的 FirstPostContent：
    //   标题（22sp 粗体，行高 32sp）
    //   ↓ 14dp
    //   作者行：28dp 小头像 + 名字 + 时间（靠右）
    //   ↓ 16dp
    //   正文（左 padding 16dp）
    Column(modifier = modifier.fillMaxWidth()) {
        // ===== 标题 =====
        SelectionContainer {
            if (trimmedSearchQuery.isBlank()) {
                Text(
                    text = post.title,
                    fontSize = 22.sp,
                    lineHeight = 32.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                )
            } else {
                HighlightedArticleText(
                    text = post.title,
                    keyword = trimmedSearchQuery,
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontSize = 22.sp,
                        lineHeight = 32.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // ===== 作者行：头像 + 名字在左，时间在右 =====
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable {
                        UserDetailActivity.start(
                            context = context,
                            userId = post.senderId,
                            userName = post.senderNickname
                        )
                    }
            ) {
                CommentAvatar(
                    url = post.senderAvatar,
                    name = post.senderNickname,
                    size = 28.dp
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            // 名字：14sp SemiBold，权重吃掉剩余宽度
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = post.senderNickname,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (post.isVip == 1) {
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "VIP",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            // 时间靠右，跟 Oolong 一样压在作者行的行尾
            Text(
                text = post.createTimeText,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        // ===== 正文 =====
        val openImage: (String) -> Unit = { imageUrl ->
            currentImageUrl = imageUrl
            showImageViewer = true
        }
        if (renderAsHtml) {
            AdvancedHtmlRenderer(
                html = post.content,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                onImageClick = openImage,
                onLinkClick = { url -> UnifiedLinkHandler.handleLink(context, url) },
                parseLimits = HtmlParseLimits.TestPage
            )
        } else if (post.contentType == 2) {
            MarkdownText(
                markdown = post.content,
                textColor = MaterialTheme.colorScheme.onSurface,
                onImageClick = openImage,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                enableHtmlRendering = true,
                highlightKeyword = trimmedSearchQuery
            )
        } else {
            // 普通文本内容，或搜索态下统一高亮
            SelectionContainer {
                if (trimmedSearchQuery.isBlank()) {
                    ArticleLinkText(
                        text = post.content,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            lineHeight = MaterialTheme.typography.bodyMedium.lineHeight.scaledOrUnspecified(1.3f),
                            color = MaterialTheme.colorScheme.onSurface
                        ),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                    )
                } else {
                    HighlightedArticleText(
                        text = post.content,
                        keyword = trimmedSearchQuery,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            lineHeight = MaterialTheme.typography.bodyMedium.lineHeight.scaledOrUnspecified(1.3f),
                            color = MaterialTheme.colorScheme.onSurface
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // 群聊来源信息
        post.group?.let { group ->
            if (!group.groupId.isNullOrEmpty() && group.groupId != "0") {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .clickable {
                            // 使用统一链接处理器跳转到群聊添加页面
                            val groupLink = "yunhu://chat-add?id=${group.groupId}&type=group"
                            UnifiedLinkHandler.handleLink(context, groupLink)
                        },
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AsyncImage(
                            model = group.avatarUrl,
                            contentDescription = group.name,
                            modifier = Modifier.size(32.dp),
                            contentScale = ContentScale.Crop
                        )

                        Spacer(modifier = Modifier.width(8.dp))

                        Text(
                            text = "来自 ${group.name}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }
    
    // 图片预览器
    if (showImageViewer) {
        ImageViewer(
            imageUrl = currentImageUrl,
            onDismiss = { showImageViewer = false }
        )
    }
    
}

@Composable
fun PostBottomActionBarDuo3(
    post: CommunityPost,
    onLikeClick: () -> Unit,
    onCollectClick: () -> Unit,
    onRewardClick: () -> Unit,
    onCommentInputToggle: () -> Unit,
    isSearchExpanded: Boolean,
    searchText: String,
    searchResultCount: Int,
    currentSearchResult: Int,
    onPreviousSearchResult: () -> Unit,
    onNextSearchResult: () -> Unit,
    onSearchTextChange: (String) -> Unit,
    onSearchToggle: () -> Unit,
    /** 嵌入详情中展开评论侧栏并发送草稿；默认弹起评论输入面板。 */
    onCommentCompose: () -> Unit = onCommentInputToggle,
    commentActionLabel: String = "评论",
    commentActionIsSend: Boolean = false,
    commentActionEnabled: Boolean = true,
    commentActionSending: Boolean = false,
    modifier: Modifier = Modifier
) {
    val searchFieldAlpha by animateFloatAsState(
        targetValue = if (isSearchExpanded) 1f else 0f,
        animationSpec = tween(180),
        label = "postDetailSearchFieldAlpha"
    )

    // 文章点赞按钮的过渡色与弹跳。跟评论区那个点赞同一套手感，
    // 两处点赞的反馈一致，不会显得一个是「高级」一个是「简陋」。
    val postLiked = post.isLiked == "1"
    val likeContainerColor by animateColorAsState(
        targetValue = if (postLiked) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.surfaceContainer
        },
        animationSpec = tween(200),
        label = "postLikeContainer"
    )
    val likeContentColor by animateColorAsState(
        targetValue = if (postLiked) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = tween(200),
        label = "postLikeContent"
    )
    val postLikeScale by animateFloatAsState(
        targetValue = if (postLiked) 1.15f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "postLikeScale"
    )

    // 收藏、打赏跟点赞同构，各自一套过渡色。
    // 三个按钮的选中动画节奏一致，用户不用为每个按钮重新适应。
    val collected = post.isCollected == 1
    val collectContainerColor by animateColorAsState(
        targetValue = if (collected) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.surfaceContainer
        },
        animationSpec = tween(200),
        label = "postCollectContainer"
    )
    val collectContentColor by animateColorAsState(
        targetValue = if (collected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = tween(200),
        label = "postCollectContent"
    )
    val collectScale by animateFloatAsState(
        targetValue = if (collected) 1.15f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "postCollectScale"
    )

    val rewarded = post.isReward == 1
    val rewardContainerColor by animateColorAsState(
        targetValue = if (rewarded) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.surfaceContainer
        },
        animationSpec = tween(200),
        label = "postRewardContainer"
    )
    val rewardContentColor by animateColorAsState(
        targetValue = if (rewarded) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = tween(200),
        label = "postRewardContent"
    )

    // 注意：这一层（以及 bottomBar 那一层）**不能有任何背景色/底色**，
    // 文章要能从按钮之间和按钮周围露出来，只有按钮自己是实心的（挡住它自己那一小块）。
    Row(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Box(
            modifier = if (isSearchExpanded) Modifier.width(0.dp) else Modifier.weight(1f),
            contentAlignment = Alignment.CenterStart
        ) {
            androidx.compose.animation.AnimatedVisibility(
                visible = !isSearchExpanded,
                enter = expandHorizontally(
                    expandFrom = Alignment.Start,
                    animationSpec = tween(220)
                ) + fadeIn(animationSpec = tween(180)),
                exit = shrinkHorizontally(
                    shrinkTowards = Alignment.Start,
                    animationSpec = tween(220)
                ) + fadeOut(animationSpec = tween(160))
            ) {
                Row(
                    modifier = Modifier
                        // 真悬浮：按钮自己是不透明的 + 阴影，内容从它下面/周围滚过去
                        .shadow(elevation = 8.dp, shape = RoundedCornerShape(50))
                        .clip(RoundedCornerShape(50))
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                        .padding(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        modifier = Modifier.clickable { onLikeClick() },
                        shape = RoundedCornerShape(24.dp),
                        // 底色走过渡：点赞瞬间从灰变主色是硬切，看着像闪了一下；
                        // 过渡一下才有「按下去点亮」的感觉
                        color = likeContainerColor
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = if (post.isLiked == "1") Icons.Filled.ThumbUp else Icons.Outlined.ThumbUp,
                                contentDescription = "点赞",
                                tint = likeContentColor,
                                modifier = Modifier
                                    .size(18.dp)
                                    .scale(postLikeScale)
                            )
                            Text(
                                text = post.likeNum.toString(),
                                style = MaterialTheme.typography.labelMedium,
                                color = likeContentColor
                            )
                        }
                    }

                    Surface(
                        modifier = Modifier.clickable { onCollectClick() },
                        shape = RoundedCornerShape(24.dp),
                        color = collectContainerColor
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = if (collected) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                                contentDescription = "收藏",
                                tint = collectContentColor,
                                modifier = Modifier
                                    .size(18.dp)
                                    .scale(collectScale)
                            )
                            Text(
                                text = post.collectNum.toString(),
                                style = MaterialTheme.typography.labelMedium,
                                color = collectContentColor
                            )
                        }
                    }

                    Surface(
                        modifier = Modifier.clickable { onRewardClick() },
                        shape = RoundedCornerShape(24.dp),
                        color = rewardContainerColor
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = if (rewarded) Icons.Filled.MonetizationOn else Icons.Outlined.MonetizationOn,
                                contentDescription = "打赏",
                                tint = rewardContentColor,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = formatRewardAmount(post.amountNum),
                                style = MaterialTheme.typography.labelMedium,
                                color = rewardContentColor
                            )
                        }
                    }
                }
            }
        }

        Row(
            modifier = Modifier
                .then(if (isSearchExpanded) Modifier.weight(1f) else Modifier)
                // 真悬浮：按钮自己是不透明的 + 阴影，内容从它下面/周围滚过去
                .shadow(elevation = 8.dp, shape = RoundedCornerShape(50))
                .clip(RoundedCornerShape(50))
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                .height(if (isSearchExpanded) 48.dp else 40.dp)
                .padding(start = 4.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = (if (isSearchExpanded) Modifier.weight(1f) else Modifier.width(0.dp))
                    .height(48.dp),
                contentAlignment = Alignment.CenterEnd
            ) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    shape = RoundedCornerShape(16.dp),
                    color = Color.Transparent,
                    shadowElevation = 0.dp
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        BasicTextField(
                            value = searchText,
                            onValueChange = onSearchTextChange,
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(
                                color = MaterialTheme.colorScheme.onSurface
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .alpha(searchFieldAlpha),
                            decorationBox = { innerTextField ->
                                if (searchText.isEmpty()) {
                                    Text(
                                        text = "搜索正文",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                                    )
                                }
                                innerTextField()
                            }
                        )
                        if (isSearchExpanded) {
                            Text(
                                text = "$currentSearchResult/$searchResultCount",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.semantics {
                                    stateDescription = "第 $currentSearchResult 个，共 $searchResultCount 个结果"
                                }
                            )
                            IconButton(
                                onClick = onPreviousSearchResult,
                                enabled = searchText.isNotBlank(),
                                modifier = Modifier.size(40.dp)
                            ) {
                                Icon(Icons.Default.KeyboardArrowUp, contentDescription = "上一个搜索结果")
                            }
                            IconButton(
                                onClick = onNextSearchResult,
                                enabled = searchText.isNotBlank(),
                                modifier = Modifier.size(40.dp)
                            ) {
                                Icon(Icons.Default.KeyboardArrowDown, contentDescription = "下一个搜索结果")
                            }
                        }
                    }
                }
            }

            // 评论按钮药丸：原来的「评论输入」入口在这里，点它弹起输入面板，
            // 而不是把输入条常驻在底部。搜索展开时藏起来，让输入框占满药丸。
            androidx.compose.animation.AnimatedVisibility(
                visible = !isSearchExpanded,
                enter = fadeIn(animationSpec = tween(180)) +
                    expandHorizontally(expandFrom = Alignment.End, animationSpec = tween(220)),
                exit = fadeOut(animationSpec = tween(140)) +
                    shrinkHorizontally(shrinkTowards = Alignment.End, animationSpec = tween(200))
            ) {
                Surface(
                    modifier = Modifier.clickable(
                        enabled = commentActionEnabled && !commentActionSending,
                        onClick = onCommentCompose
                    ),
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.surfaceContainer
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        if (commentActionSending) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(
                                imageVector = if (commentActionIsSend) Icons.AutoMirrored.Filled.Send
                                    else Icons.AutoMirrored.Filled.Comment,
                                contentDescription = commentActionLabel,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Text(
                            text = commentActionLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            IconButton(
                onClick = onSearchToggle,
                modifier = Modifier.size(32.dp),
                colors = IconButtonDefaults.iconButtonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    contentColor = MaterialTheme.colorScheme.onSurface
                )
            ) {
                Crossfade(
                    targetState = isSearchExpanded,
                    animationSpec = tween(180),
                    label = "post_detail_search_toggle"
                ) { expanded ->
                    Icon(
                        imageVector = if (expanded) Icons.Default.Close else Icons.Default.Search,
                        contentDescription = if (expanded) "关闭搜索" else "搜索",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

/* -------------------------------------------------------------------------- */
/*  评论区：楼层样式                                                           */
/* -------------------------------------------------------------------------- */

/** 楼层左侧栏：楼栏宽 Gutter，整体从 GutterStart 开始，竖线落在楼栏中线上。 */
private val FloorGutter = 52.dp
private val FloorAvatarSize = 36.dp
private val FloorGutterStart = 4.dp

/** 回复的小头像，以及它在第一行上的中心高度（分支从这里拐出去）。 */
private val ReplyAvatarSize = 22.dp
private val ReplyAvatarCenter = 12.dp
private val ReplyBranchRadius = 12.dp

/** 竖线：细，用文字色的一层淡染，不抢内容。 */
private val FloorRuleWidth = 1.25.dp
private const val FloorRuleAlpha = 0.16f

/**
 * 楼层之间的间距。
 *
 * 这个值必须同时出现在两处，否则竖线一定会断：
 *  1. `LazyColumn` 的 `verticalArrangement = Arrangement.spacedBy(FloorGap)`
 *  2. 楼层 Canvas 的主线往下多画 `FloorGap`，画穿 item 之间的那段空隙
 * 两个值写死成同一个常量，改一处就同步。
 */
private val FloorGap = 12.dp

@Composable
private fun floorRuleColor(): Color =
    MaterialTheme.colorScheme.onSurface.copy(alpha = FloorRuleAlpha)

/**
 * 评论项，按论坛楼层的样式排：
 * 左栏是作者头像 + 压在头像下沿的楼层号，一条细竖线从头像中心一路往下串到下一层；
 * 右边是楼层正文。楼层里的回复挂在竖线的小分支上。
 */
@Composable
fun CommentItem(
    comment: CommunityComment,
    floor: Int,
    startsRule: Boolean = false,
    isLz: Boolean = false,
    canDelete: Boolean = false,
    onLikeClick: (Int) -> Unit = {},
    onReplyClick: (CommunityComment) -> Unit = {},
    onLoadReplies: (Int) -> Unit = {},
    repliesOverride: List<CommunityComment>? = null,
    replyLoading: Boolean = false,
    replyHasMore: Boolean = false,
    replyError: String? = null,
    onLoadMoreReplies: (Int) -> Unit = {},
    onDeleteClick: (CommunityComment) -> Unit = {},
    onReportClick: (CommunityComment) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val rule = floorRuleColor()
    val replies = repliesOverride ?: comment.replies.orEmpty()
    val density = LocalDensity.current

    LaunchedEffect(comment.id) {
        onLoadReplies(comment.id)
    }

    // 整层（楼层 + 回复）自己的布局坐标，回复靠它换算「我相对这层顶部有多高」
    var floorCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    // 每条回复的小头像中心在整层里的 y（像素），回复布局完就报上来
    val branchYs = remember { mutableStateMapOf<Int, Float>() }

    // 整层是**一张 Canvas + 一层内容**：
    //   0.0 ─┬─ 楼层正文 …… ↓
    //        ├─→ 回复1
    //        ├─→ 回复2
    //        └─→（到此为止，线不再往下拖）
    //
    // 竖线是**一条连续 Path**，不是每层各画一段再拼 —— 拼接会在
    // 楼层与回复、回复与回复之间留下缝，那正是之前看着「断掉」的原因。
    Box(
        modifier = modifier
            .fillMaxWidth()
            // 右侧留 16dp 给正文，左边由楼栏自己控制（从 4dp 起）
            .padding(end = 16.dp)
            .onGloballyPositioned { floorCoords = it }
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val x = (FloorGutterStart + FloorGutter / 2).toPx()
            val top = if (startsRule) (10.dp + FloorAvatarSize / 2).toPx() else 0f
            val r = ReplyBranchRadius.toPx()
            val endX = (FloorGutterStart + FloorGutter).toPx()
            // LazyColumn 的 spacedBy 把间距放在 item 之间，Canvas 只覆盖 item 自身高度，
            // 那 12dp 就是线断掉的地方。这里让主线画穿自己的下边界、延伸进那段间隙，
            // 下一层的顶正好接上 —— 线才是从头连到尾的。
            val overflow = FloorGap.toPx()

            // 主线：从起点一路画到下一层，中间不中断
            drawLine(
                color = rule,
                start = Offset(x, top),
                end = Offset(x, size.height + overflow),
                strokeWidth = FloorRuleWidth.toPx()
            )

            // 分支：每条回复一条，从主线拐出去。单独画，不跟主线抢同一个 Path。
            branchYs.values.forEach { y ->
                val branch = Path().apply {
                    moveTo(x, y - r)
                    arcTo(
                        rect = Rect(x, y - 2 * r, x + 2 * r, y),
                        startAngleDegrees = 180f,
                        sweepAngleDegrees = -90f,
                        forceMoveTo = false
                    )
                    lineTo(endX, y)
                }
                drawPath(branch, rule, style = Stroke(FloorRuleWidth.toPx()))
            }
        }

        Column(modifier = Modifier.fillMaxWidth()) {
            // ===== 楼层本体 =====
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min)
            ) {
                // 左栏只占位（竖线由上面的整层 Canvas 画），头像和楼层号画在上面
                Box(
                    modifier = Modifier
                        .padding(start = FloorGutterStart)
                        .width(FloorGutter)
                        .height(IntrinsicSize.Min)
                ) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 10.dp),
                        contentAlignment = Alignment.BottomCenter
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable {
                                    UserDetailActivity.start(
                                        context = context,
                                        userId = comment.senderId,
                                        userName = comment.senderNickname
                                    )
                                }
                                .padding(bottom = 14.dp)
                        ) {
                            CommentAvatar(
                                url = comment.senderAvatar,
                                name = comment.senderNickname,
                                size = FloorAvatarSize
                            )
                        }

                        // 楼层号：压在头像下沿
                        FloorBadge(floor = floor)
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))

                // ===== 右侧：楼层正文 =====
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(top = 10.dp, bottom = 4.dp)
                ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = comment.senderNickname,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (comment.isVip == 1) {
                        Spacer(modifier = Modifier.width(4.dp))
                        Surface(
                            color = MaterialTheme.colorScheme.primary,
                            shape = RoundedCornerShape(4.dp)
                        ) {
                            Text(
                                text = "VIP",
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                        }
                    }
                    // 楼主标：跟「只看楼主」呼应，一眼看出哪几层是他自己
                    if (isLz) {
                        Spacer(modifier = Modifier.width(4.dp))
                        Surface(
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(4.dp)
                        ) {
                            Text(
                                text = "楼主",
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(2.dp))

                Text(
                    text = comment.createTimeText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(modifier = Modifier.height(6.dp))

                // 正文 - 支持选择复制
                SelectionContainer {
                    Text(
                        text = comment.content,
                        style = MaterialTheme.typography.bodyMedium,
                        lineHeight = 22.sp
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))

                // 楼层操作：点赞、回复在左，删除/举报在右，都压成小字，不抢正文
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.clickable { onLikeClick(comment.id) }
                        ) {
                            // 点赞后图标弹一下：点下去立刻有反馈，不等网络回来。
                            // 用 spring 的 bouncy 而不是直接换颜色 —— 换色的延迟
                            // 会让人以为没点上，得多点几次。
                            val liked = comment.isLiked == "1"
                            val likeScale by animateFloatAsState(
                                targetValue = if (liked) 1.15f else 1f,
                                animationSpec = spring(
                                    dampingRatio = Spring.DampingRatioMediumBouncy,
                                    stiffness = Spring.StiffnessMedium
                                ),
                                label = "commentLikeScale"
                            )
                            // 颜色也走过渡，避免主色/灰色之间硬切
                            val likeTint by animateColorAsState(
                                targetValue = if (liked) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                animationSpec = tween(180),
                                label = "commentLikeTint"
                            )

                            Icon(
                                imageVector = if (liked) Icons.Filled.ThumbUp else Icons.Outlined.ThumbUp,
                                contentDescription = "点赞",
                                tint = likeTint,
                                modifier = Modifier
                                    .size(15.dp)
                                    .scale(likeScale)
                            )
                            if (comment.likeNum > 0) {
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = comment.likeNum.toString(),
                                    style = MaterialTheme.typography.labelSmall,
                                    // 跟图标共用同一个过渡色，点赞时一起变色
                                    color = likeTint
                                )
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.clickable { onReplyClick(comment) }
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Comment,
                                contentDescription = "回复",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(15.dp)
                            )
                            if (comment.repliesNum > 0) {
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = comment.repliesNum.toString(),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                        Spacer(modifier = Modifier.weight(1f))

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (canDelete) {
                                FloorAction("删除", color = MaterialTheme.colorScheme.error) {
                                    onDeleteClick(comment)
                                }
                            }
                            FloorAction("举报") { onReportClick(comment) }
                        }
                    }
                }
            }

            // ===== 楼层里的回复：挂到同一条竖线的分支上 =====
            replies.forEachIndexed { index, reply ->
                CommentReplyItem(
                    reply = reply,
                    isLast = index == replies.lastIndex,
                    onLikeClick = onLikeClick,
                    onReplyClick = onReplyClick,
                    // 上报「这条回复的小头像中心，相对整层顶部有多高」。
                    onPlaced = { replyCoords ->
                        val floor = floorCoords
                        if (floor != null && floor.isAttached && replyCoords.isAttached) {
                            val avatarCenterPx = with(density) { ReplyAvatarCenter.toPx() }
                            val y = floor.localPositionOf(replyCoords, Offset.Zero).y + avatarCenterPx
                            if (branchYs[reply.id] != y) branchYs[reply.id] = y
                        }
                    }
                )
            }

            if (replyLoading) {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(start = 72.dp, top = 8.dp, bottom = 8.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                }
            } else if (replyError != null) {
                TextButton(
                    onClick = { onLoadReplies(comment.id) },
                    modifier = Modifier.padding(start = 72.dp)
                ) { Text("加载回复失败，点此重试", color = MaterialTheme.colorScheme.error) }
            } else if (replyHasMore) {
                TextButton(
                    onClick = { onLoadMoreReplies(comment.id) },
                    modifier = Modifier.padding(start = 72.dp)
                ) { Text("查看更多回复") }
            }
        }
    }
}

/**
 * 楼层号牌，形如 `15L`。
 *
 * 对照截图：一块**实心白/灰底的小圆角牌**，压在头像下沿，比头像略宽；
 * 数字是深色粗体。不是描边胶囊，也不做「嵌进头像」的缺口 —— 就是一块独立的牌子。
 * 宽度上限取楼栏宽，四位数以上的楼层保持单行不撑破左栏。
 */
@Composable
private fun FloorBadge(floor: Int) {
    Box(
        modifier = Modifier
            .widthIn(min = FloorAvatarSize - 4.dp, max = FloorGutter)
            .clip(RoundedCornerShape(6.dp))
            .background(MaterialTheme.colorScheme.surface)
            .padding(horizontal = 7.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = "${floor}L",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1
        )
    }
}

/** 楼层操作的小字按钮，比 TextButton 更安静。 */
@Composable
private fun FloorAction(
    text: String,
    color: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    onClick: () -> Unit
) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = color,
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 4.dp)
    )
}

/**
 * 楼层里的一条回复。
 *
 * **自己不画竖线** —— 整层的竖线和所有分支由 `CommentItem` 那张 Canvas
 * 用一条 Path 画完，这里只上报「小头像中心相对这层顶部的高度」（[onPlaced]），
 * 分支就从那个 y 拐出去。这样楼层与回复、回复与回复之间的竖线是**连着**的，
 * 不会各画一段拼出缝来。
 *
 * 左边留出 [FloorGutter] 给分支走线，内容从楼栏之后开始 ——
 * 所以整层的正文是**统一左边距**，不是每层各缩各的。
 */
@Composable
fun CommentReplyItem(
    reply: CommunityComment,
    isLast: Boolean = false,
    onLikeClick: (Int) -> Unit = {},
    onReplyClick: (CommunityComment) -> Unit = {},
    onPlaced: (LayoutCoordinates) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            // 把自己的布局坐标交出去，整层用它换算分支该从哪个 y 拐
            .onGloballyPositioned { onPlaced(it) }
    ) {
        // 楼栏：只占位，让内容从竖线右边开始
        Spacer(
            modifier = Modifier
                .padding(start = FloorGutterStart)
                .width(FloorGutter)
        )

        Row(
            modifier = Modifier
                .weight(1f)
                .padding(bottom = 10.dp),
            verticalAlignment = Alignment.Top
        ) {
            // 头像跟第一行文字居中对齐：外层加 top padding 把它压到文字的
            // 视觉中线上。padding 必须在外层 —— 放进 CommentAvatar 内部
            // 会把头像本身压小（padding 在 size 之后就会缩内容）。
            Box(
                modifier = Modifier
                    .padding(top = ReplyAvatarCenter - ReplyAvatarSize / 2)
                    .clip(CircleShape)
                    .clickable {
                        UserDetailActivity.start(
                            context = context,
                            userId = reply.senderId,
                            userName = reply.senderNickname
                        )
                    }
            ) {
                CommentAvatar(
                    url = reply.senderAvatar,
                    name = reply.senderNickname,
                    size = ReplyAvatarSize
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            // 截图里回复是「昵称: 内容」排在同一段里，时间单独一行在下面
            Column(modifier = Modifier.weight(1f)) {
                SelectionContainer {
                    // 昵称 + 冒号 + 内容 拼成一段，昵称加粗，读起来就是一问一答的一行
                    Text(
                        text = buildAnnotatedString {
                            withStyle(
                                SpanStyle(
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            ) {
                                append(reply.senderNickname)
                                if (reply.isVip == 1) append(" VIP")
                                append(": ")
                            }
                            withStyle(SpanStyle(color = MaterialTheme.colorScheme.onSurface)) {
                                append(reply.content)
                            }
                        },
                        style = MaterialTheme.typography.bodySmall,
                        lineHeight = 20.sp
                    )
                }

                Spacer(modifier = Modifier.height(3.dp))

                Text(
                    text = reply.createTimeText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                )

                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    val liked = reply.isLiked == "1"
                    val likeScale by animateFloatAsState(
                        targetValue = if (liked) 1.15f else 1f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioMediumBouncy,
                            stiffness = Spring.StiffnessMedium
                        ),
                        label = "replyLikeScale"
                    )
                    val likeTint by animateColorAsState(
                        targetValue = if (liked) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        animationSpec = tween(180),
                        label = "replyLikeTint"
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clickable { onLikeClick(reply.id) }
                    ) {
                        Icon(
                            imageVector = if (liked) Icons.Filled.ThumbUp else Icons.Outlined.ThumbUp,
                            contentDescription = "点赞",
                            tint = likeTint,
                            modifier = Modifier.size(15.dp).scale(likeScale)
                        )
                        if (reply.likeNum > 0) {
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = reply.likeNum.toString(),
                                style = MaterialTheme.typography.labelSmall,
                                color = likeTint
                            )
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clickable { onReplyClick(reply) }
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Comment,
                            contentDescription = "回复",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(15.dp)
                        )
                        if (reply.repliesNum > 0) {
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = reply.repliesNum.toString(),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * 评论区标题：左边「评论 + 条数」，右边「全部 / 只看楼主」。
 * 窄屏承接正文并保留上方间距；宽屏作为独立评论栏的等高顶栏。
 */
@Composable
private fun CommentSectionHeader(
    total: Int,
    visibleCount: Int,
    filterLzOnly: Boolean,
    onFilterChange: (Boolean) -> Unit,
    onCopyPost: () -> Unit = {},
    useTopBarHeight: Boolean = false
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (useTopBarHeight) Modifier.height(DetailBarRowHeight)
                else Modifier.padding(top = 8.dp)
            )
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                text = "评论",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.width(6.dp))
            // 数字用 AnimatedContent 横向滑动切换：
            // 从「23」切到「3/23」时整段宽度会变，硬换会顶一下标题。
            // 指定 sizeTransform 让宽度平滑过渡，而不是跳变。
            AnimatedContent(
                targetState = if (filterLzOnly) "$visibleCount/$total" else "$total",
                transitionSpec = {
                    (slideInHorizontally { it / 2 } + fadeIn()) togetherWith
                        (slideOutHorizontally { -it / 2 } + fadeOut())
                },
                modifier = Modifier.padding(bottom = 2.dp),
                label = "commentCountText"
            ) { text ->
                Text(
                    text = text,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(modifier = Modifier.weight(1f))
        // 「只看楼主」放在评论区这儿：它筛的是本篇评论，放在顶栏反而离内容太远
        CommentFilterToggle(
            filterLzOnly = filterLzOnly,
            onFilterChange = onFilterChange
        )
    }
}

/**
 * 评论区里的「全部 / 只看楼主」。
 *
 * 两格胶囊，选中项底下有一块滑动的实底 —— 跟 M3 的 segmented button 一个观感。
 *
 * 选中态用**一块会滑动的指示器**，而不是每格各自换背景：
 *   - 换背景是硬切，点下去那一瞬看不出「换到哪儿了」
 *   - 滑动指示器有个位移过程，眼睛能跟上，切换后也知道当前在哪一格
 *
 * 指示器宽度跟着目标格的实际宽度走（「只看楼主」比「全部」宽三个字），
 * 所以两格不等宽 —— 用 weight 强行等分会让「全部」显得空。
 */
@Composable
private fun CommentFilterToggle(
    filterLzOnly: Boolean,
    onFilterChange: (Boolean) -> Unit
) {
    // 两格各自的宽度，量出来给指示器用
    val allWidth = remember { mutableStateOf(0.dp) }
    val lzWidth = remember { mutableStateOf(0.dp) }
    val density = LocalDensity.current

    // 两格都量到宽度之前不画指示器。
    // 只判断宽度 > 0 不够：切换目标那格如果还没量到（宽度 0），
    // 指示器会整个消失一帧，比不显示更难看。
    val measured = allWidth.value > 0.dp && lzWidth.value > 0.dp

    // 用一个进度值驱动全部动画，而不是宽度和位移各跑一个动画。
    //
    // 之前两个 spring 各自插值，会错位：spring 的时长取决于「要走多远」，
    // 宽度只走 allWidth→lzWidth 那一小段，位移要走整整一个 allWidth，
    // 两条曲线速度不同 —— 中途宽度已经到位、位移才走了一部分，
    // 指示器就半个身子卡在格子外面。
    //
    // 现在 progress 从 0 到 1，宽度和位移都从它算出来，
    // 任何一帧都严格对应同一个位置，物理上不可能错开。
    val progress by animateFloatAsState(
        targetValue = if (filterLzOnly) 1f else 0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "commentFilterProgress"
    )

    // 宽度在「全部格宽」和「只看楼主格宽」之间插值
    val indicatorWidth = lerp(allWidth.value, lzWidth.value, progress)
    // 位移从 0 走到「全部格宽」—— 那正好是第二格的起点
    val indicatorOffset = allWidth.value * progress

    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Box(
            modifier = Modifier
                .height(28.dp)
                .padding(2.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            // 滑动指示器。画在文字**下面**，所以先放它
            if (measured) {
                Box(
                    modifier = Modifier
                        .offset(x = indicatorOffset)
                        .width(indicatorWidth)
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surface)
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                CommentFilterChip(
                    text = "全部",
                    selected = !filterLzOnly,
                    onClick = { onFilterChange(false) },
                    // 量自己的宽度交给指示器
                    onWidthMeasured = { allWidth.value = with(density) { it.toDp() } }
                )
                CommentFilterChip(
                    text = "只看楼主",
                    selected = filterLzOnly,
                    onClick = { onFilterChange(true) },
                    onWidthMeasured = { lzWidth.value = with(density) { it.toDp() } }
                )
            }
        }
    }
}

/**
 * 分段控件里的一格。
 *
 * 自己不画背景 —— 背景由外面那块滑动指示器负责。
 * 这里只负责文字颜色和字重的过渡：选中时字变重、颜色变实，
 * 跟指示器滑过来同步发生，切换才完整。
 */
@Composable
private fun CommentFilterChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    onWidthMeasured: (Int) -> Unit = {}
) {
    // 字重和颜色都走动画：直接 if 切换会有一帧突变，看着像闪一下
    val textAlpha by animateFloatAsState(
        targetValue = if (selected) 1f else 0.72f,
        animationSpec = tween(180),
        label = "commentFilterChipAlpha"
    )
    val weight by animateFloatAsState(
        targetValue = if (selected) 600f else 400f,
        animationSpec = tween(180),
        label = "commentFilterChipWeight"
    )

    Box(
        modifier = Modifier
            .clip(CircleShape)
            .clickable(onClick = onClick)
            // 必须放在 padding **之前**，量到的才是这一格的完整宽度。
            //
            // 放在 padding 之后时，量到的是 padding 之内的内容区 ——
            // 只有文字本身那么宽，比实际格子窄了左右各 10dp。
            // 于是指示器宽度比格子小一圈、位移也按小格子算，
            // 表现就是滑块变成一个正圆、还偏在文字左边。
            .onGloballyPositioned { onWidthMeasured(it.size.width) }
            .padding(horizontal = 10.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight(weight.toInt()),
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = textAlpha),
            maxLines = 1
        )
    }
}

/**
 * 评论区空态。
 */
@Composable
private fun CommentEmptyState(lzOnly: Boolean = false) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = if (lzOnly) "楼主还没有评论" else "还没有评论",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = if (lzOnly) "切到「全部」看看其他人的回复" else "来说点什么，占个 1L",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
        )
    }
}

/** 评论区加载更多页脚。 */
@Composable
private fun CommentLoadMoreFooter(isLoading: Boolean) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 16.dp),
        contentAlignment = Alignment.Center
    ) {
        if (isLoading) {
            CircularProgressIndicator(
                modifier = Modifier.size(24.dp),
                strokeWidth = 2.dp
            )
        } else {
            Text(
                text = "继续上滑加载更多",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}


/**
 * 打赏对话框
 */
@Composable
fun RewardDialog(
    onDismiss: () -> Unit,
    onReward: (Double) -> Unit,
    modifier: Modifier = Modifier
) {
    var rewardAmount by remember { mutableStateOf("") }
    val predefinedAmounts = listOf(0.1, 0.5, 1.0, 2.0, 5.0, 10.0)
    
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "打赏文章",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    text = "感谢作者的精彩内容，给予一些支持吧！",
                    style = MaterialTheme.typography.bodyMedium
                )
                
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    predefinedAmounts.take(3).forEach { amount ->
                        FilterChip(
                            onClick = { rewardAmount = amount.toString() },
                            label = { Text("${amount}币") },
                            selected = rewardAmount == amount.toString(),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    predefinedAmounts.drop(3).forEach { amount ->
                        FilterChip(
                            onClick = { rewardAmount = amount.toString() },
                            label = { Text("${amount}币") },
                            selected = rewardAmount == amount.toString(),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                
                OutlinedTextField(
                    value = rewardAmount,
                    onValueChange = { 
                        if (it.isEmpty() || it.matches(Regex("^\\d*\\.?\\d*$"))) {
                            rewardAmount = it
                        }
                    },
                    label = { Text("自定义金额") },
                    placeholder = { Text("输入打赏金额") },
                    suffix = { Text("币") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val amount = rewardAmount.toDoubleOrNull()
                    if (amount != null && amount > 0) {
                        onReward(amount)
                    }
                },
                enabled = rewardAmount.toDoubleOrNull()?.let { it > 0 } == true
            ) {
                Text("确认打赏")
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
 * 分享对话框
 */
@Composable
fun ShareDialog(
    postId: Int,
    onDismiss: () -> Unit,
    onShareToFriend: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val webLink = "www.yhchat.com/c/p/$postId"
    val deepLink = "yunhu://post-detail?id=$postId"
    
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "分享文章",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    text = "选择分享方式：",
                    style = MaterialTheme.typography.bodyMedium
                )
                
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp)
                    ) {
                        Text(
                            text = "网页链接",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Medium
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = webLink,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Button(
                            onClick = {
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                val clip = ClipData.newPlainText("文章链接", webLink)
                                clipboard.setPrimaryClip(clip)
                                Toast.makeText(context, "网页链接已复制", Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                imageVector = Icons.Default.ContentCopy,
                                contentDescription = "复制",
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("复制链接")
                        }
                    }
                }
                
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp)
                    ) {
                        Text(
                            text = "应用内链接",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Medium
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = deepLink,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Button(
                            onClick = {
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                val clip = ClipData.newPlainText("文章链接", deepLink)
                                clipboard.setPrimaryClip(clip)
                                Toast.makeText(context, "应用内链接已复制", Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                imageVector = Icons.Default.ContentCopy,
                                contentDescription = "复制",
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("复制链接")
                        }
                    }
                }
                
                Card(
                    modifier = Modifier.fillMaxWidth().clickable {
                        onDismiss()
                        onShareToFriend()
                    },
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Send,
                            contentDescription = "分享给好友",
                            modifier = Modifier.size(24.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = "分享给好友",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("关闭")
            }
        }
    )
}

/* -------------------------------------------------------------------------- */
/*  详情页顶栏                                                                */
/* -------------------------------------------------------------------------- */

/** 顶栏里按钮/胶囊的高度。 */
private val DetailChromeHeight = 40.dp

/**
 * 文章详情的顶栏，机制跟分区页一致：**玻璃底 + 随滚动收起**。
 *
 * 三块内容：圆形返回、分区名胶囊（点它进分区）、更多菜单。
 * 「只看楼主」已经移到评论区 —— 它筛的是评论，放在顶栏离内容太远。
 *
 * 背景是一层从上往下淡出到透明的玻璃，正文穿过去是柔的，
 * 不会再被一条实心通栏压出一刀切的灰带。
 *
 * @param hiddenFraction 0 显示、1 收起，由滚动驱动
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PostDetailTopBar(
    boardName: String,
    boardAvatar: String?,
    hiddenFraction: () -> Float,
    onBackClick: () -> Unit,
    onBoardClick: () -> Unit,
    menuExpanded: Boolean,
    onMenuClick: () -> Unit,
    onMenuDismiss: () -> Unit,
    menuContent: @Composable ColumnScope.() -> Unit,
    modifier: Modifier = Modifier
) {
    val statusBar = WindowInsets.statusBars
    val page = LocalPageScroll.current

    // 内容滚到顶栏下面多少，0 表示还没钻进来、1 表示完全钻进来了。
    // 跟 Oolong 的 topBarGlass 一致：除以 TopBarEdgeReveal（32dp）而不是整行高，
    // 这样栏在内容刚贴上来时就立刻有底，不会出现「内容透出来但栏还是空的」。
    val revealPx = with(LocalDensity.current) { TopBarEdgeReveal.toPx() }
    val barGlassShown: () -> Float = {
        val scrolled = page?.scrolled
        if (scrolled == null) 1f
        else (scrolled / revealPx).coerceIn(0f, 1f)
    }

    Layout(
        modifier = modifier.fillMaxWidth(),
        content = {
            Box(
                modifier = Modifier
                    .layoutId(DetailBarLayer.Background)
                    // 玻璃的显现程度由「内容滚走了多少」驱动，不是由收起进度。
                    //
                    // Oolong 的 topBarGlass 就是这么做：
                    //   shown = (scrolled / TopBarEdgeReveal).coerceIn(0, 1)
                    //   if (shown == 0f) return this        // 页面在顶部时整层不画
                    // 页面还在顶部、内容没钻到栏下时，栏那块本该就是页面自己的底色，
                    // 画一层雾上去就会像拍了一块灰板 —— 这正是之前的样子。
                    .detailGlassBackground(shown = { barGlassShown() })
            )
            Column(
                modifier = Modifier
                    .layoutId(DetailBarLayer.Foreground)
                    .windowInsetsPadding(statusBar)
                    .onGloballyPositioned { coords ->
                        if (page != null) {
                            val row = page.boundsOf(coords)
                            page.barRowTop = row.top
                            page.barRowBottom = row.bottom
                        }
                    }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(DetailBarRowHeight)
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DetailNavButton(onClick = onBackClick) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "返回",
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    // 分区名胶囊
                    Surface(
                        onClick = onBoardClick,
                        modifier = Modifier.weight(1f),
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.86f),
                        shadowElevation = 2.dp
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(DetailChromeHeight)
                                .padding(start = 6.dp, end = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AsyncImage(
                                model = ImageUtils.createBoardImageRequest(
                                    context = LocalContext.current,
                                    url = boardAvatar.orEmpty()
                                ),
                                contentDescription = boardName,
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape),
                                contentScale = ContentScale.Crop
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = boardName,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    // 更多菜单
                    DetailNavButton(onClick = onMenuClick) {
                        Icon(
                            imageVector = Icons.Default.MoreVert,
                            contentDescription = "更多操作",
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(20.dp)
                        )
                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = onMenuDismiss,
                            content = menuContent
                        )
                    }
                }
            }
        }
    ) { measurables, constraints ->
        val loose = constraints.copy(minHeight = 0)
        val foreground = measurables.first { it.layoutId == DetailBarLayer.Foreground }.measure(loose)
        val statusTop = statusBar.getTop(this)
        val hidden = ((foreground.height - statusTop) * hiddenFraction()).roundToInt()
        // 玻璃的高度**随收起一起收缩**，不是固定值再平移。
        //
        // 这是 Oolong GlassTopBar 的做法：
        //   measure(Constraints.fixed(width, height - hidden + extend))
        // 收起多少，玻璃就短多少，最后只剩状态栏那一块 —— 天然不会有悬空块。
        // 之前写死 foreground.height + extend 再 place(0, 0)，那多出来的部分
        // 就变成收起后残留的不透明底。
        val extend = DetailBarEdgeExtend.roundToPx()
        val background = measurables.first { it.layoutId == DetailBarLayer.Background }
            .measure(
                Constraints.fixed(
                    foreground.width,
                    (foreground.height - hidden + extend).coerceAtLeast(0)
                )
            )

        layout(foreground.width, foreground.height) {
            // 这里必须返回恒定高度，靠浮层结构解决残留（见 PostDetailScreen 的 Box）。
            // 曾经试过让返回高度随收起收缩，但 Scaffold 会每帧重新算 paddingValues，
            // 内容跟着抖，不能这么做。
            background.place(0, 0)
            if (hiddenFraction() < 1f) {
                foreground.placeWithLayer(0, -hidden) { alpha = 1f - hiddenFraction() }
            }
        }
    }
}

/** 详情页顶栏的两层。 */
private enum class DetailBarLayer { Background, Foreground }

/** 详情页顶栏行高 —— 跟分区页保持一致，收起距离才对得上。 */
private val DetailBarRowHeight = 56.dp

/** 玻璃往下伸出顶栏多少，让雾在硬边之前就开始。 */
private val DetailBarEdgeExtend = 12.dp

/**
 * 内容滚多少像素，顶栏玻璃完全显出来。
 *
 * 取 32dp 而不是整行高 56dp：内容刚贴到栏下时就该有底，等滚满一整行
 * 才显出来会让「内容已经在栏下面」和「栏还是空的」同时出现。
 * 这个值跟 Oolong 的 `TopBarEdgeReveal` 一致。
 */
private val TopBarEdgeReveal = 32.dp

/**
 * 详情页顶栏的玻璃底：从上往下淡出到透明。
 *
 * 曲线照 Oolong `Glass.kt` 的 `scrollEdgeTint`：
 *   - 32 个色阶节点，不是几个手写断点。节点少时相邻两段之间是线性跳变，
 *     屏幕上能看出色带的边 —— 那就是"雾一块、清一块"的来源。
 *   - alpha 走 smootherstep `x³(6x²−15x+10)`，两端导数为 0，
 *     起步和收尾都不留棱，比线性渐变和普通的 smoothstep 都更平。
 *   - 峰值取 0.5（Oolong 的 TopBarTint），不是 0.9。顶栏只是压住文字，
 *     不需要把内容整个盖掉；0.9 在深色主题下就是一块明显的灰板。
 */
@Composable
private fun Modifier.detailGlassBackground(shown: () -> Float): Modifier {
    val base = MaterialTheme.colorScheme.surface
    return this.drawWithContent {
        val s = shown()
        // 页面在顶部时整层不画。跟 Oolong 的 `if (clear) return measured` 一个意思：
        // 内容还没钻到栏下，栏那块就该是页面自己的底色，画一层雾上去就是块灰板。
        if (s <= 0f) return@drawWithContent
        drawContent()
        drawRect(brush = scrollEdgeTintBrush(base, TopBarTintAlpha * s))
    }
}

/**
 * 顶栏玻璃的色阶：顶部 alpha 最浓，往下 smootherstep 淡到 0。
 *
 * 32 段是从 Oolong 的 `TopBarTintStops` 来的。段数越多，每段之间 alpha 差越小，
 * 肉眼看到的就越是一条连续的雾，而不是一层层色带。
 */
private fun scrollEdgeTintBrush(color: Color, alpha: Float): Brush =
    Brush.verticalGradient(
        *Array(TopBarTintStops + 1) { i ->
            val t = i / TopBarTintStops.toFloat()
            // smootherstep：6t⁵ − 15t⁴ + 10t³，两端一阶、二阶导数都为 0
            val gone = t * t * t * (t * (t * 6f - 15f) + 10f)
            t to color.copy(alpha = alpha * (1f - gone))
        }
    )

/** 玻璃在顶部那一端的 alpha。Oolong 的 TopBarTint 是 0.5。 */
private const val TopBarTintAlpha = 0.5f

/** 渐变用的色阶段数。段数少会让渐变出阶梯。 */
private const val TopBarTintStops = 32

/** 详情页顶栏上的圆形按钮。 */
@Composable
private fun DetailNavButton(
    onClick: () -> Unit,
    content: @Composable () -> Unit
) {
    Surface(
        onClick = onClick,
        modifier = Modifier.size(DetailChromeHeight),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.86f),
        shadowElevation = 2.dp
    ) {
        Box(contentAlignment = Alignment.Center) { content() }
    }
}

/**
 * 文章详情界面
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PostDetailScreen(
    postId: Int,
    postTitle: String,
    viewModel: PostDetailViewModel,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
    embeddedInSplitPane: Boolean = false
) {
    // 获取状态
    val postDetailState by viewModel.postDetailState.collectAsState()
    val commentListState by viewModel.commentListState.collectAsState()
    val commentReplyStates by viewModel.commentReplyStates.collectAsState()
    val followingBoardListState by viewModel.followingBoardListState.collectAsState()
    val communityReportState by viewModel.communityReportState.collectAsState()
    
    // 评论输入状态
    var isSearchExpanded by remember { mutableStateOf(false) }
    var searchText by remember { mutableStateOf("") }
    var renderAsHtml by rememberSaveable(postId) { mutableStateOf(false) }
    val articleSearch = remember(postId, renderAsHtml, searchText.trim()) { RenderedTextSearchState(searchText.trim()) }
    var searchNavigationJob by remember { mutableStateOf<Job?>(null) }
    // 评论输入面板是否弹起。底部「评论」按钮和评论区的回复图标都走这个开关
    var showCommentComposer by remember { mutableStateOf(false) }
    var replyTarget by remember(postId) { mutableStateOf<ReplyTarget?>(null) }
    // 发送中状态来自 ViewModel，UI 只读。发送期间面板不关、按钮转圈
    val commentSending by viewModel.commentSending.collectAsState()

    // 「只看楼主」：筛的是本篇评论，楼主 = 这篇文章的作者（post.senderId），不是分区创建者
    var filterLzOnly by rememberSaveable { mutableStateOf(false) }
    // 详情页主列表，点底部「评论」按钮时滚到评论标题那一项
    val listState = rememberLazyListState()
    val commentPaneState = rememberLazyListState()
    val layoutDensity = androidx.compose.ui.platform.LocalDensity.current
    var detailWidthPx by remember { mutableStateOf(0) }
    val disableLargeScreen by com.yhchat.canary.ui.components.rememberBooleanPreference(
        "layout_settings", "force_disable_large_screen_mode", false
    )
    // MainActivity 已判断为大屏；嵌入详情无需再次满足整页的 720dp 门槛。
    val canShowSideBySideComments = !disableLargeScreen &&
        (embeddedInSplitPane || with(layoutDensity) { detailWidthPx.toDp() } >= 720.dp)
    var showCommentsSidebar by rememberSaveable(postId, embeddedInSplitPane) {
        mutableStateOf(!embeddedInSplitPane)
    }
    val sideBySideComments = canShowSideBySideComments &&
        (!embeddedInSplitPane || showCommentsSidebar)
    val showCommentsInline = !canShowSideBySideComments
    val embeddedCommentsVisible = embeddedInSplitPane && sideBySideComments
    var commentDraft by rememberSaveable(postId) { mutableStateOf("") }
    val commentInputFocusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val coroutineScope = rememberCoroutineScope()
    val navigateSearch: (Boolean) -> Unit = { forward ->
        searchNavigationJob?.cancel()
        searchNavigationJob = coroutineScope.launch {
            focusManager.clearFocus()
            if (listState.layoutInfo.visibleItemsInfo.none { it.index == 0 }) {
                listState.scrollToItem(0)
                withFrameNanos { }
                withFrameNanos { }
            }
            articleSearch.move(forward)
        }
    }
    LaunchedEffect(articleSearch, isSearchExpanded) {
        searchNavigationJob?.cancel()
        if (isSearchExpanded && listState.layoutInfo.totalItemsCount > 0) {
            // Searching from the comments also restores the article's layout targets.
            listState.scrollToItem(0)
        }
    }
    val closeCommentsSidebar: () -> Unit = {
        focusManager.clearFocus()
        showCommentsSidebar = false
    }
    val formatReplyContent: (String) -> String = { raw ->
        val target = replyTarget
        val mentionId = target?.mentionUserId
        val mentionNickname = target?.mentionNickname
        val body = raw.trim()
        if (!mentionId.isNullOrBlank() && !mentionNickname.isNullOrBlank()) {
            "回复 @[$mentionId:$mentionNickname]：$body"
        } else {
            body
        }
    }
    val embeddedCommentPaneWidth = with(layoutDensity) { detailWidthPx.toDp() }
        .times(0.5f).coerceIn(280.dp, 400.dp)

    BackHandler(enabled = embeddedCommentsVisible) {
        if (!commentSending) closeCommentsSidebar()
    }

    LaunchedEffect(embeddedCommentsVisible, postDetailState.post != null) {
        if (embeddedCommentsVisible && postDetailState.post != null) {
            commentInputFocusRequester.requestFocus()
        }
    }

    // 整页滚动状态：顶栏和内容共享，顶栏靠它算收起进度
    val pageScroll = rememberPageScrollState()

    // 状态栏高度。顶栏是浮层之后，列表要自己让开它，所以这里先量出来。
    val statusBarTop = WindowInsets.statusBars
        .asPaddingValues()
        .calculateTopPadding()

    // 顶栏收起进度：内容往上滑它走向 1，往回滑一点立刻回来。
    // 不设 enabled —— 详情页第一屏就是正文，往上滑就该收，没有「头部还没走」这回事。
    val detailAway = rememberScrollProgress(
        away = DetailBarRowHeight,
        page = pageScroll
    )
    
    // 打赏对话框状态
    var showRewardDialog by remember { mutableStateOf(false) }
    
    // 分享对话框状态
    var showShareDialog by remember { mutableStateOf(false) }
    var showMoveBoardDialog by remember { mutableStateOf(false) }
    var pendingMoveBoard by remember { mutableStateOf<CommunityBoard?>(null) }
    var topMenuExpanded by remember { mutableStateOf(false) }
    
    // Token状态
    var currentToken by remember(postId) { mutableStateOf("") }
    var retryCount by remember(postId) { mutableIntStateOf(0) }
    var reportTarget by remember { mutableStateOf<CommunityReportTarget?>(null) }
    var pendingDeleteComment by remember { mutableStateOf<CommunityComment?>(null) }
    
    // 删除确认对话框状态
    var showDeleteDialog by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current

    // 复制原文：标题 + 空行 + 正文。
    //
    // 带上标题是因为复制出去多半是要贴到别处（聊天、笔记），
    // 只有正文会丢掉「这是哪篇文章」这个信息。
    // 正文原样复制，不做 markdown 转纯文本 —— 那样会把 **粗体**、
    // 列表符号这些结构一起抹掉，粘到支持 markdown 的地方就废了。
    val copyPostText: () -> Unit = {
        val post = postDetailState.post
        if (post == null) {
            Toast.makeText(context, "文章还没加载完", Toast.LENGTH_SHORT).show()
        } else {
            val text = buildString {
                if (post.title.isNotBlank()) {
                    append(post.title.trim())
                    append("\n\n")
                }
                append(post.content.trim())
            }
            if (text.isBlank()) {
                Toast.makeText(context, "没有可复制的内容", Toast.LENGTH_SHORT).show()
            } else {
                clipboardManager.setText(AnnotatedString(text))
                Toast.makeText(context, "已复制原文", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val canManagePost = postDetailState.post != null &&
            (postDetailState.post?.senderId == postDetailState.currentUserId || postDetailState.isAdmin == 1)

    LaunchedEffect(showMoveBoardDialog) {
        if (showMoveBoardDialog) {
            viewModel.loadFollowingBoardsWithToken()
        }
    }
    
    val postEditorLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK) viewModel.refreshPostAfterEdit(postId)
    }

    // 加载数据
    LaunchedEffect(postId, retryCount) {
        if (postId > 0) {
            currentToken = viewModel.loadPostDetailWithToken(postId)
        }
    }
    
    val actionError = postDetailState.error.takeIf { postDetailState.post != null }
    LaunchedEffect(actionError) {
        // 已有正文时，刷新/操作失败只提示，不让提示卡挤动正文；初次加载失败则保留在页面。
        if (actionError != null) {
            Toast.makeText(context, actionError, Toast.LENGTH_SHORT).show()
            viewModel.clearError()
        }
    }

    LaunchedEffect(communityReportState.success, communityReportState.error) {
        if (communityReportState.success) {
            Toast.makeText(context, "举报成功", Toast.LENGTH_SHORT).show()
            reportTarget = null
            viewModel.clearCommunityReportState()
        }
        communityReportState.error?.let { error ->
            Toast.makeText(context, error, Toast.LENGTH_SHORT).show()
            viewModel.clearCommunityReportState()
        }
    }
    
    
    // 顶栏已改成三件式悬浮块，没有可折叠的 TopAppBar，也就不需要 scrollBehavior：
    // 留着一个没绑定控件的 nestedScroll 反而会吞掉列表的滑动事件。

    // 「只看楼主」：只留楼主（这篇的作者）本人的评论。
    // 楼层号按原始顺序算，过滤后不重新编号，看起来仍是 1L、5L、17L 这样跳着走。
    val visibleComments = remember(commentListState.comments, filterLzOnly, postDetailState.post?.senderId) {
        val all = commentListState.comments
        val lzId = postDetailState.post?.senderId
        if (!filterLzOnly || lzId.isNullOrEmpty()) all
        else all.filter { it.senderId == lzId }
    }

    // LazyColumn 渲染用的 key。直接基于 visibleComments 算，
    // 不依赖 commentListState.comments 的下标 —— 「只看楼主」过滤后
    // 列表变了、下标全变，用原始下标去查 key 会错位。
    //
    // 正常情况下 key 就是 "comment_<id>"（跟以前完全一样，动画不受影响）。
    // 只有同一批数据里出现重复 id 时才给后来那几条加 #n 后缀 ——
    // 那就是本次崩溃（"Key already used"）的来源：后端分页按页切片，
    // 有人发评论时前后页会错位，同一个 id 出现在两页里，拼起来就重复。
    //
    // 返回的是跟 visibleComments 等长的列表，直接按位置取 —— 不用
    // id 查表，这样重复 id 也能各自拿到不同的 key。
    val commentKeys = remember(visibleComments) {
        val occurrence = HashMap<Int, Int>()
        val keys = ArrayList<String>(visibleComments.size)
        visibleComments.forEach { comment ->
            // getOrElse 的第二个参数是 () -> Int（取默认值的 lambda），不是值本身
            val times = occurrence.getOrElse(comment.id) { 0 }
            occurrence[comment.id] = times + 1
            keys += if (times == 0) "comment_${comment.id}" else "comment_${comment.id}#$times"
        }
        keys
    }

    // 接口最新在前：总数为 N 时依次显示 NL、(N-1)L；过滤后不重新编号。
    val floorIndexOf = remember(commentListState.comments, commentListState.total) {
        val total = commentListState.total.coerceAtLeast(commentListState.comments.size)
        commentListState.comments.mapIndexed { index, comment -> comment.id to (total - index) }.toMap()
    }

    // LocalPageScroll 必须 provide 出去，否则 Modifier.pageScroll /
    // matchedGeometryAnchor / boundsOf 全是空操作，收起进度恒为 0，顶栏永远不动。
    // nestedScroll 把 pageScroll.scrollWatcher 挂上，onPostScroll 才会被调用。
    CompositionLocalProvider(LocalPageScroll provides pageScroll) {
        val drawPostDetailTopBar: @Composable (Modifier) -> Unit = { topBarModifier ->
            PostDetailTopBar(
                boardName = postDetailState.board?.name
                    ?: postDetailState.post?.group?.name
                    ?: "文章详情",
                boardAvatar = postDetailState.board?.avatar
                    ?: postDetailState.post?.group?.avatarUrl,
                hiddenFraction = { detailAway.value },
                onBackClick = onBackClick,
                onBoardClick = {
                    postDetailState.board?.let { board ->
                        val intent = Intent(context, BoardDetailActivity::class.java).apply {
                            putExtra("board_id", board.id)
                            putExtra("board_name", board.name)
                            putExtra("token", currentToken)
                        }
                        context.startActivity(intent)
                    }
                },
                menuExpanded = topMenuExpanded,
                onMenuClick = { topMenuExpanded = true },
                onMenuDismiss = { topMenuExpanded = false },
                menuContent = {
                    DropdownMenuItem(
                        text = { Text("使用 HTML 渲染") },
                        leadingIcon = { Icon(Icons.Default.Code, contentDescription = null) },
                        trailingIcon = {
                            if (renderAsHtml) Icon(Icons.Default.Check, contentDescription = "已开启")
                        },
                        enabled = postDetailState.post != null,
                        onClick = {
                            topMenuExpanded = false
                            searchNavigationJob?.cancel()
                            renderAsHtml = !renderAsHtml
                            listState.requestScrollToItem(0)
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("复制原文") },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.ContentCopy,
                                contentDescription = null
                            )
                        },
                        onClick = {
                            topMenuExpanded = false
                            copyPostText()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("分享") },
                        onClick = {
                            topMenuExpanded = false
                            showShareDialog = true
                        }
                    )
                    if (canManagePost) {
                        DropdownMenuItem(
                            text = { Text("修改") },
                            onClick = {
                                topMenuExpanded = false
                                postDetailState.post?.let { post ->
                                    val intent = Intent(context, CreatePostActivity::class.java).apply {
                                        putExtra("post_id", post.id)
                                        putExtra("token", currentToken)
                                        putExtra("original_title", post.title)
                                        putExtra("original_content", post.content)
                                        putExtra("content_type", post.contentType)
                                        putExtra("board_id", post.baId)
                                        putExtra("board_name", postDetailState.board?.name ?: "")
                                    }
                                    postEditorLauncher.launch(intent)
                                }
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("移动文章") },
                            onClick = {
                                topMenuExpanded = false
                                showMoveBoardDialog = true
                            }
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    if ((postDetailState.post?.isSticky ?: 0) == 1) {
                                        "取消置顶"
                                    } else {
                                        "置顶文章"
                                    }
                                )
                            },
                            onClick = {
                                topMenuExpanded = false
                                val post = postDetailState.post ?: return@DropdownMenuItem
                                val sticky = post.isSticky != 1
                                viewModel.togglePostStickyWithToken(
                                    postId = post.id,
                                    sticky = sticky,
                                    onSuccess = {
                                        Toast.makeText(
                                            context,
                                            if (sticky) "置顶成功" else "已取消置顶",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    },
                                    onError = { msg ->
                                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                    }
                                )
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("删除文章", color = MaterialTheme.colorScheme.error) },
                            onClick = {
                                topMenuExpanded = false
                                showDeleteDialog = true
                            }
                        )
                    }
                    // 举报：原来挂在作者行右边，改成 Oolong 版式后作者行只留名字和时间，
                    // 举报挪到 ⋮ 菜单里 —— 它本来就是低频操作，不该占正文的视觉位置
                    DropdownMenuItem(
                        text = { Text("举报文章") },
                        onClick = {
                            topMenuExpanded = false
                            postDetailState.post?.let { p ->
                                reportTarget = CommunityReportTarget(
                                    typ = 1,
                                    targetId = p.id,
                                    title = "举报文章"
                                )
                            }
                        }
                    )
                },
                modifier = topBarModifier
            )
        }

        // 顶栏保留浮层：窄屏叠在整页上，宽屏叠在文章栏内。
        //
        // 之前在 Scaffold.topBar 里：Scaffold 会按顶栏的测量高度给内容让位，
        // 而这个高度是固定的（状态栏 + 56dp）。顶栏收起、玻璃也收缩之后，
        // 那 56dp 的位置仍然被 Scaffold 占着，填的是 containerColor ——
        // 这就是「收起之后还有一块不透明背景」的真正来源。
        // 玻璃层怎么改都治不了它，因为问题不在玻璃，在让位。
        //
        // 放进 Box 之后顶栏不再参与内容让位，正文自己用 contentPadding
        // 在开始处让开顶栏，滚动时从它下面穿过去。
        Box(modifier = modifier.fillMaxSize()) {
        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .then(if (embeddedCommentsVisible) Modifier.imePadding() else Modifier)
                .nestedScroll(pageScroll.scrollWatcher),
            containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            // 统一底部操作栏
            postDetailState.post?.let { post ->
                PostBottomActionBarDuo3(
                    post = post,
                    onLikeClick = {
                        viewModel.likePostWithToken(postId)
                    },
                    onCollectClick = {
                        viewModel.collectPostWithToken(postId)
                    },
                    onRewardClick = {
                        showRewardDialog = true
                    },
                    onCommentInputToggle = {
                        if (canShowSideBySideComments) {
                            showCommentsSidebar = true
                            coroutineScope.launch { commentPaneState.animateScrollToItem(0) }
                        } else if (showCommentsInline) {
                            coroutineScope.launch { listState.animateScrollToItem(1) }
                        }
                    },
                    // 嵌入详情首次展开评论侧栏，此后复用同一个按钮发送侧栏草稿。
                    onCommentCompose = {
                        if (embeddedInSplitPane && canShowSideBySideComments) {
                            if (!showCommentsSidebar) {
                                replyTarget = null
                                showCommentsSidebar = true
                            } else if (!commentSending && commentDraft.isNotBlank()) {
                                val submittedReplyTarget = replyTarget
                                viewModel.commentPostWithToken(
                                    postId = postId,
                                    content = formatReplyContent(commentDraft),
                                    commentId = submittedReplyTarget?.rootCommentId ?: 0,
                                    onSuccess = {
                                        commentDraft = ""
                                        if (replyTarget == submittedReplyTarget) replyTarget = null
                                        coroutineScope.launch {
                                            commentPaneState.animateScrollToItem(0)
                                        }
                                    }
                                )
                            }
                        } else {
                            replyTarget = null
                            showCommentComposer = true
                        }
                    },
                    commentActionLabel = if (embeddedCommentsVisible) "发送" else "评论",
                    commentActionIsSend = embeddedCommentsVisible,
                    commentActionEnabled = !embeddedCommentsVisible || commentDraft.isNotBlank(),
                    commentActionSending = embeddedCommentsVisible && commentSending,
                    isSearchExpanded = isSearchExpanded,
                    searchText = searchText,
                    searchResultCount = articleSearch.resultCount,
                    currentSearchResult = articleSearch.currentResult,
                    onPreviousSearchResult = { navigateSearch(false) },
                    onNextSearchResult = { navigateSearch(true) },
                    onSearchTextChange = { searchText = it },
                    onSearchToggle = {
                        if (isSearchExpanded) {
                            searchText = ""
                        }
                        isSearchExpanded = !isSearchExpanded
                    }
                )
            }
        },
        // 顶栏：玻璃底 + 随滚动收起，跟分区页同一套机制。
        // 「只看楼主」已移到评论区（它筛的是评论，放顶栏离内容太远）。
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { detailWidthPx = it.width }
                // 顶栏已经移出 Scaffold，paddingValues 只剩 bottomBar 的部分。
                // 顶部由 LazyColumn 自己的 contentPadding 让开（见下面列表那段），
                // 这样内容能从收起的顶栏下面直接穿过去。
                .padding(
                    start = paddingValues.calculateStartPadding(LocalLayoutDirection.current),
                    end = paddingValues.calculateEndPadding(LocalLayoutDirection.current)
                )
        ) {
            
            if (postDetailState.post == null) {
                val error = if (postId <= 0) "无效的文章 ID" else postDetailState.error
                Box(
                    modifier = Modifier.fillMaxSize()
                        .padding(top = statusBarTop + DetailBarRowHeight)
                        .navigationBarsPadding()
                        .padding(horizontal = 24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (error == null) {
                        CircularProgressIndicator()
                    } else {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(error, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (postId > 0) {
                                Button(onClick = { retryCount++ }) { Text("重试") }
                            }
                        }
                    }
                }
            } else {
                postDetailState.post?.let { post ->
                    val articleItems: androidx.compose.foundation.lazy.LazyListScope.() -> Unit = {
                            // 文章内容
                            item {
                                CompositionLocalProvider(LocalRenderedTextSearch provides articleSearch.takeIf { it.query.isNotBlank() }) {
                                PostContentCard(
                                    post = post,
                                    board = postDetailState.board,
                                    token = currentToken,
                                    onLikeClick = {
                                        viewModel.likePostWithToken(postId)
                                    },
                                    onCollectClick = {
                                        viewModel.collectPostWithToken(postId)
                                    },
                                    onRewardClick = {
                                        showRewardDialog = true
                                    },
                                    onReportClick = {
                                        reportTarget = CommunityReportTarget(
                                            typ = 1,
                                            targetId = post.id,
                                            title = "举报文章"
                                        )
                                    },
                                    searchQuery = searchText,
                                    renderAsHtml = renderAsHtml
                                )
                                }
                            }

                    }
                    val commentItems: androidx.compose.foundation.lazy.LazyListScope.() -> Unit = {
                            // ===== 评论区：直接接在文章下方 =====
                            // 「只看楼主」时只留楼主本人的评论。楼主就是这篇的作者，
                            // 楼层按总评论数减去原始下标计算，过滤后保留原楼层。
                            if (showCommentsInline) {
                                item(key = "comment_header") {
                                    CommentSectionHeader(
                                        total = if (commentListState.total > 0) {
                                            commentListState.total
                                        } else {
                                            commentListState.comments.size
                                        },
                                        visibleCount = visibleComments.size,
                                        filterLzOnly = filterLzOnly,
                                        onFilterChange = { filterLzOnly = it },
                                        // 这里以前没传，onCopyPost 的默认值是空 lambda，
                                        // 所以标题栏那个「复制原文」点了没有任何反应
                                        onCopyPost = copyPostText
                                    )
                                }
                            }

                            // 嵌入详情的输入框固定在评论侧栏底部，其余布局沿用评论弹窗。

                            if (visibleComments.isEmpty() && !commentListState.isLoading) {
                                item(key = "comment_empty") {
                                    CommentEmptyState(
                                        lzOnly = filterLzOnly,
                                    )
                                }
                            }

                            itemsIndexed(
                                items = visibleComments,
                                // 用预先算好的 key（冲突时带 #n 后缀），
                                // 保证同一次渲染内唯一
                                key = { index, comment ->
                                    // getOrElse 是兜底：commentKeys 与 visibleComments
                                    // 同源同长，正常不会越界；万一出现不一致，
                                    // 宁可退回 id 也不让列表崩掉
                                    commentKeys.getOrElse(index) { "comment_${comment.id}" }
                                }
                            ) { index, comment ->
                                CommentItem(
                                    comment = comment,
                                    // 使用全部评论中的楼层，不能按过滤后的下标编号。
                                    floor = floorIndexOf.getValue(comment.id),
                                    // 第一层的竖线从头像中心开始，后面的层从顶部接上
                                    startsRule = index == 0,
                                    isLz = comment.senderId == post.senderId,
                                    canDelete = comment.senderId == postDetailState.currentUserId ||
                                        postDetailState.isAdmin == 1 ||
                                        commentListState.isAdmin == 1,
                                    // 「只看楼主」切换时剩下的条目会重新排位，
                                    // animateItem 让它们滑到新位置而不是瞬移；
                                    // 被筛掉的淡出、新出现的淡入
                                    modifier = Modifier.animateItem(),
                                    onLikeClick = { commentId ->
                                        viewModel.likeCommentWithToken(postId, commentId)
                                    },
                                    onLoadReplies = { rootCommentId ->
                                        viewModel.loadCommentRepliesWithToken(postId, rootCommentId)
                                    },
                                    repliesOverride = commentReplyStates[comment.id]
                                        ?.takeIf { it.currentPage > 0 }
                                        ?.replies ?: comment.replies,
                                    replyLoading = commentReplyStates[comment.id]?.isLoading == true,
                                    replyHasMore = commentReplyStates[comment.id]?.hasMore == true,
                                    replyError = commentReplyStates[comment.id]?.error,
                                    onLoadMoreReplies = { rootCommentId ->
                                        viewModel.loadCommentRepliesWithToken(postId, rootCommentId, loadMore = true)
                                    },
                                    // 回复图标沿用评论输入入口；嵌入式分栏使用侧栏草稿，其余布局弹出输入面板。
                                    onReplyClick = { targetComment ->
                                        if (!commentSending) {
                                            replyTarget = ReplyTarget(
                                                rootCommentId = comment.id,
                                                name = targetComment.senderNickname,
                                                mentionUserId = targetComment.senderId.takeIf { targetComment.id != comment.id },
                                                mentionNickname = targetComment.senderNickname.takeIf { targetComment.id != comment.id }
                                            )
                                            if (embeddedCommentsVisible) {
                                                commentInputFocusRequester.requestFocus()
                                            } else {
                                                showCommentComposer = true
                                            }
                                        }
                                    },
                                    onDeleteClick = { selectedComment ->
                                        pendingDeleteComment = selectedComment
                                    },
                                    onReportClick = { selectedComment ->
                                        reportTarget = CommunityReportTarget(
                                            typ = 2,
                                            targetId = selectedComment.id,
                                            title = "举报评论"
                                        )
                                    }
                                )
                            }

                            if (commentListState.isLoading && commentListState.comments.isEmpty()) {
                                item(key = "comment_loading") {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 24.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(24.dp),
                                            strokeWidth = 2.dp
                                        )
                                    }
                                }
                            }

                            if (commentListState.hasMore) {
                                item(key = "comment_load_more") {
                                    // 评论接口不支持按作者过滤（CommentListRequest 只有 postId/size/page），
                                    // 「只看楼主」是前端过滤：某一页里楼主可能一条都没有，
                                    // 所以这里不依赖可见列表，只要还有下一页就继续拉，
                                    // 否则翻到一页全是别人时列表会显得「卡住不动」。
                                    LaunchedEffect(commentListState.currentPage, filterLzOnly) {
                                        if (!commentListState.isLoading) {
                                            viewModel.loadMoreCommentsWithToken(postId)
                                        }
                                    }
                                    val pending = filterLzOnly && visibleComments.isEmpty()
                                    CommentLoadMoreFooter(
                                        isLoading = commentListState.isLoading || pending
                                    )
                                }
                            }
                    }
                    PullToRefreshBox(
                        isRefreshing = postDetailState.isRefreshing,
                        onRefresh = { viewModel.refreshPostDetailWithToken(postId) },
                        state = rememberPullToRefreshState(),
                        modifier = Modifier.weight(1f)
                    ) {
                        Row(Modifier.fillMaxSize()) {
                            Box(Modifier.weight(1f).fillMaxHeight()) {
                                LazyColumn(
                                    state = listState,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        // 内容上报滚动位置给顶栏
                                        .pageScroll(listState),
                                    // 顶部留出顶栏高度，正文从栏下开始；
                                    // 底部多留出药丸互动条的高度，滚到底时最后一段不会被按钮压住。
                                    //
                                    // **左右不留 padding**：评论区的楼层要自己控制左边距
                                    // （楼栏从 4dp 起、正文跟在楼栏后面），外层再给 16dp
                                    // 就会让评论比正文多缩一截，看着像"整块往右偏移"。
                                    // 正文和评论标题各自加 16dp，各自负责自己的对齐。
                                    contentPadding = PaddingValues(
                                        // 顶栏是浮层，由列表自己让开「状态栏 + 顶栏行高」。
                                        top = statusBarTop + DetailBarRowHeight + 16.dp,
                                        bottom = 140.dp
                                    ),
                                    // 这个间距必须跟 FloorGap 一致：楼层的竖线会往下多画这么多，
                                    // 穿过 item 之间的空隙，线才不会一层一层断开
                                    verticalArrangement = Arrangement.spacedBy(FloorGap)
                                ) {
                                    articleItems()
                                    if (showCommentsInline) commentItems()
                                }
                                if (sideBySideComments) {
                                    // 宽屏顶栏只叠在文章栏内，宽度跟随正文栏测量。
                                    drawPostDetailTopBar(Modifier.align(Alignment.TopStart))
                                }
                            }
                            if (sideBySideComments) {
                                androidx.compose.material3.VerticalDivider(Modifier.fillMaxHeight())
                                Column(
                                    modifier = (if (embeddedInSplitPane) {
                                        Modifier.width(embeddedCommentPaneWidth)
                                    } else {
                                        Modifier.weight(1f)
                                    })
                                        .fillMaxHeight()
                                        .windowInsetsPadding(WindowInsets.statusBars)
                                ) {
                                    CommentSectionHeader(
                                        total = if (commentListState.total > 0) {
                                            commentListState.total
                                        } else {
                                            commentListState.comments.size
                                        },
                                        visibleCount = visibleComments.size,
                                        filterLzOnly = filterLzOnly,
                                        onFilterChange = { filterLzOnly = it },
                                        onCopyPost = copyPostText,
                                        useTopBarHeight = true
                                    )
                                    LazyColumn(
                                        state = commentPaneState,
                                        modifier = Modifier.weight(1f).fillMaxWidth(),
                                        contentPadding = PaddingValues(
                                            top = 16.dp,
                                            bottom = if (embeddedInSplitPane) 16.dp else 140.dp
                                        ),
                                        verticalArrangement = Arrangement.spacedBy(FloorGap),
                                        content = commentItems
                                    )
                                    if (embeddedInSplitPane) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp)
                                                .padding(bottom = paddingValues.calculateBottomPadding() + 12.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = "发表评论",
                                                    style = MaterialTheme.typography.labelLarge,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                TextButton(
                                                    onClick = closeCommentsSidebar,
                                                    enabled = !commentSending
                                                ) {
                                                    Text("收起评论区")
                                                }
                                            }
                                            replyTarget?.let { target ->
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Text(
                                                        text = "回复 ${target.name}",
                                                        style = MaterialTheme.typography.labelMedium,
                                                        color = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier.weight(1f)
                                                    )
                                                    TextButton(
                                                        onClick = { replyTarget = null },
                                                        enabled = !commentSending
                                                    ) {
                                                        Text("取消回复")
                                                    }
                                                }
                                            }
                                            commentListState.error?.let { error ->
                                                Text(
                                                    text = error,
                                                    color = MaterialTheme.colorScheme.error,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    modifier = Modifier.padding(bottom = 8.dp)
                                                )
                                            }
                                            OutlinedTextField(
                                                value = commentDraft,
                                                onValueChange = { commentDraft = it },
                                                enabled = !commentSending,
                                                placeholder = { Text("输入评论后点击底部发送") },
                                                minLines = 2,
                                                maxLines = 4,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .focusRequester(commentInputFocusRequester)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    
                }
            }
            
            // 打赏对话框
            if (showRewardDialog) {
                RewardDialog(
                    onDismiss = { showRewardDialog = false },
                    onReward = { amount ->
                        viewModel.rewardPostWithToken(postId, amount)
                        showRewardDialog = false
                    }
                )
            }

            reportTarget?.let { target ->
                CommunityReportDialog(
                    target = target,
                    isSubmitting = communityReportState.isSubmitting,
                    onDismiss = {
                        if (!communityReportState.isSubmitting) {
                            reportTarget = null
                            viewModel.clearCommunityReportState()
                        }
                    },
                    onSubmit = { reason, content, imageUri ->
                        viewModel.submitCommunityReport(
                            context = context,
                            typ = target.typ,
                            id = target.targetId,
                            content = content,
                            reason = reason,
                            imageUri = imageUri
                        )
                    }
                )
            }
            
            // 评论输入面板。底部「评论」药丸和评论区的回复图标都弹它
            if (showCommentComposer) {
                CommentComposerSheet(
                    replyTo = replyTarget,
                    sending = commentSending,
                    error = commentListState.error,
                    onDismiss = {
                        showCommentComposer = false
                        if (!commentSending) replyTarget = null
                    },
                    onSend = { content ->
                        val submittedReplyTarget = replyTarget
                        viewModel.commentPostWithToken(
                            postId = postId,
                            content = formatReplyContent(content),
                            commentId = submittedReplyTarget?.rootCommentId ?: 0,
                            onSuccess = {
                                showCommentComposer = false
                                if (replyTarget == submittedReplyTarget) replyTarget = null
                                if (sideBySideComments) {
                                    coroutineScope.launch { commentPaneState.animateScrollToItem(0) }
                                } else if (showCommentsInline) {
                                    coroutineScope.launch { listState.animateScrollToItem(1) }
                                }
                            }
                        )
                    }
                )
            }

            // 分享对话框
            if (showShareDialog) {
                ShareDialog(
                    postId = postId,
                    onDismiss = { showShareDialog = false },
                    onShareToFriend = {
                        // 分享给好友：打开「选择会话」Activity（不再是 bottom sheet）
                        postDetailState.post?.let { post ->
                            SendToChatActivity.start(
                                context = context,
                                content = SendToChatContent.Post(
                                    postId = post.id.toString(),
                                    title = post.title,
                                    content = post.content,
                                    postType = post.contentType.toString()
                                )
                            )
                        }
                    }
                )
            }

            pendingDeleteComment?.let { comment ->
                AlertDialog(
                    onDismissRequest = { pendingDeleteComment = null },
                    title = { Text("删除评论") },
                    text = { Text("确定要删除这条评论吗？删除后无法恢复。") },
                    confirmButton = {
                        TextButton(
                            onClick = {
                                viewModel.deleteCommentWithToken(postId, comment.id)
                                pendingDeleteComment = null
                            }
                        ) {
                            Text("删除", color = MaterialTheme.colorScheme.error)
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { pendingDeleteComment = null }) {
                            Text("取消")
                        }
                    }
                )
            }
            
            if (showMoveBoardDialog) {
                AlertDialog(
                    onDismissRequest = { showMoveBoardDialog = false },
                    title = { Text("移动文章") },
                    text = {
                        when {
                            followingBoardListState.isLoading -> {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 12.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    CircularProgressIndicator()
                                }
                            }

                            followingBoardListState.error != null -> {
                                Text(
                                    text = followingBoardListState.error ?: "加载关注分区失败",
                                    color = MaterialTheme.colorScheme.error
                                )
                            }

                            followingBoardListState.boards.isEmpty() -> {
                                Text("暂无已关注分区")
                            }

                            else -> {
                                LazyColumn(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(max = 320.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    items(followingBoardListState.boards) { board ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable { pendingMoveBoard = board }
                                                .padding(vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            AsyncImage(
                                                model = board.avatar,
                                                contentDescription = board.name,
                                                modifier = Modifier
                                                    .size(28.dp)
                                                    .clip(RoundedCornerShape(6.dp)),
                                                contentScale = ContentScale.Crop
                                            )
                                            Spacer(modifier = Modifier.width(10.dp))
                                            Text(
                                                text = board.name,
                                                style = MaterialTheme.typography.bodyLarge
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = { showMoveBoardDialog = false }) {
                            Text("关闭")
                        }
                    }
                )
            }

            pendingMoveBoard?.let { board ->
                AlertDialog(
                    onDismissRequest = { pendingMoveBoard = null },
                    title = { Text("确认移动") },
                    text = { Text("确认将文章移动到「${board.name}」吗？") },
                    confirmButton = {
                        TextButton(
                            onClick = {
                                pendingMoveBoard = null
                                viewModel.movePostWithToken(
                                    postId = postId,
                                    targetBaId = board.id,
                                    onSuccess = {
                                        showMoveBoardDialog = false
                                        Toast.makeText(context, "移动成功", Toast.LENGTH_SHORT).show()
                                    },
                                    onError = { msg ->
                                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                    }
                                )
                            }
                        ) {
                            Text("确认")
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { pendingMoveBoard = null }) {
                            Text("取消")
                        }
                    }
                )
            }
            
            // 删除确认对话框
            if (showDeleteDialog) {
                AlertDialog(
                    onDismissRequest = { showDeleteDialog = false },
                    title = { Text("删除文章") },
                    text = { Text("确定要删除这篇文章吗？删除后无法恢复。") },
                    confirmButton = {
                        TextButton(
                            onClick = {
                                showDeleteDialog = false
                                viewModel.deletePost(currentToken, postId) {
                                    // 删除成功，关闭页面
                                    (context as? android.app.Activity)?.finish()
                                }
                            }
                        ) {
                            Text("删除", color = MaterialTheme.colorScheme.error)
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { showDeleteDialog = false }) {
                            Text("取消")
                        }
                    }
                )
            }
        }
    }

        // 窄屏保留整页浮层；宽屏尚未加载正文时仍提供返回与菜单入口。
        if (!sideBySideComments || postDetailState.post == null) {
            drawPostDetailTopBar(
                Modifier
                    .align(Alignment.TopStart)
                    .fillMaxWidth(if (sideBySideComments) 0.5f else 1f)
            )
        }
    }
    }
}

/**
 * 文章链接文本组件 - 支持 HTTP/HTTPS 链接点击，遇到中文停止识别
 */
@Composable
fun ArticleLinkText(
    text: String,
    style: TextStyle = MaterialTheme.typography.bodyMedium,
    linkColor: Color = MaterialTheme.colorScheme.primary,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    
    // HTTP/HTTPS 链接正则表达式 - 遇到中文字符停止
    val urlPattern = Pattern.compile(
        "https?://[^\\s\\u4e00-\\u9fff]+",
        Pattern.CASE_INSENSITIVE
    )
    
    val annotatedString = buildAnnotatedString {
        val matcher = urlPattern.matcher(text)
        var lastEnd = 0
        
        while (matcher.find()) {
            val start = matcher.start()
            val end = matcher.end()
            val url = matcher.group()
            
            // 添加链接前的普通文本
            if (start > lastEnd) {
                append(text.substring(lastEnd, start))
            }
            
            // 添加链接文本 - 醒目的样式
            pushStringAnnotation(tag = "URL", annotation = url)
            withStyle(
                style = SpanStyle(
                    color = linkColor,
                    textDecoration = TextDecoration.Underline,
                    fontWeight = FontWeight.Medium
                )
            ) {
                append(url)
            }
            pop()
            
            lastEnd = end
        }
        
        // 添加剩余的普通文本
        if (lastEnd < text.length) {
            append(text.substring(lastEnd))
        }
    }
    
    @Suppress("DEPRECATION")
    ClickableText(
        text = annotatedString,
        style = style.copy(color = MaterialTheme.colorScheme.onSurface), // 确保使用正确的主题颜色
        modifier = modifier,
        onClick = { offset ->
            annotatedString.getStringAnnotations(tag = "URL", start = offset, end = offset)
                .firstOrNull()?.let { annotation ->
                    val url = annotation.item
                    
                    // 使用统一的链接处理器
                    if (UnifiedLinkHandler.isHandleableLink(url)) {
                        UnifiedLinkHandler.handleLink(context, url)
                    } else {
                        // 使用系统浏览器打开其他链接
                        try {
                            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                            context.startActivity(intent)
                        } catch (e: Exception) {
                            CrashHandler.showCaughtException(context, e)
                            Toast.makeText(context, "无法打开链接", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
        }
    )
}

@Composable
private fun HighlightedArticleText(
    text: String,
    keyword: String,
    style: TextStyle,
    modifier: Modifier = Modifier
) {
    val highlightColor = MaterialTheme.colorScheme.tertiaryContainer
    val highlighted = remember(text, keyword, highlightColor) {
        highlightRenderedText(AnnotatedString(text), keyword, highlightColor)
    }
    val searchBinding = rememberRenderedTextSearchBinding()
    Text(
        text = highlighted,
        style = style,
        modifier = modifier.then(searchBinding.modifier),
        onTextLayout = searchBinding.onTextLayout
    )
}

private fun formatRewardAmount(amount: Double): String {
    val formatter = DecimalFormat("0.#")
    return formatter.format(amount)
}

private fun stripMarkdownForSearchDisplay(markdown: String): String {
    if (markdown.isBlank()) return markdown
    var text = markdown
    text = text.replace(Regex("```[\\s\\S]*?```"), " ")
    text = text.replace(Regex("`([^`]+)`"), "$1")
    text = text.replace(Regex("!\\[([^\\]]*)\\]\\(([^)]+)\\)"), "$1")
    text = text.replace(Regex("\\[([^\\]]+)\\]\\(([^)]+)\\)"), "$1")
    text = text.replace(Regex("(?m)^\\s{0,3}#{1,6}\\s*"), "")
    text = text.replace(Regex("(?m)^\\s{0,3}>\\s?"), "")
    text = text.replace(Regex("(?m)^\\s*[-*+]\\s+"), "")
    text = text.replace(Regex("(?m)^\\s*\\d+\\.\\s+"), "")
    text = text.replace(Regex("(\\*\\*|__)(.*?)\\1"), "$2")
    text = text.replace(Regex("(\\*|_)(.*?)\\1"), "$2")
    text = text.replace(Regex("~~(.*?)~~"), "$1")
    text = text.replace(Regex("<[^>]+>"), " ")
    return text.replace(Regex("[ \\t\\x0B\\f\\r]+"), " ").replace(Regex("\\n{3,}"), "\n\n").trim()
}


/**
 * 社区举报对话框
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CommunityReportDialog(
    target: CommunityReportTarget,
    isSubmitting: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (reason: String, content: String, imageUri: Uri?) -> Unit
) {
    val context = LocalContext.current
    var reportContent by remember { mutableStateOf("") }
    var selectedReason by remember { mutableStateOf("") }
    var selectedImageUri by remember { mutableStateOf<Uri?>(null) }

    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        selectedImageUri = uri
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(target.title)
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                var reasonMenuExpanded by remember { mutableStateOf(false) }
                ExposedDropdownMenuBox(
                    expanded = reasonMenuExpanded,
                    onExpandedChange = { reasonMenuExpanded = !reasonMenuExpanded },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedTextField(
                        value = selectedReason,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("举报原因") },
                        placeholder = { Text("请选择举报原因") },
                        trailingIcon = {
                            ExposedDropdownMenuDefaults.TrailingIcon(expanded = reasonMenuExpanded)
                        },
                        modifier = Modifier
                            .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                            .fillMaxWidth()
                    )
                    ExposedDropdownMenu(
                        expanded = reasonMenuExpanded,
                        onDismissRequest = { reasonMenuExpanded = false }
                    ) {
                        COMMUNITY_REPORT_REASONS.forEach { reason ->
                            DropdownMenuItem(
                                text = { Text(reason) },
                                onClick = {
                                    selectedReason = reason
                                    reasonMenuExpanded = false
                                }
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = reportContent,
                    onValueChange = { reportContent = it },
                    label = { Text("补充说明") },
                    placeholder = { Text("选填，例如“不小心举报的”") },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 3,
                    maxLines = 5,
                    keyboardOptions = KeyboardOptions(
                        imeAction = ImeAction.Done
                    )
                )

                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { imagePickerLauncher.launch("image/*") },
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
                    )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        if (selectedImageUri != null) {
                            AsyncImage(
                                model = selectedImageUri,
                                contentDescription = "举报图片",
                                modifier = Modifier
                                    .size(100.dp)
                                    .clip(RoundedCornerShape(8.dp)),
                                contentScale = ContentScale.Crop
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "点击更换图片",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Filled.Image,
                                contentDescription = "添加图片",
                                modifier = Modifier.size(48.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "点击添加举报图片（可选）",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (selectedReason.isBlank()) {
                        Toast.makeText(context, "请选择举报原因", Toast.LENGTH_SHORT).show()
                        return@TextButton
                    }
                    onSubmit(selectedReason, reportContent, selectedImageUri)
                },
                enabled = !isSubmitting
            ) {
                if (isSubmitting) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp))
                } else {
                    Text("提交举报")
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isSubmitting
            ) {
                Text("取消")
            }
        }
    )
}

private data class CommunityReportTarget(
    val typ: Int,
    val targetId: Int,
    val title: String
)

private val COMMUNITY_REPORT_REASONS = listOf(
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
