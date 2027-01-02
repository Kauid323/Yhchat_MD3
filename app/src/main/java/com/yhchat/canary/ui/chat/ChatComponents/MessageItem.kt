package com.yhchat.canary.ui.chat.ChatComponents

import com.yhchat.canary.ui.chat.LocalChatWallpaper
import com.yhchat.canary.ui.chat.chatWallpaperLabel
import com.yhchat.canary.ui.chat.chatWallpaperTextColor

import android.content.Context
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FormatQuote
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.yhchat.canary.data.model.ChatMessage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.ui.semantics.Role
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import com.yhchat.canary.ui.components.ImageUtils
import com.yhchat.canary.ui.components.AvatarFramePrefsKey
import com.yhchat.canary.ui.components.FramedAvatar
import com.yhchat.canary.ui.components.htmltext.htmlToPlainText
import com.yhchat.canary.ui.components.rememberBooleanPreference
import com.yhchat.canary.ui.components.rememberMessageActionMenuLauncher
import com.yhchat.canary.ui.webview.WebViewActivity
import com.yhchat.canary.ui.share.ExternalShareUtils
import com.yhchat.canary.ui.chat.ChatComponents.appendToAutoQueue
import com.yhchat.canary.utils.FavoriteMessageStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

// Unequal radii turn the clip into a path. At y >= 8192 px Skia can drop
// Compose's 0.01 px hit-test rectangle during path intersection. A uniform
// round rect keeps the geometric hit test even after images resize the bubble.
internal class MessageBubbleShape(isMyMessage: Boolean) : Shape {
    private val regular = RoundedCornerShape(
        topStart = if (isMyMessage) 16.dp else 4.dp,
        topEnd = if (isMyMessage) 4.dp else 16.dp,
        bottomStart = 16.dp,
        bottomEnd = 16.dp
    )
    private val tall = RoundedCornerShape(16.dp)

    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val shape = if (size.height >= 8192f) tall else regular
        return shape.createOutline(size, layoutDirection, density)
    }
}

/** Hit-test visible regions only on down; dragging is owned by the stationary message root. */
private class MessageSwipeHitTargets {
    var root: LayoutCoordinates? = null
    var avatar: LayoutCoordinates? = null
    var nameAndTags: LayoutCoordinates? = null
    var bubble: LayoutCoordinates? = null
    var command: LayoutCoordinates? = null
    var footer: LayoutCoordinates? = null

    fun contains(position: Offset): Boolean {
        val parent = root?.takeIf { it.isAttached } ?: return false
        return listOf(avatar, nameAndTags, bubble, command, footer).any { target ->
            target != null && target.isAttached &&
                parent.localBoundingBoxOf(target, clipBounds = false).contains(position)
        }
    }
}

/** 折叠预览时最多解析的原始 HTML 字符数（只用于展示开头部分）。 */
private const val HTML_COLLAPSED_PREVIEW_RAW_LIMIT = 8_000

enum class SwipeMessageAction(val preferenceValue: Int, val label: String) {
    QUOTE(0, "引用"),
    EDIT(1, "编辑");

    companion object {
        fun fromPreference(value: Int): SwipeMessageAction =
            entries.firstOrNull { it.preferenceValue == value } ?: QUOTE
    }
}

enum class SwipeToQuoteDirection(val preferenceValue: Int, val label: String) {
    BOTH(0, "左右滑"),
    LEFT(1, "仅左滑"),
    RIGHT(2, "仅右滑");

    fun allows(deltaX: Float): Boolean = when (this) {
        BOTH -> true
        LEFT -> deltaX < 0f
        RIGHT -> deltaX > 0f
    }

    companion object {
        fun fromPreference(value: Int): SwipeToQuoteDirection =
            entries.firstOrNull { it.preferenceValue == value } ?: BOTH
    }
}

/**
 * 消息项
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MessageItem(
    message: ChatMessage,
    isMyMessage: Boolean,
    conversationChatType: Int,
    modifier: Modifier = Modifier,
    isHighlighted: Boolean = false,
    isMultiSelectMode: Boolean = false,
    onSelectionToggle: (() -> Unit)? = null,
    onMultiSelect: (() -> Unit)? = null,
    onImageClick: (String) -> Unit = {},
    onAvatarClick: (String, String, Int) -> Unit = { _, _, _ -> },
    onAvatarLongClick: (String, String) -> Unit = { _, _ -> },
    onAddExpression: (String) -> Unit = {},
    onQuote: (String, String) -> Unit = { _, _ -> },
    onForward: (ChatMessage) -> Unit = {},
    onRecall: (String) -> Unit = {},
    onEdit: (ChatMessage) -> Unit = {},
    onBlockUser: (String, String, String?) -> Unit = { _, _, _ -> },
    onSpeechToText: (ChatMessage) -> Unit = {},
    speechTranscript: String? = null,
    isSpeechTranscriptionLoading: Boolean = false,
    speechTranscriptionError: String? = null,
    onPlusOne: (ChatMessage) -> Unit = {},
    onQuoteMessageClick: (String) -> Unit = {},
    memberPermission: Int? = null,
    groupOwnerId: String? = null,
    groupAdminIds: List<String> = emptyList(),
    isCollapsed: Boolean = false,
    onToggleCollapse: (() -> Unit)? = null,
    isStreaming: Boolean = false,
    enableContextMenu: Boolean = true,
    /** 是否启用消息滑动操作（可在设置中关闭，保留旧参数名以兼容引用设置） */
    enableSwipeToQuote: Boolean = true,
    swipeToQuoteDirection: SwipeToQuoteDirection = SwipeToQuoteDirection.BOTH,
    swipeMessageAction: SwipeMessageAction = SwipeMessageAction.QUOTE,
    /** 点击 .splitfiles 分块清单文件的回调 */
    onSplitFileClick: (String, String) -> Unit = { _, _ -> }
) {
    val context = LocalContext.current
    val formattedTimestamp = remember(message.sendTime) { formatTimestamp(message.sendTime) }
    val coroutineScope = rememberCoroutineScope()
    val clipboardManager = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
    var showMessageDropdown by remember(message.msgId) { mutableStateOf(false) }

    var showFreeCopyDialog by remember { mutableStateOf(false) }
    var freeCopyText by remember { mutableStateOf("") }
    val favoriteMessage: () -> Unit = {
        coroutineScope.launch {
            val result = withContext(Dispatchers.IO) {
                FavoriteMessageStore.saveMessage(message)
            }
            Toast.makeText(
                context,
                if (result.isSuccess) "已收藏" else "收藏失败：${result.exceptionOrNull()?.message ?: "未知错误"}",
                Toast.LENGTH_SHORT
            ).show()
        }
    }
    val openHtmlInInternalBrowser: () -> Unit = remember(message.msgId, message.content.text) {
        {
            val html = message.content.text
            if (!html.isNullOrBlank()) {
                WebViewActivity.startHtml(
                    context = context,
                    html = html,
                    title = "HTML消息",
                    baseUrl = "https://www.yhchat.com/"
                )
            }
        }
    }
    val messageOperationText = remember(message.contentType, message.content) {
        message.content.operationText(message.contentType)
    }
    val translationSource = remember(message.contentType, message.content) { message.translationSource() }
    var showTranslation by remember(message.msgId, message.contentType, translationSource) { mutableStateOf(false) }
    val translateMessage: (() -> Unit)? = if (translationSource != null && !isStreaming) {
        { showTranslation = true }
    } else null
    val copyAllMessage: () -> Unit = {
        if (messageOperationText.isNotBlank()) {
            val clip = android.content.ClipData.newPlainText("message", messageOperationText)
            clipboardManager.setPrimaryClip(clip)
            Toast.makeText(context, "已复制全部", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(context, "此消息没有可复制内容", Toast.LENGTH_SHORT).show()
        }
    }
    val quoteMessage: () -> Unit = {
        val quotedText = "${
            message.sender.name
        } : ${messageOperationText.ifBlank { "[${message.contentType.messageTypeLabel()}]" }}"
        onQuote(message.msgId, quotedText)
    }
    val externalShareMessage: () -> Unit = {
        ExternalShareUtils.shareMessage(context, message)
    }
    val addExpressionAction: (() -> Unit)? = if (message.contentType == 7) {
        {
            val expressionId = message.content.expressionId
            if (!expressionId.isNullOrEmpty()) {
                onAddExpression(expressionId)
            } else {
                Toast.makeText(context, "无法获取表情ID", Toast.LENGTH_SHORT).show()
            }
        }
    } else {

        null
    }
    val saveAudioAction: (() -> Unit)? = if (message.contentType == 11 && !message.content.audioUrl.isNullOrBlank()) {
        {
            val audioUrl = message.content.audioUrl
            if (!audioUrl.isNullOrBlank()) {
                coroutineScope.launch {
                    val saved = saveVoiceToSavedAudios(context, audioUrl)
                    Toast.makeText(
                        context,
                        if (saved) "已保存语音" else "保存失败",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }
    } else {
        null
    }
    val addToPlaylistAction: (() -> Unit)? = if (message.contentType == 11 && !message.content.audioUrl.isNullOrBlank()) {
        {
            val audioUrl = message.content.audioUrl!!
            val senderName = message.sender.name
            val dur = message.content.audioTime ?: 0L
            val durMs = if (dur > 600L) dur else dur * 1000L
            val displayTitle = if (senderName.isNotBlank()) "$senderName 的语音" else "语音消息"
            coroutineScope.launch {
                appendToAutoQueue(context, displayTitle, audioUrl, "CHAT", durMs)
                Toast.makeText(context, "已加入播放列表", Toast.LENGTH_SHORT).show()
            }
        }
    } else {
        null
    }
    val speechToTextAction: (() -> Unit)? = if (message.contentType == 11 && message.msgId.isNotBlank()) {
        {
            onSpeechToText(message)
        }
    } else {
        null
    }
    val canEditMessage = isMyMessage && message.contentType in listOf(1, 3, 8, 14)
    val showRecall = when (conversationChatType) {
        2 -> true
        1, 3 -> isMyMessage
        else -> false
    }
    val showCustomActionContainer = rememberMessageActionMenuLauncher(
        enabled = !isMultiSelectMode,
        onCopyAll = copyAllMessage,
        onTranslate = translateMessage,
        onFreeCopy = if (message.contentType in listOf(1, 3, 8, 14) && messageOperationText.isNotBlank()) {
            {
                freeCopyText = messageOperationText
                showFreeCopyDialog = true
            }
        } else null,
        onQuote = quoteMessage,
        onForward = { onForward(message) },
        onEdit = if (canEditMessage) {
            { onEdit(message) }
        } else null,
        onDelete = if (showRecall) {
            { onRecall(message.msgId) }
        } else null,
        onPlusOne = { onPlusOne(message) },
        onFavorite = favoriteMessage,
        onMultiSelect = onMultiSelect,
        onOpenInInternalBrowser = if (message.contentType == 8) openHtmlInInternalBrowser else null,
        onAddExpression = addExpressionAction,
        onBlockUser = if (!isMyMessage) {
            { onBlockUser(message.sender.chatId, message.sender.name, message.sender.avatarUrl) }
        } else null,
        onSaveAudio = saveAudioAction,
        onSpeechToText = speechToTextAction,
        onExternalShare = externalShareMessage
    )
    val openMessageActions: () -> Unit = {
        if (!isMultiSelectMode) {
            if (enableContextMenu) {
                showMessageDropdown = true
            } else {
                showCustomActionContainer()
            }
        }
    }
    LaunchedEffect(isMultiSelectMode, enableContextMenu) {
        if (isMultiSelectMode || !enableContextMenu) showMessageDropdown = false
    }

    // 滑动编辑与菜单共用编辑资格，只处理自己发送的可编辑消息。
    val swipeActionEnabled = enableSwipeToQuote &&
        (swipeMessageAction != SwipeMessageAction.EDIT || canEditMessage)
    val swipeOffsetX = remember(message.msgId) { Animatable(0f) }
    val currentSwipeAction by rememberUpdatedState<(SwipeMessageAction) -> Unit> { gestureAction ->
        if (gestureAction == swipeMessageAction && swipeActionEnabled && !isMultiSelectMode) {
            when (gestureAction) {
                SwipeMessageAction.QUOTE -> quoteMessage()
                SwipeMessageAction.EDIT -> onEdit(message)
            }
        }
    }
    // 关闭手势或切换方向、动作时复位。
    LaunchedEffect(message.msgId, isMultiSelectMode, swipeActionEnabled, swipeToQuoteDirection, swipeMessageAction) {
        if (swipeOffsetX.value != 0f) swipeOffsetX.snapTo(0f)
    }

    if (message.msgDeleteTime != null) {
        RecallMessageItem(message = message, modifier = modifier)
        return
    }

    if (message.contentType == 9) {
        TipMessageItem(message = message, modifier = modifier)
        return
    }

    var tagsExpanded by remember(message.msgId) { mutableStateOf(false) }

    // 滑动引用的阈值：露出约 72dp 的引用动作区即视为触发。
    val swipeRevealPx = with(androidx.compose.ui.platform.LocalDensity.current) { 72.dp.toPx() }
    val swipeTriggerPx = swipeRevealPx * 0.6f

    val swipeHitTargets = remember(message.msgId) { MessageSwipeHitTargets() }
    Box(modifier = modifier.fillMaxWidth()
        .onGloballyPositioned { swipeHitTargets.root = it }
        .pointerInput(message.msgId, isMultiSelectMode, swipeActionEnabled, swipeToQuoteDirection, swipeMessageAction, swipeRevealPx) {
            if (isMultiSelectMode || !swipeActionEnabled) return@pointerInput
            awaitEachGesture {
                // Observe after child scroll/selection handlers. A code block owns
                // its entire drag, including at its horizontal scroll boundaries.
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Final)
                if (!swipeHitTargets.contains(down.position)) return@awaitEachGesture
                var totalX = 0f
                var totalY = 0f
                var dragging = false
                var released = false
                var dragOffset = 0f
                val minOffset = if (swipeToQuoteDirection == SwipeToQuoteDirection.RIGHT) 0f else -swipeRevealPx
                val maxOffset = if (swipeToQuoteDirection == SwipeToQuoteDirection.LEFT) 0f else swipeRevealPx
                try {
                    while (true) {
                        // Once claimed, consume before descendants and keep tracking outside the hit regions.
                        val event = awaitPointerEvent(if (dragging) PointerEventPass.Initial else PointerEventPass.Final)
                        if (event.changes.size != 1) break
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) {
                            released = dragging && !change.isConsumed
                            if (dragging) change.consume()
                            break
                        }
                        if (change.isConsumed) break
                        val delta = change.position - change.previousPosition
                        if (!dragging) {
                            totalX += delta.x
                            totalY += delta.y
                            if (kotlin.math.abs(totalY) > viewConfiguration.touchSlop) break
                            if (kotlin.math.abs(totalX) <= viewConfiguration.touchSlop) continue
                            // Reject the whole gesture before consuming a disabled direction.
                            if (!swipeToQuoteDirection.allows(totalX)) break
                            dragging = true
                            dragOffset = (totalX - kotlin.math.sign(totalX) * viewConfiguration.touchSlop)
                                .coerceIn(minOffset, maxOffset)
                        } else {
                            dragOffset = (dragOffset + delta.x).coerceIn(minOffset, maxOffset)
                        }
                        change.consume()
                        coroutineScope.launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
                            swipeOffsetX.snapTo(dragOffset)
                        }
                    }
                } finally {
                    if (dragging) {
                        val triggered = released && kotlin.math.abs(dragOffset) >= swipeTriggerPx
                        coroutineScope.launch {
                            swipeOffsetX.animateTo(0f, tween(180))
                            if (triggered) currentSwipeAction(swipeMessageAction)
                        }
                    }
                }
            }
        }
    ) {
        // 引用提示层不绘制整行背景，静止时完全不可见。
        Box(
            modifier = Modifier
                .matchParentSize()
                .graphicsLayer {
                    alpha = if (swipeActionEnabled && !isMultiSelectMode) {
                        (kotlin.math.abs(swipeOffsetX.value) / swipeRevealPx).coerceIn(0f, 1f)
                    } else 0f
                }
                .padding(horizontal = 16.dp),
            contentAlignment = if (swipeOffsetX.value > 0f) Alignment.CenterStart else Alignment.CenterEnd
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = if (swipeMessageAction == SwipeMessageAction.EDIT) Icons.Default.Edit else Icons.Default.FormatQuote,
                    contentDescription = swipeMessageAction.label,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = swipeMessageAction.label,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }

        // 上层：消息本体，跟随水平手势位移。
        Row(
            modifier = Modifier
                .fillMaxWidth()
                // Only the visual layer moves; the outer gesture coordinates remain stationary.
                .graphicsLayer { translationX = swipeOffsetX.value }
                .then(
                    if (isHighlighted) Modifier.background(
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.15f),
                        RoundedCornerShape(8.dp)
                    ) else Modifier
                )
                .then(
                    if (isMultiSelectMode) {
                        Modifier.combinedClickable(onClick = { onSelectionToggle?.invoke() })
                    } else {
                        Modifier
                    }
                )
                .padding(end = if (isMyMessage) 8.dp else 0.dp, start = if (isMyMessage) 0.dp else 8.dp),
        horizontalArrangement = if (isMyMessage) Arrangement.End else Arrangement.Start
    ) {
        if (!isMyMessage) {
            AsyncImage(
                model = ImageUtils.createAvatarImageRequest(
                    context = LocalContext.current,
                    url = message.sender.avatarUrl
                ),
                contentDescription = message.sender.name,
                modifier = Modifier
                    .size(40.dp)
                    .onGloballyPositioned { swipeHitTargets.avatar = it }
                    .clip(CircleShape)
                    .combinedClickable(
                        onClick = { onAvatarClick(message.sender.chatId, message.sender.name, message.sender.chatType) },
                        onLongClick = { onAvatarLongClick(message.sender.chatId, message.sender.name) }
                    ),
                contentScale = ContentScale.Crop
            )
            Spacer(modifier = Modifier.width(8.dp))
        }

        Column(
            modifier = Modifier
                .weight(1f, fill = false)
                .then(
                    // 只有图片类型消息限制最大宽度
                    if (message.contentType == 2 || message.contentType == 4 || message.contentType == 6) {
                        Modifier.widthIn(max = 280.dp)
                    } else {
                        Modifier
                    }
                ),
            horizontalAlignment = if (isMyMessage) Alignment.End else Alignment.Start
        ) {
            SenderNameAndTags(
                message = message,
                isMyMessage = isMyMessage,
                conversationChatType = conversationChatType,
                tagsExpanded = tagsExpanded,
                onToggleExpand = { tagsExpanded = !tagsExpanded },
                memberPermission = memberPermission,
                groupOwnerId = groupOwnerId,
                groupAdminIds = groupAdminIds,
                modifier = Modifier.onGloballyPositioned { swipeHitTargets.nameAndTags = it }
            )

            val command = message.cmd
            if (command != null && command.name.isNotEmpty()) {
                Text(
                    text = "/${command.name}",
                    style = MaterialTheme.typography.labelSmall,
                    color = chatWallpaperTextColor(MaterialTheme.colorScheme.onSurfaceVariant),
                    modifier = Modifier.onGloballyPositioned { swipeHitTargets.command = it }
                        .padding(horizontal = 4.dp, vertical = 2.dp).chatWallpaperLabel()
                )
            }

            val bubbleShape = remember(isMyMessage) { MessageBubbleShape(isMyMessage) }
            val bubbleColor = com.yhchat.canary.ui.chat.chatBubbleBackground(isMyMessage)
            val bubbleContentColor = com.yhchat.canary.ui.chat.chatBubbleContentColor(isMyMessage)

            Box(modifier = Modifier.wrapContentWidth().onGloballyPositioned { swipeHitTargets.bubble = it }) {
                Surface(
                    modifier = Modifier
                        .wrapContentWidth()
                        .then(
                            if (!isMyMessage) {
                                Modifier.border(
                                    width = 1.dp,
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                                    shape = bubbleShape
                                )
                            } else {
                                Modifier
                            }
                        )
                        .clip(bubbleShape)
                        .combinedClickable(
                            enabled = !isMultiSelectMode,
                            onClickLabel = if (enableContextMenu) "消息操作" else null,
                            onClick = { if (enableContextMenu) openMessageActions() },
                            onLongClickLabel = "消息操作",
                            onLongClick = if (message.contentType == 6) null else openMessageActions
                        ),
                    color = bubbleColor,
                    contentColor = bubbleContentColor,
                    shape = bubbleShape,
                    shadowElevation = if (isMyMessage) 0.dp else 1.dp
                ) {
                    if (isCollapsed && onToggleCollapse != null) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            val textColor = bubbleContentColor

                            val htmlPreviewShown = message.contentType == 8 && !message.content.text.isNullOrBlank()

                            if (htmlPreviewShown) {
                                HtmlCollapsedPreview(
                                    html = message.content.text.orEmpty(),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            } else {
                                message.content.text?.let { previewText ->
                                    Text(
                                        text = previewText.take(200) + if (previewText.length > 200) "..." else "",
                                        color = textColor,
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 3,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }

                            Text(
                                text = "消息过长（${message.content.text?.length ?: 0}字），点击展开",
                                style = MaterialTheme.typography.labelMedium,
                                color = com.yhchat.canary.ui.chat.chatBubbleLinkColor(isMyMessage),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(role = Role.Button, onClick = onToggleCollapse)
                                    .padding(top = 6.dp, bottom = 2.dp)
                            )
                        }
                    } else {
                        MessageContentView(
                            message = message,
                            content = message.content,
                            contentType = message.contentType,
                            isMyMessage = isMyMessage,
                            conversationChatType = conversationChatType,
                            modifier = Modifier.padding(12.dp),
                            onImageClick = { imageUrl -> onImageClick(imageUrl) },
                            onLongClick = openMessageActions,
                            onTranslate = translateMessage,
                            onQuoteMessageClick = onQuoteMessageClick,
                            onQuote = onQuote,
                            onEdit = onEdit,
                            onRecall = onRecall,
                            onPlusOne = onPlusOne,
                            onForward = onForward,
                            onFavorite = { _ -> favoriteMessage() },
                            onMultiSelect = onMultiSelect,
                            isStreaming = isStreaming,
                            onSplitFileClick = onSplitFileClick,
                            // 文章卡片单击打开详情；气泡空白区域仍由父级打开操作菜单。
                            onMessageClick = null,
                            enablePostPreview = !isMultiSelectMode
                        )
                    }
                }

                if (isMultiSelectMode) {
                    // 覆盖内容的交互区域，避免图片、链接等子控件抢走多选点击。
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .clip(bubbleShape)
                            .combinedClickable(
                                onClickLabel = "选择消息",
                                onClick = { onSelectionToggle?.invoke() }
                            )
                    )
                }

                MessageContextMenu(
                    expanded = showMessageDropdown && enableContextMenu && !isMultiSelectMode,
                    message = message,
                    showRecall = showRecall,
                    onDismiss = { showMessageDropdown = false },
                    onCopyAll = copyAllMessage,
                    onTranslate = translateMessage,
                    onFreeCopy = {
                        freeCopyText = messageOperationText
                        showFreeCopyDialog = true
                    },
                    onQuote = quoteMessage,
                    onForward = { onForward(message) },
                    onRecall = { onRecall(message.msgId) },
                    onEdit = if (canEditMessage) {
                        { onEdit(message) }
                    } else null,
                    onAddExpression = addExpressionAction,
                    onBlockUser = if (!isMyMessage) {
                        { onBlockUser(message.sender.chatId, message.sender.name, message.sender.avatarUrl) }
                    } else null,
                    onSaveAudio = saveAudioAction,
                    onAddToPlaylist = addToPlaylistAction,
                    onSpeechToText = speechToTextAction,
                    onPlusOne = { onPlusOne(message) },
                    onFavorite = favoriteMessage,
                    onMultiSelect = onMultiSelect,
                    onOpenInInternalBrowser = if (message.contentType == 8) openHtmlInInternalBrowser else null,
                    onExternalShare = externalShareMessage
                )
            }

            if (speechTranscript != null || isSpeechTranscriptionLoading || speechTranscriptionError != null) {
                Surface(
                    modifier = Modifier
                        .padding(top = 4.dp)
                        .widthIn(max = 320.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.82f),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                        if (!speechTranscript.isNullOrBlank()) {
                            androidx.compose.foundation.text.selection.SelectionContainer {
                                Text(
                                    text = speechTranscript,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        if (speechTranscriptionError != null) {
                            Text(
                                text = "转文字失败：$speechTranscriptionError",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        } else if (isSpeechTranscriptionLoading) {
                            Text(
                                text = "正在转文字…",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        }
                    }
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.onGloballyPositioned { swipeHitTargets.footer = it }
                    .padding(horizontal = 4.dp, vertical = 2.dp).chatWallpaperLabel()
            ) {
                Text(
                    text = formattedTimestamp,
                    style = MaterialTheme.typography.labelSmall,
                    color = chatWallpaperTextColor(MaterialTheme.colorScheme.onSurfaceVariant)
                )

                if ((message.editTime ?: 0L) > 0) {
                    var showEditHistory by remember { mutableStateOf(false) }

                    Row(
                        modifier = Modifier.combinedClickable(onClick = { showEditHistory = true }),
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "已编辑",
                            style = MaterialTheme.typography.labelSmall,
                            color = chatWallpaperTextColor(MaterialTheme.colorScheme.primary)
                        )
                        Icon(
                            imageVector = Icons.Default.Edit,
                            contentDescription = "查看编辑历史",
                            tint = chatWallpaperTextColor(MaterialTheme.colorScheme.primary),
                            modifier = Modifier.size(12.dp)
                        )
                    }

                    if (showEditHistory) {
                        EditHistoryDialog(
                            message = message,
                            onDismiss = { showEditHistory = false }
                        )
                    }
                }
            }
        }

        if (isMyMessage) {
            Spacer(modifier = Modifier.width(8.dp))

            // 使用所选本地资源与其保存的比例，框向外绘制但不改变聊天头像占位。
            val showAvatarFrame by rememberBooleanPreference(
                preferencesName = "display_settings",
                key = AvatarFramePrefsKey,
                defaultValue = true
            )
            FramedAvatar(
                avatarSize = 40.dp,
                showFrame = showAvatarFrame,
                reserveFrameSpace = false,
                modifier = Modifier.onGloballyPositioned { swipeHitTargets.avatar = it }.combinedClickable(
                    onClick = { onAvatarClick(message.sender.chatId, message.sender.name, message.sender.chatType) },
                    onLongClick = { onAvatarLongClick(message.sender.chatId, message.sender.name) }
                )
            ) {
                AsyncImage(
                    model = ImageUtils.createAvatarImageRequest(
                        context = LocalContext.current,
                        url = message.sender.avatarUrl
                    ),
                    contentDescription = "我",
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape),
                    contentScale = ContentScale.Crop
                )
            }
        }
        }
    }


    if (showTranslation && translationSource != null) {
        MessageTranslationSheet(
            source = translationSource,
            html = message.contentType == 8,
            onDismiss = { showTranslation = false }
        )
    }
    if (showFreeCopyDialog) {
        AlertDialog(
            onDismissRequest = { showFreeCopyDialog = false },
            title = { Text("自由复制") },
            text = {
                OutlinedTextField(
                    value = freeCopyText,
                    onValueChange = { freeCopyText = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("内容") },
                    singleLine = false
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val clip = android.content.ClipData.newPlainText("message", freeCopyText)
                        clipboardManager.setPrimaryClip(clip)
                        Toast.makeText(context, "已复制", Toast.LENGTH_SHORT).show()
                        showFreeCopyDialog = false
                    }
                ) { Text("复制") }
            },
            dismissButton = {
                TextButton(onClick = { showFreeCopyDialog = false }) { Text("取消") }
            }
        )
    }
}

@Composable
fun RecallMessageItem(
    message: ChatMessage,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center
    ) {
        Text(
            text = message.msgDeleteTime?.takeIf { it > 0 }?.let {
                "${message.sender.name} 在 ${formatRecallTime(it)} 撤回了一条消息"
            } ?: "${message.sender.name} 撤回了一条消息",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .widthIn(max = 280.dp)
                .background(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (LocalChatWallpaper.current) 0.96f else 0.7f),
                    shape = RoundedCornerShape(16.dp)
                )
                .padding(horizontal = 16.dp, vertical = 8.dp)
        )
    }
}

@Composable
fun TipMessageItem(
    message: ChatMessage,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center
    ) {
        Text(
            text = message.content.text ?: "系统提示",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .widthIn(max = 280.dp)
                .background(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (LocalChatWallpaper.current) 0.96f else 0.7f),
                    shape = RoundedCornerShape(16.dp)
                )
                .padding(horizontal = 16.dp, vertical = 8.dp)
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SenderNameAndTags(
    message: ChatMessage,
    isMyMessage: Boolean,
    conversationChatType: Int,
    tagsExpanded: Boolean,
    onToggleExpand: () -> Unit,
    memberPermission: Int? = null,
    groupOwnerId: String? = null,
    groupAdminIds: List<String> = emptyList(),
    modifier: Modifier = Modifier
) {
    val showOwnerBadge by rememberBooleanPreference("layout_settings", "chat_show_owner_badge", true)
    val showAdminBadge by rememberBooleanPreference("layout_settings", "chat_show_admin_badge", true)
    val showMemberTags by rememberBooleanPreference("layout_settings", "chat_show_member_tags", true)
    val shouldHideTagsForPrivateChat = conversationChatType == 1

    val tags = message.sender.tag ?: emptyList()
    val hasMultipleTags = tags.size > 1
    val resolvedMemberPermission = if (shouldHideTagsForPrivateChat) {
        null
    } else {
        resolveMemberPermission(
            senderChatId = message.sender.chatId,
            memberPermission = memberPermission,
            groupOwnerId = groupOwnerId,
            groupAdminIds = groupAdminIds
        )
    }

    Column(
        modifier = modifier
            .wrapContentWidth()
            .padding(horizontal = 4.dp, vertical = 2.dp),
        horizontalAlignment = if (isMyMessage) Alignment.End else Alignment.Start
    ) {
        Row(
            modifier = Modifier.wrapContentWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = if (isMyMessage)
                Arrangement.spacedBy(6.dp, Alignment.End)
            else
                Arrangement.spacedBy(6.dp, Alignment.Start)
        ) {
            Text(
                text = message.sender.name,
                style = MaterialTheme.typography.labelSmall,
                color = chatWallpaperTextColor(MaterialTheme.colorScheme.onSurfaceVariant),
                modifier = Modifier.chatWallpaperLabel(),
                fontWeight = FontWeight.Medium
            )

            if (message.sender.chatType == 3) {
                Surface(
                    shape = RoundedCornerShape(4.dp),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Text(
                        text = "机器人",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }

            when (resolvedMemberPermission) {
                100 -> if (showOwnerBadge) {
                    Surface(
                        shape = RoundedCornerShape(4.dp),
                        color = Color(0xFFFF9800)
                    ) {
                        Text(
                            text = "群主",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                2 -> if (showAdminBadge) {
                    Surface(
                        shape = RoundedCornerShape(4.dp),
                        color = Color(0xFF2196F3)
                    ) {
                        Text(
                            text = "管理员",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            if (showMemberTags && !shouldHideTagsForPrivateChat) {
                tags.take(1).forEach { tag ->
                    Surface(
                        shape = RoundedCornerShape(4.dp),
                        color = parseTagColor(tag.color)
                    ) {
                        Text(
                            text = tag.text,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }

                if (hasMultipleTags) {
                    IconButton(
                        onClick = onToggleExpand,
                        modifier = Modifier.size(20.dp)
                    ) {
                        Icon(
                            imageVector = if (tagsExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                            contentDescription = if (tagsExpanded) "收起标签" else "展开标签",
                            tint = chatWallpaperTextColor(MaterialTheme.colorScheme.onSurfaceVariant),
                            modifier = Modifier.chatWallpaperLabel().size(16.dp)
                        )
                    }
                }
            }
        }

        if (showMemberTags && !shouldHideTagsForPrivateChat && tagsExpanded && tags.size > 1) {
            Spacer(modifier = Modifier.height(4.dp))
            FlowRow(
                modifier = Modifier.wrapContentWidth(),
                horizontalArrangement = if (isMyMessage)
                    Arrangement.spacedBy(6.dp, Alignment.End)
                else
                    Arrangement.spacedBy(6.dp, Alignment.Start),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                tags.drop(1).forEach { tag ->
                    Surface(
                        shape = RoundedCornerShape(4.dp),
                        color = parseTagColor(tag.color)
                    ) {
                        Text(
                            text = tag.text,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }
        }
    }
}

fun Modifier.passThroughLongPress(onLongClick: () -> Unit): Modifier = composed {
    pointerInput(onLongClick) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val longPress = awaitLongPressOrCancellation(down.id)
            if (longPress != null) {
                onLongClick()
                waitForUpOrCancellation()
            }
        }
    }
}

private fun com.yhchat.canary.data.model.MessageContent.operationText(contentType: Int): String {
    return when (contentType) {
        2 -> listOfNotNull(text, imageUrl).joinToString("\n").ifBlank { imageUrl.orEmpty() }
        4 -> listOfNotNull(
            fileName?.let { "文件：$it" },
            fileSize?.let { "大小：${formatFileSize(it)}" },
            fileUrl
        ).joinToString("\n")
        6 -> listOfNotNull(
            postTitle?.let { "文章：$it" },
            postContent,
            postId?.let { "postId: $it" }
        ).joinToString("\n")
        7 -> listOfNotNull(
            text,
            imageUrl,
            stickerUrl,
            expressionId?.let { "expressionId: $it" },
            stickerItemId?.let { "stickerItemId: $it" },
            stickerPackId?.let { "stickerPackId: $it" }
        ).joinToString("\n")
        10 -> videoUrl.orEmpty()
        11 -> listOfNotNull(
            audioUrl,
            audioTime?.let { "时长：${formatAudioDuration(it)}" }
        ).joinToString("\n")
        13 -> listOfNotNull(callText, callStatusText).joinToString("\n").ifBlank { "语音通话" }
        else -> listOfNotNull(
            text,
            imageUrl,
            fileUrl,
            videoUrl,
            audioUrl,
            postTitle,
            postContent,
            stickerUrl
        ).joinToString("\n")
    }
}

private fun Int.messageTypeLabel(): String {
    return when (this) {
        2 -> "图片消息"
        4 -> "文件消息"
        5 -> "表单消息"
        6 -> "文章消息"
        7 -> "表情消息"
        10 -> "视频消息"
        11 -> "语音消息"
        14 -> "A2UI消息"
        else -> "消息"
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AnimatedMessageItem(
    message: ChatMessage,
    isMyMessage: Boolean,
    conversationChatType: Int,
    modifier: Modifier = Modifier,
    enableAnimations: Boolean = true,
    animateSentMessage: Boolean = false,
    isHighlighted: Boolean = false,
    isMultiSelectMode: Boolean = false,
    isSelected: Boolean = false,
    onSelectionToggle: ((String) -> Unit)? = null,
    onMultiSelect: (() -> Unit)? = null,
    onImageClick: (String) -> Unit = {},
    onAvatarClick: (String, String, Int) -> Unit = { _, _, _ -> },
    onAvatarLongClick: (String, String) -> Unit = { _, _ -> },
    onAddExpression: (String) -> Unit = {},
    onQuote: (String, String) -> Unit = { _, _ -> },
    onForward: (ChatMessage) -> Unit = {},
    onRecall: (String) -> Unit = {},
    onEdit: (ChatMessage) -> Unit = {},
    onBlockUser: (String, String, String?) -> Unit = { _, _, _ -> },
    onSpeechToText: (ChatMessage) -> Unit = {},
    speechTranscript: String? = null,
    isSpeechTranscriptionLoading: Boolean = false,
    speechTranscriptionError: String? = null,
    onPlusOne: (ChatMessage) -> Unit = {},
    onQuoteMessageClick: (String) -> Unit = {},
    memberPermission: Int? = null,
    groupOwnerId: String? = null,
    groupAdminIds: List<String> = emptyList(),
    isCollapsed: Boolean = false,
    onToggleCollapse: (() -> Unit)? = null,
    isStreaming: Boolean = false,
    enableContextMenu: Boolean = true,
    /** 是否启用消息滑动操作（可在设置中关闭，保留旧参数名以兼容引用设置） */
    enableSwipeToQuote: Boolean = true,
    swipeToQuoteDirection: SwipeToQuoteDirection = SwipeToQuoteDirection.BOTH,
    swipeMessageAction: SwipeMessageAction = SwipeMessageAction.QUOTE,
    /** 点击 .splitfiles 分块清单文件的回调 */
    onSplitFileClick: (String, String) -> Unit = { _, _ -> }
) {
    // A late send receipt can start an entrance even if this row was already composed.
    // Latch it once so consuming the receipt won't interrupt it or replay a WS entrance.
    val liveArrival = remember(message.msgId) { enableAnimations }
    var entered by rememberSaveable(message.msgId) { mutableStateOf(false) }
    val animateInsertion = liveArrival || animateSentMessage || entered
    val visibility = remember(message.msgId, animateInsertion) {
        MutableTransitionState(!animateInsertion || entered).apply { targetState = true }
    }
    if (animateInsertion && !entered) SideEffect { entered = true }

    AnimatedVisibility(
        visibleState = visibility,
        // Grow the actual measured row from its bottom edge. In the reversed
        // list this moves older messages up continuously as room is created.
        enter = if (animateInsertion) expandVertically(
            expandFrom = Alignment.Bottom,
            animationSpec = tween(durationMillis = 250, easing = FastOutSlowInEasing)
        ) else EnterTransition.None,
        exit = ExitTransition.None,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (isMultiSelectMode) Modifier.combinedClickable(onClick = { onSelectionToggle?.invoke(message.msgId) }) else Modifier),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isMultiSelectMode) {
                Checkbox(
                    checked = isSelected,
                    onCheckedChange = { onSelectionToggle?.invoke(message.msgId) },
                    modifier = Modifier
                        .padding(start = 4.dp, end = 4.dp)
                        .size(36.dp)
                )
            }

            Box(modifier = if (isMultiSelectMode) Modifier.weight(1f) else Modifier.fillMaxWidth()) {
                MessageItem(
                    message = message,
                    isMyMessage = isMyMessage,
                    conversationChatType = conversationChatType,
                    modifier = Modifier.fillMaxWidth(),
                    isHighlighted = isHighlighted,
                    isMultiSelectMode = isMultiSelectMode,
                    onSelectionToggle = { onSelectionToggle?.invoke(message.msgId) },
                    onMultiSelect = onMultiSelect,
                    onImageClick = onImageClick,
                    onAvatarClick = onAvatarClick,
                    onAvatarLongClick = onAvatarLongClick,
                    onAddExpression = onAddExpression,
                    onQuote = onQuote,
                    onForward = onForward,
                    onRecall = onRecall,
                    onEdit = onEdit,
                    onBlockUser = onBlockUser,
                    onSpeechToText = onSpeechToText,
                    speechTranscript = speechTranscript,
                    isSpeechTranscriptionLoading = isSpeechTranscriptionLoading,
                    speechTranscriptionError = speechTranscriptionError,
                    onPlusOne = onPlusOne,
                    onQuoteMessageClick = onQuoteMessageClick,
                    memberPermission = memberPermission,
                    groupOwnerId = groupOwnerId,
                    groupAdminIds = groupAdminIds,
                    isCollapsed = isCollapsed,
                    onToggleCollapse = onToggleCollapse,
                    isStreaming = isStreaming,
                    enableContextMenu = enableContextMenu,
                    enableSwipeToQuote = enableSwipeToQuote,
                    swipeToQuoteDirection = swipeToQuoteDirection,
                    swipeMessageAction = swipeMessageAction,
                    onSplitFileClick = onSplitFileClick,
                )
            }
        }
    }
}

@Composable
private fun HtmlCollapsedPreview(
    html: String,
    modifier: Modifier = Modifier
) {
    // 折叠预览只展示纯文本开头部分：
    // 之前这里会直接把整条 HTML 交给 AdvancedHtmlRenderer 渲染，
    // 超长 HTML（例如粘贴的整个网页）会产生海量节点，导致 OOM/栈溢出而闪退。
    val previewText = remember(html) {
        htmlToPlainText(html, HTML_COLLAPSED_PREVIEW_RAW_LIMIT).ifBlank { "HTML 消息" }
    }
    Text(
        text = previewText.take(200) + if (previewText.length > 200) "..." else "",
        color = MaterialTheme.colorScheme.onSurface,
        style = MaterialTheme.typography.bodyMedium,
        maxLines = 3,
        modifier = modifier.fillMaxWidth()
    )
}

private fun resolveMemberPermission(
    senderChatId: String,
    memberPermission: Int?,
    groupOwnerId: String?,
    groupAdminIds: List<String>
): Int? {
    if (memberPermission != null) return memberPermission
    if (groupOwnerId != null && senderChatId == groupOwnerId) return 100
    if (groupAdminIds.contains(senderChatId)) return 2
    return null
}

fun formatTimestamp(timestamp: Long): String {
    val date = Date(timestamp)
    val now = Date()

    val nowCalendar = Calendar.getInstance().apply { time = now }
    val msgCalendar = Calendar.getInstance().apply { time = date }

    val todayCalendar = Calendar.getInstance().apply {
        time = now
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }

    val isSameYear = nowCalendar.get(Calendar.YEAR) == msgCalendar.get(Calendar.YEAR)

    return when {
        date.after(todayCalendar.time) -> SimpleDateFormat("HH:mm", Locale.getDefault()).format(date)
        date.after(Date(todayCalendar.timeInMillis - 86400000)) -> "昨天 " + SimpleDateFormat("HH:mm", Locale.getDefault()).format(date)
        isSameYear -> SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(date)
        else -> SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(date)
    }
}

fun formatRecallTime(timestamp: Long): String {
    val date = Date(timestamp)
    return SimpleDateFormat("HH:mm", Locale.getDefault()).format(date)
}

fun parseTagColor(colorString: String): Color {
    return try {
        val cleanColor = colorString.trim()
        if (cleanColor.startsWith("#")) {
            val hex = cleanColor.substring(1)
            when (hex.length) {
                6 -> {
                    val rgb = hex.toLong(16)
                    Color(
                        red = ((rgb shr 16) and 0xFF) / 255f,
                        green = ((rgb shr 8) and 0xFF) / 255f,
                        blue = (rgb and 0xFF) / 255f
                    )
                }
                8 -> {
                    val argb = hex.toLong(16)
                    Color(
                        red = ((argb shr 16) and 0xFF) / 255f,
                        green = ((argb shr 8) and 0xFF) / 255f,
                        blue = (argb and 0xFF) / 255f,
                        alpha = ((argb shr 24) and 0xFF) / 255f
                    )
                }
                else -> Color.Gray
            }
        } else {
            Color.Gray
        }
    } catch (_: Exception) {
        Color.Gray
    }
}
