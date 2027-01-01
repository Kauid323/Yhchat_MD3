package com.yhchat.canary.ui.conversation

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.unit.round
import kotlinx.coroutines.launch
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.yhchat.canary.data.model.Conversation
import com.yhchat.canary.data.model.StickyItem
import kotlin.math.abs
import kotlin.math.roundToInt

internal class ChatHit(val key: String) {
    lateinit var chat: Conversation
    var pinned = true
    var row = Rect.Zero
    var badge = Rect.Zero
    var card: StickyItem? = null
    var display = "no_name"
    var grabOrigin = Offset.Zero
    var width = 0f

    fun measure(coords: androidx.compose.ui.layout.LayoutCoordinates) {
        row = coords.boundsInRoot()
        grabOrigin = coords.positionInRoot()
        width = coords.size.width.toFloat()
    }
}

/** The list owns the pointer stream, not a recycled row or a moving badge. Coordinates are root pixels. */
internal class ConversationGestures(
    val overlay: ConversationOverlay,
    val model: ConversationViewModel,
    val pinRow: LazyListState,
    val rtl: Boolean
) {
    val hits = mutableMapOf<String, ChatHit>()
    var openRow by mutableStateOf<String?>(null)
    var deleting by mutableStateOf<Conversation?>(null)
    var origin = Offset.Zero
    var viewport = Rect.Zero
    var tray = Rect.Zero
    var unpin = Rect.Zero
    var slot by mutableStateOf<Int?>(null)
    private var pinOrder = emptyList<String>()
    private var pinLayout = "single_line"
    private var previewing = false
    var horizontalMotion = 0f
    var moved = false

    fun syncPins(order: List<String>, layout: String, dragging: Boolean) {
        if (layout == "single_line" && layout == pinLayout && pinOrder.isNotEmpty() && order.isNotEmpty()) {
            val first = pinRow.firstVisibleItemIndex
            if (dragging || previewing) {
                // LazyRow 默认跟随首个可见 key。换位/撤销时保留视口，不能跟着被拖的头像跳。
                if (pinOrder.getOrNull(first) != order.getOrNull(first)) {
                    pinRow.requestScrollToItem(first.coerceAtMost(order.lastIndex), pinRow.firstVisibleItemScrollOffset)
                }
            } else if (order.first() != pinOrder.first() && order.first() !in pinOrder) {
                pinRow.requestScrollToItem(0)
            }
        }
        pinOrder = order
        pinLayout = layout
        previewing = dragging
    }

    private fun horizontalSlot(point: Offset, chatId: String): Int? {
        if (!tray.contains(point)) return null
        if (pinOrder.isEmpty()) return 0
        val info = pinRow.layoutInfo
        // 以未被裁切、未叠加 animateItem 偏移的布局槽为准，不能追着移动中的头像判定。
        val x = (if (rtl) tray.right - point.x else point.x - tray.left) + info.viewportStartOffset
        val target = info.visibleItemsInfo.minByOrNull { abs(x - (it.offset + it.size / 2f)) }
            ?: return slot
        val center = target.offset + target.size / 2f
        val gap = pinOrder.indexOf(chatId)
        val index = target.index
        // 只有越过相邻槽的中心才换位；反向拖回时也要越过新的中心。
        return when {
            gap < 0 -> if (x > center) index + 1 else index
            index < gap && x > center -> index + 1
            index > gap && x < center -> index - 1
            else -> index
        }
    }

    fun updateDrop() {
        val drag = overlay.floating ?: return
        val point = overlay.point
        if (!moved || !viewport.contains(point) || unpin.contains(point)) {
            slot = null
            return
        }
        if (pinLayout == "single_line") {
            slot = horizontalSlot(point, drag.chat.chatId)
            return
        }
        val vertical = pinLayout == "list"
        val prefix = if (vertical) "pin:" else "card:"
        val cells = pinOrder.mapIndexedNotNull { i, id ->
            hits[prefix + id]?.row?.takeUnless { it.isEmpty }?.let { i to it }
        }
        val inPins = if (vertical && cells.isNotEmpty()) {
            point.y in cells.minOf { it.second.top }..cells.maxOf { it.second.bottom }
        } else tray.contains(point)
        if (!inPins) {
            slot = null
            return
        }
        val nearest = cells.minByOrNull { (_, rect) ->
            val dy = (point.y - rect.center.y).let { it * it }
            val dx = (point.x - rect.center.x).let { it * it }
            if (vertical) dy else if (pinLayout == "grid") dy * 4 + dx else dx
        }
        if (nearest == null) {
            slot = 0
            return
        }
        val (index, rect) = nearest
        val gap = pinOrder.indexOf(drag.chat.chatId)
        val after = if (vertical) point.y > rect.center.y else point.x > rect.center.x
        // Once a gap exists, crossing into a neighbour moves that neighbour into the gap.
        // Comparing to the neighbour's NEW midpoint again would oscillate at each boundary.
        slot = if (gap >= 0 || !after) index else index + 1
    }

    fun reset() {
        overlay.floating = null
        slot = null
        moved = false
        horizontalMotion = 0f
        unpin = Rect.Zero
    }
}

@Composable
internal fun Modifier.conversationDrags(state: ConversationGestures, canPin: Boolean): Modifier {
    val haptic = LocalHapticFeedback.current
    return onGloballyPositioned { state.origin = it.positionInRoot() }.pointerInput(state, canPin) {
        val overlay = state.overlay
        awaitEachGesture {
            // Finish the down pass first. Otherwise the child's normal click consumes the very
            // event awaitLongPressOrCancellation is about to inspect, cancelling the drag.
            val down = awaitFirstDown(requireUnconsumed = false)
            val start = state.origin + down.position
            val hit = state.hits.values.firstOrNull { it.row.contains(start) }
            if (state.openRow != null) {
                if (hit?.key == state.openRow) return@awaitEachGesture
                state.openRow = null
            }
            if (hit == null) return@awaitEachGesture
            val chat = hit.chat
            val allowAdd = !hit.pinned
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
                if (!canPin) return@awaitEachGesture
                awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
            }
            if (state.hits[hit.key] !== hit) return@awaitEachGesture
            try {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                overlay.point = state.origin + first.position
                overlay.floating = FloatingChat(chat, badge, hit.key, start - hit.grabOrigin, hit.width, hit.card, hit.display)
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.singleOrNull() ?: break
                    if (change.id != down.id || change.isConsumed) break
                    change.consume()
                    overlay.point = state.origin + change.position
                    if (!badge) {
                        val dx = change.position.x - change.previousPosition.x
                        if (abs(dx) > .5f) state.horizontalMotion = dx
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
                            else -> state.slot?.let { state.model.setPinPosition(chat, it, allowAdd) }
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
    SideEffect { hit.pinned = pinned }
    val showBadge = badges && chat.unreadMessage > 0 && (chat.doNotDisturb != 1 || manual)
    if (!showBadge) SideEffect { hit.badge = Rect.Zero }
    val drag = state.overlay.floating?.takeIf { it.origin == key }
    val open = state.openRow == key
    val pinText = if (pinned) "取消置顶" else "置顶"
    val read = manual || chat.at > 0 || (chat.unreadMessage > 0 && chat.doNotDisturb != 1)
    val markText = if (read) "标为已读" else "标为未读"
    val pin = {
        state.openRow = null
        state.model.setPinPosition(chat, if (pinned) null else 0, allowAdd = !pinned)
    }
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
    val space = pinRow && state.overlay.floating?.let { !it.badge && it.chat.chatId == chat.chatId } == true
    Box(modifier.fillMaxWidth().clipToBounds().onGloballyPositioned(hit::measure)
        .then(if (space) Modifier.pinSpace() else Modifier)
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
            modifier = Modifier.offset { IntOffset(-offset.roundToInt(), 0) }.alpha(if (space || drag?.badge == false) 0f else 1f),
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
    SideEffect { hit.card = item; hit.display = display }
    val space = state.overlay.floating?.let { !it.badge && it.chat.chatId == chat.chatId } == true
    Box(modifier.onGloballyPositioned(hit::measure).then(if (space) Modifier.pinSpace() else Modifier)) {
        StickyConversationCard(item, display, onClick = { onOpen(chat) },
            modifier = Modifier.alpha(if (space) 0f else 1f))
    }
}

@Composable
private fun Modifier.pinSpace(): Modifier = background(
    MaterialTheme.colorScheme.primaryContainer.copy(alpha = .55f), MaterialTheme.shapes.medium
).border(2.dp, MaterialTheme.colorScheme.primary, MaterialTheme.shapes.medium)

/** FlowRow has no animateItem. Animate the displacement from the previous slot, including row wraps. */
@Composable
internal fun Modifier.animateGridPin(): Modifier {
    val scope = rememberCoroutineScope()
    val delta = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    val last = remember { arrayOfNulls<Offset>(1) }
    return onPlaced { coordinates ->
        val target = coordinates.positionInParent()
        val old = last[0]
        last[0] = target
        if (old != null && old != target) scope.launch {
            delta.snapTo(delta.value + old - target)
            delta.animateTo(Offset.Zero, tween(175))
        }
    }.offset { delta.value.round() }
}

/** Render the insertion space using the item's real measurements. Never persist a hover. */
internal fun previewPins(pins: List<StickyItem>, moving: Conversation?, slot: Int?): List<StickyItem> {
    if (moving == null || slot == null) return pins
    val item = pins.firstOrNull { it.chatId == moving.chatId } ?: StickyItem(
        id = 0, chatType = moving.chatType, chatId = moving.chatId, chatName = moving.name,
        sort = 0L, avatarUrl = moving.avatarUrl.orEmpty(), createTime = 0L, delFlag = 0,
        userId = "", certificationLevel = moving.certificationLevel ?: 0
    )
    return pins.filterNot { it.chatId == moving.chatId }.toMutableList().apply {
        add(slot.coerceIn(0, size), item)
    }
}

@Composable
internal fun PinDragScroll(
    state: ConversationGestures, list: LazyListState, layout: String, moving: FloatingChat?
) {
    val density = LocalDensity.current
    LaunchedEffect(moving, layout) {
        if (moving == null) return@LaunchedEffect
        // A distant normal row must be able to reach the actual pins, not a second editing bar.
        if (moving.origin.startsWith("chat:") && (list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > 0)) {
            list.scrollToItem(0)
        }
        val edge = with(density) { 32.dp.toPx() }
        fun velocity(value: Float, begin: Float, end: Float): Float = when {
            value < begin + edge -> -((begin + edge - value) / edge).coerceIn(0f, 1f)
            value > end - edge -> ((value - end + edge) / edge).coerceIn(0f, 1f)
            else -> 0f
        }
        var previous = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            val step = ((now - previous) / 1_000_000_000f).coerceIn(0f, .05f) * edge * 12
            previous = now
            val point = state.overlay.point
            val bounds = state.viewport
            if (!state.moved || bounds.isEmpty || point.x !in bounds.left..bounds.right) continue
            val tray = state.tray
            val scrolled = if (layout == "single_line" && tray.contains(point)) {
                val dx = velocity(point.x, tray.left, tray.right)
                // 手指已折返时立即停止原方向的边缘滚动。
                dx != 0f && dx * state.horizontalMotion >= 0f &&
                    state.pinRow.scrollBy((if (state.rtl) -dx else dx) * step) != 0f
            } else {
                val dy = velocity(point.y, bounds.top, bounds.bottom)
                dy != 0f && (dy < 0 || layout != "single_line") && list.scrollBy(dy * step) != 0f
            }
            if (scrolled) state.updateDrop()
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
