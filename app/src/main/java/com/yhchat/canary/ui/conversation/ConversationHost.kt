package com.yhchat.canary.ui.conversation

import com.yhchat.canary.ui.components.ImageKind
import com.yhchat.canary.ui.components.imageKind

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.yhchat.canary.data.model.Conversation
import com.yhchat.canary.data.websocket.ConnectionState
import kotlinx.coroutines.launch

internal class ConversationOverlay(val profileHidden: Boolean, val openProfile: () -> Unit) {
    var floating by mutableStateOf<FloatingChat?>(null)
    var point by mutableStateOf(Offset.Zero)
}

internal data class FloatingChat(val chat: Conversation, val badge: Boolean, val origin: String)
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
    val scope = rememberCoroutineScope()
    val overlay = remember(userId, profileHidden) {
        ConversationOverlay(profileHidden) { scope.launch { drawer.open() } }
    }
    LaunchedEffect(userId, profileHidden) { if (drawer.isOpen) drawer.close() }
    ModalNavigationDrawer(
        drawerState = drawer,
        gesturesEnabled = profileHidden && drawer.isOpen,
        drawerContent = {
            ModalDrawerSheet(windowInsets = WindowInsets(0, 0, 0, 0)) {
                if (profileHidden && (drawer.isOpen || drawer.isAnimationRunning || drawer.targetValue == DrawerValue.Open)) {
                    profile()
                }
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
            translationX = point.x - size.width / 2
            translationY = point.y - size.height / 2
        }) {
            if (drag.badge) {
                UnreadBadge(drag.chat.unreadMessage)
            } else {
                Surface(shape = MaterialTheme.shapes.large, shadowElevation = 10.dp, tonalElevation = 6.dp) {
                    Row(Modifier.widthIn(max = 260.dp).padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        val context = LocalContext.current
                        val request = remember(drag.chat.avatarUrl) {
                            coil.request.ImageRequest.Builder(context).imageKind(ImageKind.AVATAR).data(drag.chat.avatarUrl)
                                .addHeader("Referer", "https://myapp.jwznb.com").build()
                        }
                        coil.compose.AsyncImage(
                            model = request, contentDescription = null,
                            modifier = Modifier.size(40.dp).graphicsLayer { clip = true; shape = CircleShape },
                            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                            error = androidx.compose.ui.res.painterResource(com.yhchat.canary.R.drawable.ic_person)
                        )
                        Text(drag.chat.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                    }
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
    Row(Modifier.height(44.dp).semantics { contentDescription = label }
        .clickable { android.widget.Toast.makeText(context, label, android.widget.Toast.LENGTH_SHORT).show() }
        .padding(horizontal = 5.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        listOf(Color(0xffe64a50), Color(0xffffb020), Color(0xff21ac72)).forEachIndexed { index, light ->
            val color by animateColorAsState(if (index == active) light else light.copy(alpha = .22f), tween(280), label = "signal")
            val scale by animateFloatAsState(if (index == active) 1.14f else .82f, tween(260), label = "signalScale")
            Box(Modifier.size(8.dp).graphicsLayer { scaleX = scale; scaleY = scale }.background(color, CircleShape))
        }
    }
}

@Composable
internal fun ProfileAvatarTarget(userId: String, onProfileClick: () -> Unit, avatar: @Composable () -> Unit) {
    val overlay = LocalConversationOverlay.current
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("profile_drawer_hint", android.content.Context.MODE_PRIVATE) }
    var hint by remember(overlay, userId) { mutableStateOf(overlay.profileHidden && !prefs.getBoolean(userId, false)) }
    val pulse = remember { Animatable(0f) }
    LaunchedEffect(hint) {
        if (hint) {
            repeat(4) {
                pulse.snapTo(0f)
                pulse.animateTo(1f, tween(1050))
            }
            hint = false
            prefs.edit().putBoolean(userId, true).apply()
        }
    }
    val tint = MaterialTheme.colorScheme.primary
    Box(Modifier.size(48.dp).drawBehind {
        if (hint) drawCircle(tint.copy(alpha = .8f * (1f - pulse.value)),
            (17 + 6 * pulse.value).dp.toPx(), style = Stroke(2.dp.toPx()))
    }.clickable(onClickLabel = if (overlay.profileHidden) "打开我的侧栏" else "我的") {
        if (overlay.profileHidden) {
            hint = false
            prefs.edit().putBoolean(userId, true).apply()
            overlay.openProfile()
        } else onProfileClick()
    }, contentAlignment = Alignment.Center) {
        avatar()
        if (hint) {
            androidx.compose.ui.window.Popup(alignment = Alignment.BottomStart,
                offset = IntOffset(0, with(androidx.compose.ui.platform.LocalDensity.current) { 38.dp.roundToPx() }),
                onDismissRequest = { hint = false }) {
                Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.inverseSurface,
                    contentColor = MaterialTheme.colorScheme.inverseOnSurface) {
                    Text("点头像打开「我的」", Modifier.padding(horizontal = 14.dp, vertical = 8.dp), style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}
