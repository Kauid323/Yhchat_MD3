package com.yhchat.canary.ui.conversation

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.yhchat.canary.data.model.Conversation
import com.yhchat.canary.data.model.StickyItem
import com.yhchat.canary.data.websocket.ConnectionState
import com.yhchat.canary.ui.components.rememberBooleanPreference
import com.yhchat.canary.ui.components.rememberSharedPreferences
import kotlinx.coroutines.launch

internal class ConversationOverlay(val profileHidden: Boolean, val openProfile: () -> Unit) {
    var floating by mutableStateOf<FloatingChat?>(null)
    var point by mutableStateOf(Offset.Zero)
}

internal data class FloatingChat(
    val chat: Conversation, val badge: Boolean, val origin: String,
    val grab: Offset, val width: Float, val card: StickyItem?, val displayMode: String
)
internal val LocalConversationOverlay = staticCompositionLocalOf<ConversationOverlay> { error("Missing conversation host") }

/** One overlay above the navigation bar and both panes; no LazyList clipping or popup touch window. */
@Composable
internal fun ConversationHost(
    userId: String,
    profileHidden: Boolean,
    profile: @Composable () -> Unit,
    content: @Composable () -> Unit
) {
    val drawer = rememberDrawerState(DrawerValue.Closed)
    // Keep the same anchors and measured content through the entire opening/closing animation.
    val sheetWidth = (LocalConfiguration.current.screenWidthDp.dp - 56.dp).coerceIn(224.dp, 360.dp)
    val scope = rememberCoroutineScope()
    val overlay = remember(userId, profileHidden) {
        ConversationOverlay(profileHidden) { scope.launch { drawer.open() } }
    }
    LaunchedEffect(userId, profileHidden) { if (drawer.isOpen) drawer.close() }
    ModalNavigationDrawer(
        drawerState = drawer,
        gesturesEnabled = profileHidden && drawer.isOpen,
        drawerContent = {
            ModalDrawerSheet(modifier = Modifier.width(sheetWidth).fillMaxHeight(), windowInsets = WindowInsets(0, 0, 0, 0)) {
                if (profileHidden) key(userId) { profile() }
            }
        }
    ) {
        CompositionLocalProvider(LocalConversationOverlay provides overlay) {
            Box(Modifier.fillMaxSize()) {
                content()
                ConversationGhost(overlay)
            }
        }
    }
    BackHandler(drawer.isOpen) { scope.launch { drawer.close() } }
}

@Composable
private fun ConversationGhost(overlay: ConversationOverlay) {
    val drag = overlay.floating ?: return
    var origin by remember { mutableStateOf(Offset.Zero) }
    Box(Modifier.fillMaxSize().onGloballyPositioned { origin = it.positionInRoot() }) {
        Box(Modifier.graphicsLayer {
            val point = overlay.point - origin
            translationX = point.x - if (drag.badge) size.width / 2 else drag.grab.x
            translationY = point.y - if (drag.badge) size.height / 2 else drag.grab.y
            alpha = if (drag.badge) 1f else .86f
        }) {
            if (drag.badge) {
                UnreadBadge(drag.chat.unreadMessage)
            } else if (drag.card != null) {
                Surface(shape = MaterialTheme.shapes.medium, shadowElevation = 8.dp, tonalElevation = 6.dp) {
                    StickyConversationCard(drag.card, drag.displayMode, onClick = {})
                }
            } else {
                Surface(Modifier.width(with(LocalDensity.current) { drag.width.toDp() }),
                    shape = MaterialTheme.shapes.large, shadowElevation = 10.dp, tonalElevation = 6.dp) {
                    ConversationItem(drag.chat, isSticky = drag.origin.startsWith("pin:"), onClick = {})
                }
            }
        }
    }
}

@Composable
internal fun ConnectionLights(connection: ConnectionState, busy: Boolean, disabled: Boolean, failed: Boolean) {
    val (active, label) = when {
        busy -> 1 to "正在刷新会话"
        disabled -> 0 to "WebSocket 已禁用"
        connection is ConnectionState.Connecting -> 1 to "WebSocket 正在连接"
        connection is ConnectionState.Error -> 0 to "WebSocket 连接失败"
        connection !is ConnectionState.Connected -> 0 to "WebSocket 未连接"
        failed -> 0 to "会话同步失败"
        else -> 2 to "WebSocket 已连接"
    }
    val context = LocalContext.current
    val activeColor = when (active) {
        1 -> Color(0xffffb020)
        2 -> Color(0xff21ac72)
        else -> Color(0xffe64a50)
    }
    val animatedColor by animateColorAsState(activeColor, tween(280), label = "signal")
    val scale by animateFloatAsState(if (busy || connection is ConnectionState.Connecting) 1.16f else 1f,
        tween(260), label = "signalScale")
    Row(Modifier.height(44.dp).semantics { contentDescription = label }
        .clickable { android.widget.Toast.makeText(context, label, android.widget.Toast.LENGTH_SHORT).show() }
        .padding(horizontal = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(9.dp).graphicsLayer { scaleX = scale; scaleY = scale }
            .background(animatedColor, CircleShape))
    }
}

private const val PROFILE_HINT_PREFS = "profile_drawer_hint"

/** 仅在需要引导时提供确认操作；离开页面不等于确认。 */
@Composable
internal fun rememberProfileHintAction(userId: String): (() -> Unit)? {
    if (!LocalConversationOverlay.current.profileHidden || userId.isBlank()) return null
    // 旧版直接用 userId 存超时标记，不能视为用户主动确认。
    val key = "acknowledged:$userId"
    val acknowledged by rememberBooleanPreference(PROFILE_HINT_PREFS, key, false)
    if (acknowledged) return null
    val prefs = rememberSharedPreferences(PROFILE_HINT_PREFS)
    return { prefs.edit().putBoolean(key, true).apply() }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ConversationTopBar(
    onAcknowledgeHint: (() -> Unit)?,
    showAvatar: Boolean,
    onProfileClick: () -> Unit,
    title: @Composable () -> Unit,
    avatar: @Composable () -> Unit,
    actions: @Composable RowScope.() -> Unit,
    scrollBehavior: TopAppBarScrollBehavior
) {
    val overlay = LocalConversationOverlay.current
    val colors = TopAppBarDefaults.topAppBarColors(
        containerColor = MaterialTheme.colorScheme.background,
        scrolledContainerColor = MaterialTheme.colorScheme.background
    )
    val navigationIcon: @Composable () -> Unit = {
        if (showAvatar || overlay.profileHidden) {
            Box(
                Modifier.size(48.dp).clip(CircleShape).clickable(
                    role = Role.Button,
                    onClickLabel = if (overlay.profileHidden) "打开我的侧栏" else "我的"
                ) {
                    if (overlay.profileHidden) {
                        onAcknowledgeHint?.invoke()
                        overlay.openProfile()
                    } else onProfileClick()
                },
                contentAlignment = Alignment.Center
            ) {
                if (onAcknowledgeHint != null) {
                    Box(Modifier.size(44.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape)
                        .border(2.dp, MaterialTheme.colorScheme.primary, CircleShape))
                }
                avatar()
            }
        }
    }
    if (onAcknowledgeHint != null) {
        // 让引导占用大标题的空间，而不是用独立窗口遮住会话或搜索层。
        Column {
            TopAppBar(title = title, navigationIcon = navigationIcon, actions = actions,
                colors = colors, scrollBehavior = scrollBehavior)
            ProfileDrawerHint(onAcknowledge = onAcknowledgeHint)
        }
    } else {
        LargeTopAppBar(title = title, navigationIcon = navigationIcon, actions = actions,
            colors = colors, scrollBehavior = scrollBehavior)
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ProfileDrawerHint(onAcknowledge: () -> Unit) {
    MaterialExpressiveTheme(
        colorScheme = MaterialTheme.colorScheme,
        typography = MaterialTheme.typography,
        motionScheme = MotionScheme.expressive()
    ) {
        val colors = MaterialTheme.colorScheme
        val motion = MaterialTheme.motionScheme
        val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
        val entrance = remember { Animatable(0f) }
        LaunchedEffect(Unit) { entrance.animateTo(1f, motion.defaultSpatialSpec()) }
        Box(Modifier.windowInsetsPadding(TopAppBarDefaults.windowInsets.only(WindowInsetsSides.Horizontal))
            .padding(horizontal = 8.dp).padding(bottom = 8.dp)
            .graphicsLayer {
                val pivot = 20.dp.toPx() / size.width.coerceAtLeast(1f)
                transformOrigin = TransformOrigin(if (isRtl) 1f - pivot else pivot, 0f)
                scaleX = .85f + .15f * entrance.value
                scaleY = scaleX
                alpha = entrance.value.coerceIn(0f, 1f)
            }) {
            // 尖角中心和导航图标中心均距顶栏起始边 28dp。
            Box(Modifier.padding(start = 12.dp, top = 2.dp).size(16.dp).rotate(45f)
                .background(colors.primary, RoundedCornerShape(3.dp)))
            Surface(
                modifier = Modifier.padding(top = 10.dp),
                shape = RoundedCornerShape(topStart = 12.dp, topEnd = 28.dp, bottomEnd = 28.dp, bottomStart = 28.dp),
                color = colors.primary,
                contentColor = colors.onPrimary
            ) {
                Row(Modifier.padding(start = 12.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text("点头像打开「我的」", Modifier.weight(1f, fill = false)
                        .semantics { liveRegion = LiveRegionMode.Polite },
                        style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Button(onClick = onAcknowledge,
                        colors = ButtonDefaults.buttonColors(containerColor = colors.onPrimary, contentColor = colors.primary),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)) {
                        Text("知道了")
                    }
                }
            }
        }
    }
}
