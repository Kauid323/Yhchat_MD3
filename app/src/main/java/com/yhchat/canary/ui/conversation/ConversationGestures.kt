package com.yhchat.canary.ui.conversation

import com.yhchat.canary.ui.components.ImageKind
import com.yhchat.canary.ui.components.imageKind

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.yhchat.canary.data.model.Conversation
import com.yhchat.canary.data.model.StickyItem
import kotlin.math.roundToInt

internal class ChatHit(val key: String) {
    lateinit var chat: Conversation
    var row = Rect.Zero
    var badge = Rect.Zero
}

/** The list owns the pointer stream, not a recycled row or a moving badge. Coordinates are root pixels. */
internal class ConversationGestures(val overlay: ConversationOverlay, val model: ConversationViewModel) {
    val hits = mutableMapOf<String, ChatHit>()
    var openRow by mutableStateOf<String?>(null)
    var deleting by mutableStateOf<Conversation?>(null)
    var origin = Offset.Zero
    var tray by mutableStateOf(Rect.Zero)
    var unpin by mutableStateOf(Rect.Zero)
    var slot by mutableStateOf<Int?>(null)
    var scrollPx = 0
    var cellPx = 1f
    var pinCount = 0
    var moved by mutableStateOf(false)

    fun updateDrop() {
        val point = overlay.point
        slot = if (moved && tray.contains(point)) {
            ((point.x - tray.left + scrollPx) / cellPx).toInt().coerceIn(0, pinCount)
        } else null
    }

    fun reset() {
        overlay.floating = null
        slot = null
        moved = false
        tray = Rect.Zero
        unpin = Rect.Zero
        scrollPx = 0
    }
}

@Composable
internal fun Modifier.conversationDrags(state: ConversationGestures): Modifier {
    val haptic = LocalHapticFeedback.current
    return onGloballyPositioned { state.origin = it.positionInRoot() }.pointerInput(state) {
        val overlay = state.overlay
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val start = state.origin + down.position
            val hit = state.hits.values.firstOrNull { it.row.contains(start) }
            if (state.openRow != null) {
                if (hit?.key == state.openRow) return@awaitEachGesture
                state.openRow = null
            }
            if (hit == null) return@awaitEachGesture
            val chat = hit.chat
            val originalRow = hit.row
            val badge = !hit.badge.isEmpty && hit.badge.inflate(6.dp.toPx()).contains(start)
            val slop = viewConfiguration.touchSlop
            val first = if (badge) {
                // Claim the first movement before a parent scroll or the horizontal action strip.
                var change: PointerInputChange
                do {
                    change = awaitPointerEvent(PointerEventPass.Initial).changes.singleOrNull()
                        ?: return@awaitEachGesture
                    if (!change.pressed || change.isConsumed || change.id != down.id) return@awaitEachGesture
                } while ((change.position - down.position).getDistance() < slop)
                change.consume()
                change
            } else {
                awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
            }
            if (state.hits[hit.key] !== hit) return@awaitEachGesture
            try {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                overlay.point = state.origin + first.position
                overlay.floating = FloatingChat(chat, badge, hit.key)
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.singleOrNull() ?: break
                    if (change.id != down.id || change.isConsumed) break
                    change.consume()
                    overlay.point = state.origin + change.position
                    if (!badge) {
                        if ((change.position - down.position).getDistance() > slop) state.moved = true
                        state.updateDrop()
                    }
                    if (!change.pressed) {
                        when {
                            badge -> {
                                val row = state.hits[hit.key]?.row?.takeUnless { it.isEmpty } ?: originalRow
                                if (!row.contains(overlay.point)) state.model.markConversationAsRead(chat.chatId)
                            }
                            state.moved && state.unpin.contains(overlay.point) -> state.model.setPinPosition(chat, null)
                            else -> state.slot?.let { state.model.setPinPosition(chat, it) }
                        }
                        break
                    }
                }
            } finally {
                state.reset()
            }
        }
    }
}

@Composable
private fun rememberHit(state: ConversationGestures, key: String, chat: Conversation): ChatHit {
    val hit = remember(state, key) { ChatHit(key) }
    SideEffect { hit.chat = chat }
    DisposableEffect(hit) {
        state.hits[key] = hit
        onDispose {
            if (state.hits[key] === hit) state.hits.remove(key)
            if (state.openRow == key) state.openRow = null
        }
    }
    return hit
}

@Composable
internal fun SwipeConversation(
    chat: Conversation,
    state: ConversationGestures,
    pinned: Boolean,
    manual: Boolean,
    badges: Boolean,
    onOpen: (Conversation) -> Unit,
    modifier: Modifier = Modifier,
    pinRow: Boolean = false
) {
    val key = (if (pinRow) "pin:" else "chat:") + chat.chatId
    val hit = rememberHit(state, key, chat)
    val showBadge = badges && chat.unreadMessage > 0 && (chat.doNotDisturb != 1 || manual)
    if (!showBadge) SideEffect { hit.badge = Rect.Zero }
    val drag = state.overlay.floating?.takeIf { it.origin == key }
    val open = state.openRow == key
    val pinText = if (pinned) "取消置顶" else "置顶"
    val read = manual || chat.at > 0 || (chat.unreadMessage > 0 && chat.doNotDisturb != 1)
    val markText = if (read) "标为已读" else "标为未读"
    val pin = { state.openRow = null; state.model.setPinPosition(chat, if (pinned) null else 0) }
    val mark = {
        state.openRow = null
        if (read) state.model.markConversationAsRead(chat.chatId) else state.model.markLocalUnread(chat.chatId)
    }
    val delete = { state.openRow = null; state.deleting = chat }
    val density = LocalDensity.current
    val width = with(density) { 204.dp.toPx() }
    var dragging by remember { mutableStateOf(false) }
    var distance by remember { mutableFloatStateOf(0f) }
    val settled by animateFloatAsState(if (dragging) distance else if (open) width else 0f,
        animationSpec = tween(if (dragging) 0 else 180), label = "conversationActions")
    val offset = if (dragging) distance else settled
    Box(modifier.fillMaxWidth().clipToBounds().onGloballyPositioned { hit.row = it.boundsInRoot() }
        .semantics {
            customActions = listOf(CustomAccessibilityAction(pinText) { pin(); true },
                CustomAccessibilityAction(markText) { mark(); true }, CustomAccessibilityAction("删除") { delete(); true })
        }.draggable(
            orientation = Orientation.Horizontal,
            state = rememberDraggableState { dx -> distance = (distance - dx).coerceIn(0f, width) },
            onDragStarted = { distance = settled; dragging = true },
            onDragStopped = { velocity ->
                state.openRow = if (velocity < -650f || (velocity < 650f && distance > width * .4f)) key else null
                dragging = false
            }
        )) {
        if (offset > 0f) {
            Box(Modifier.matchParentSize().padding(vertical = 4.dp).clip(MaterialTheme.shapes.medium)) {
                Row(Modifier.align(Alignment.CenterEnd).width(204.dp).fillMaxHeight()
                    .offset { IntOffset((width - offset).roundToInt(), 0) }) {
                    val colors = MaterialTheme.colorScheme
                    ActionCell(pinText, colors.secondaryContainer, colors.onSecondaryContainer, pin)
                    ActionCell(markText, colors.primaryContainer, colors.onPrimaryContainer, mark)
                    ActionCell("删除", colors.error, colors.onError, delete)
                }
            }
        }
        ConversationItem(
            conversation = chat, isSticky = pinRow,
            onClick = { if (open) state.openRow = null else onOpen(chat) },
            modifier = Modifier.offset { IntOffset(-offset.roundToInt(), 0) }.alpha(if (drag?.badge == false) .18f else 1f),
            showBadge = showBadge,
            badgeModifier = Modifier.onGloballyPositioned { hit.badge = it.boundsInRoot() }
                .alpha(if (drag?.badge == true) 0f else 1f)
        )
    }
}

@Composable
private fun RowScope.ActionCell(title: String, background: Color, foreground: Color, action: () -> Unit) {
    Box(Modifier.weight(1f).fillMaxHeight().background(background).clickable(onClick = action),
        contentAlignment = Alignment.Center) {
        Text(title, color = foreground, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
internal fun PinCard(item: StickyItem, chat: Conversation, display: String, state: ConversationGestures,
                     onOpen: (Conversation) -> Unit, modifier: Modifier = Modifier) {
    val key = "card:${item.chatId}"
    val hit = rememberHit(state, key, chat)
    StickyConversationCard(item, display, onClick = { onOpen(chat) },
        modifier = modifier.onGloballyPositioned { hit.row = it.boundsInRoot() }
            .alpha(if (state.overlay.floating?.origin == key) 0f else 1f))
}

/** A fixed editing strip works even if the normal pins are collapsed, wrapped or scrolled off screen. */
@Composable
internal fun PinDropStrip(state: ConversationGestures, pins: List<Conversation>, modifier: Modifier = Modifier) {
    val drag = state.overlay.floating?.takeUnless { it.badge } ?: return
    val id = drag.chat.chatId
    val remaining = remember(pins, id) { pins.filterNot { it.chatId == id } }
    val pinned = remaining.size < pins.size
    val cell = 68.dp
    val cellPx = with(LocalDensity.current) { cell.toPx() }
    val scroll = rememberScrollState()
    val context = LocalContext.current
    val slot = state.slot
    SideEffect {
        state.pinCount = remaining.size
        state.cellPx = cellPx
    }
    LaunchedEffect(id, remaining, cellPx) {
        val original = pins.indexOfFirst { it.chatId == id }
        if (original > 1) scroll.scrollTo(((original - 1) * cellPx).roundToInt())
        // Auto-scroll at the edges, updating the slot even while the finger is stationary.
        var previous = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            val dt = ((now - previous) / 1_000_000_000f).coerceAtMost(.05f)
            previous = now
            val point = state.overlay.point
            val bounds = state.tray
            if (state.moved && bounds.contains(point)) {
                val edge = cellPx * .48f
                val speed = when {
                    point.x < bounds.left + edge -> -1f
                    point.x > bounds.right - edge -> 1f
                    else -> 0f
                }
                if (speed != 0f) scroll.scrollBy(speed * dt * cellPx * 5)
            }
            state.scrollPx = scroll.value
            state.updateDrop()
        }
    }
    Surface(modifier.fillMaxWidth().padding(horizontal = 6.dp), shape = MaterialTheme.shapes.large,
        tonalElevation = 6.dp, shadowElevation = 5.dp) {
        Column {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically) {
                Text(if (slot == null) "拖至此处置顶排序" else "松开置顶到第 ${slot + 1} 位",
                    style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                if (pinned) {
                    Text("取消置顶", Modifier.onGloballyPositioned { state.unpin = it.boundsInRoot() }
                        .padding(vertical = 10.dp, horizontal = 8.dp), color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.labelMedium)
                }
            }
            Box(Modifier.fillMaxWidth().onGloballyPositioned { state.tray = it.boundsInRoot() }.horizontalScroll(scroll)) {
                Box(Modifier.width(cell * (remaining.size + 1)).height(76.dp)) {
                    Box(Modifier.offset(x = cell * (slot ?: remaining.size)).size(cell).padding(4.dp)
                        .border(2.dp, MaterialTheme.colorScheme.primary, MaterialTheme.shapes.medium),
                        contentAlignment = Alignment.Center) { Text("＋", color = MaterialTheme.colorScheme.primary) }
                    remaining.forEachIndexed { index, chat ->
                        key(chat.chatId) {
                            val x by animateDpAsState(cell * (if (slot != null && index >= slot) index + 1 else index),
                                tween(160), label = "makeRoomForPin")
                            Column(Modifier.offset(x = x).width(cell).padding(horizontal = 4.dp, vertical = 3.dp),
                                horizontalAlignment = Alignment.CenterHorizontally) {
                                val request = remember(chat.avatarUrl) { coil.request.ImageRequest.Builder(context).imageKind(ImageKind.AVATAR)
                                    .data(chat.avatarUrl).addHeader("Referer", "https://myapp.jwznb.com").build() }
                                AsyncImage(request, null, Modifier.size(44.dp).clip(CircleShape),
                                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                    error = androidx.compose.ui.res.painterResource(com.yhchat.canary.R.drawable.ic_person))
                                Text(chat.name, style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun ConversationActions(state: ConversationGestures) {
    BackHandler(state.openRow != null) { state.openRow = null }
    val chat = state.deleting ?: return
    AlertDialog(onDismissRequest = { state.deleting = null }, title = { Text("删除会话") },
        text = { Text("确定删除与「${chat.name}」的会话吗？删除后将清空所有聊天记录，且无法恢复。") },
        confirmButton = {
            TextButton(onClick = { state.deleting = null; state.model.deleteConversation(chat.chatId) }) {
                Text("删除", color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = { TextButton(onClick = { state.deleting = null }) { Text("取消") } })
}
