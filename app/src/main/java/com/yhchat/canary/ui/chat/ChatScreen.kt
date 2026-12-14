package com.yhchat.canary.ui.chat

import android.content.Context
import com.yhchat.canary.messaging.attachmentPreview
import android.content.Intent
import android.graphics.Bitmap
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import com.yhchat.canary.ui.group.GroupInfoActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.paging.LoadState
import androidx.paging.compose.collectAsLazyPagingItems
import com.yhchat.canary.BuildConfig
import com.yhchat.canary.data.api.ApiClient
import com.yhchat.canary.data.di.RepositoryFactory
import com.yhchat.canary.data.model.ChatMessage
import com.yhchat.canary.ui.bot.BotDetailActivity
import com.yhchat.canary.ui.chat.ChatComponents.*
import com.yhchat.canary.ui.share.SendToChatActivity
import com.yhchat.canary.ui.share.SendToChatContent
import com.yhchat.canary.ui.components.galleryPicture
import com.yhchat.canary.ui.components.ChatInputBar
import com.yhchat.canary.ui.components.ImageViewer
import com.yhchat.canary.ui.components.MultiSelectBottomBar
import com.yhchat.canary.ui.components.VoiceMessageViewModel
import com.yhchat.canary.ui.components.rememberBooleanPreference
import com.yhchat.canary.ui.components.rememberFloatPreference
import com.yhchat.canary.ui.components.rememberIntPreference
import com.yhchat.canary.ui.live.LiveRoomLauncher
import com.yhchat.canary.ui.live.LiveRoomsBottomSheet
import com.yhchat.canary.ui.live.LiveRoomsViewModel
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.util.*
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * 聊天界面
 */
@OptIn(
    ExperimentalFoundationApi::class,
    ExperimentalLayoutApi::class
)
@Composable
fun ChatScreen(
    chatId: String,
    chatType: Int,
    chatName: String,
    userId: String,
    enableAnimations: Boolean = true,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ChatViewModel = viewModel(),
    onAvatarClick: (String, String, Int, Int) -> Unit = { _, _, _, _ -> },  // 添加第4个参数：当前用户权限
    onImagePickerClick: () -> Unit = {},  // 图片选择器点击回调
    onCameraClick: () -> Unit = {},  // 相机点击回调
    onFilePickerClick: () -> Unit = {},  // 文件选择器点击回调
    onVideoPickerClick: () -> Unit = {},  // 视频选择器点击回调
    imageUriToSend: android.net.Uri? = null,  // 待发送的图片URI
    fileUriToSend: android.net.Uri? = null,  // 待发送的文件URI
    videoUriToSend: android.net.Uri? = null,  // 待发送的视频URI
    onImageSent: () -> Unit = {},  // 图片发送完成回调
    onFileSent: () -> Unit = {},  // 文件发送完成回调
    onVideoSent: () -> Unit = {},  // 视频发送完成回调
    // 搜索跳转参数
    searchTargetMsgId: String? = null,  // 搜索目标消息ID
    searchTargetMsgSeq: Long? = null,  // 搜索目标消息序列号
    isLargeScreen: Boolean = false,  // 大屏模式，跳过imePadding避免悬浮键盘跳动
    chatAvatarUrl: String? = null
) {
    val context = LocalContext.current
    val useProvider = viewModel.usesProvider(chatId)
    val groupDetails = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK &&
            result.data?.getStringExtra(GroupInfoActivity.EXTRA_GROUP_ID) == chatId
        ) onBackClick()
    }
    var resolvingPeer by rememberSaveable(chatId) { mutableStateOf(false) }
    if (useProvider && chatType == 1 && resolvingPeer) {
        com.yhchat.oldchat.api.ResolveChatPeer(
            remember(chatId, viewModel) { viewModel.detailAccess(chatId) },
            chatId.substringAfterLast(':').toLong(),
            close = { resolvingPeer = false },
            openUser = { com.yhchat.canary.ui.user.UserDetailActivity.startProvider(context, userId, it) }
        )
    }
    remember(context) { migrateChatBlurSettings(context) }
    val inputBackgroundBlurEnabled by rememberBooleanPreference(
        "layout_settings", "input_background_blur_enabled", false
    )
    val inputBackgroundBlurRadius by rememberFloatPreference(
        "layout_settings", "input_background_blur_radius", 24f
    )
    val inputInnerBlurEnabled by rememberBooleanPreference(
        "layout_settings", "input_inner_blur_enabled", false
    )
    val inputInnerBlurRadius by rememberFloatPreference(
        "layout_settings", "input_inner_blur_radius", 24f
    )
    val backgroundBlurType by com.yhchat.canary.ui.components.rememberStringPreference(
        "layout_settings", "input_background_blur_type", "uniform"
    )
    val backgroundBlurStart by rememberFloatPreference(
        "layout_settings", "chat_background_blur_start", 0.65f
    )
    val wallpaperMonetEnabled by rememberBooleanPreference(
        "layout_settings", "chat_wallpaper_monet_enabled", false
    )
    val wallpaperBlurSettingEnabled by rememberBooleanPreference(
        "layout_settings", "chat_wallpaper_blur_enabled", false
    )
    val wallpaperBlurType by com.yhchat.canary.ui.components.rememberStringPreference(
        "layout_settings", "chat_wallpaper_blur_type", "progressive"
    )
    val wallpaperBlurRadius by rememberFloatPreference(
        "layout_settings", "chat_wallpaper_blur_radius", 24f
    )
    val wallpaperBlurReverse by rememberBooleanPreference(
        "layout_settings", "chat_wallpaper_blur_reverse", false
    )
    val topBlurSettingEnabled by rememberBooleanPreference(
        "layout_settings", "chat_top_blur_enabled", false
    )
    val topBlurType by com.yhchat.canary.ui.components.rememberStringPreference(
        "layout_settings", "chat_top_blur_type", "progressive"
    )
    val topBlurRadius by rememberFloatPreference(
        "layout_settings", "chat_top_blur_radius", 24f
    )
    val topBlurReverse by rememberBooleanPreference(
        "layout_settings", "chat_top_blur_reverse", false
    )
    val groupBoardBlurSettingEnabled by rememberBooleanPreference(
        "layout_settings", "group_board_blur_enabled", false
    )
    val groupBoardBlurType by com.yhchat.canary.ui.components.rememberStringPreference(
        "layout_settings", "group_board_blur_type", "progressive"
    )
    val groupBoardBlurRadius by rememberFloatPreference(
        "layout_settings", "group_board_blur_radius", 24f
    )
    val groupBoardBlurReverse by rememberBooleanPreference(
        "layout_settings", "group_board_blur_reverse", false
    )
    val chatBlurEnabled by rememberBooleanPreference(
        "layout_settings", "chat_blur_enabled", true
    )
    val blurOnlyWithWallpaper by rememberBooleanPreference(
        "layout_settings", "blur_only_with_wallpaper", false
    )
    val topGradientEnabled by rememberBooleanPreference(
        "layout_settings", "chat_top_gradient_enabled", true
    )
    val topGradientStrength by rememberFloatPreference(
        "layout_settings", "chat_top_gradient_strength", 1f
    )
    val inputGradientEnabled by rememberBooleanPreference(
        "layout_settings", "input_background_gradient_enabled", true
    )
    val inputGradientStrength by rememberFloatPreference(
        "layout_settings", "input_background_gradient_strength", 1f
    )
    val wallpaperTextAdaptive by rememberBooleanPreference(
        "layout_settings", "chat_wallpaper_text_adaptive", true
    )
    val wallpaperTextStrength by rememberFloatPreference(
        "layout_settings", "chat_wallpaper_text_strength", 1f
    )
    val wallpaperLabelEnabled by rememberBooleanPreference(
        "layout_settings", "chat_wallpaper_label_enabled", false
    )
    val wallpaperLabelOpacity by rememberFloatPreference(
        "layout_settings", "chat_wallpaper_label_opacity", 0.3f
    )
    val topBackgroundMode by com.yhchat.canary.ui.components.rememberStringPreference("layout_settings", "chat_top_background_mode", "legacy")
    val inputBackgroundMode by com.yhchat.canary.ui.components.rememberStringPreference("layout_settings", "input_background_mode", "legacy")
    val boardBackgroundMode by com.yhchat.canary.ui.components.rememberStringPreference("layout_settings", "group_board_background_mode", "legacy")
    val pillBackgroundMode by com.yhchat.canary.ui.components.rememberStringPreference("layout_settings", "input_pill_background_mode", "legacy")
    val topCustomColorEnabled by rememberBooleanPreference("layout_settings", "chat_top_gradient_custom_color_enabled", false)
    val inputCustomColorEnabled by rememberBooleanPreference("layout_settings", "input_background_gradient_custom_color_enabled", false)
    val topCustomColor by com.yhchat.canary.ui.components.rememberStringPreference("layout_settings", "chat_top_gradient_color", "#FF6750A4")
    val inputCustomColor by com.yhchat.canary.ui.components.rememberStringPreference("layout_settings", "input_background_gradient_color", "#FF6750A4")
    val inputBlurReverse by rememberBooleanPreference("layout_settings", "input_background_blur_reverse", false)
    val inputBackdropState = rememberHazeState()
    val liveRoomsViewModel: LiveRoomsViewModel = hiltViewModel()

    val voiceMessageViewModel = remember(context) {
        VoiceMessageViewModel(
            apiService = ApiClient.apiService,
            tokenRepository = RepositoryFactory.getTokenRepository(context)
        )
    }
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val baseChatColorScheme = MaterialTheme.colorScheme
    val hasWallpaper = !uiState.chatBackgroundUrl.isNullOrBlank()
    val blurAllowed = chatBlurEnabled && (!blurOnlyWithWallpaper || hasWallpaper)
    val wallpaperBlurEnabled = wallpaperBlurSettingEnabled && blurAllowed
    val inputBackdropEnabled = chatRegionBlur(inputBackgroundMode, inputBackgroundBlurEnabled) && inputBackgroundBlurRadius.isFinite() &&
        inputBackgroundBlurRadius > 0f && blurAllowed
    val inputInnerBackdropEnabled = chatRegionBlur(pillBackgroundMode, inputInnerBlurEnabled) && inputInnerBlurRadius.isFinite() &&
        inputInnerBlurRadius > 0f && blurAllowed
    val topBlurEnabled = chatRegionBlur(topBackgroundMode, topBlurSettingEnabled) && blurAllowed && topBlurRadius.isFinite() && topBlurRadius > 0f
    val groupBoardBlurEnabled = chatRegionBlur(boardBackgroundMode, groupBoardBlurSettingEnabled) && blurAllowed &&
        groupBoardBlurRadius.isFinite() && groupBoardBlurRadius > 0f
    val effectiveTopMode = if (topBackgroundMode in listOf("blur", "progressive") && !topBlurEnabled) "solid" else topBackgroundMode
    val effectiveBoardMode = if (boardBackgroundMode in listOf("blur", "progressive") && !groupBoardBlurEnabled) "solid" else boardBackgroundMode
    val inputSolid = inputBackgroundMode == "solid" || (inputBackgroundMode in listOf("blur", "progressive") && !inputBackdropEnabled)
    val chromeBackdropEnabled = inputBackdropEnabled || inputInnerBackdropEnabled || topBlurEnabled || groupBoardBlurEnabled
    val wallpaperAppearance by rememberChatWallpaperAppearance(
        wallpaperUrl = uiState.chatBackgroundUrl,
        monetEnabled = wallpaperMonetEnabled,
        backdrop = baseChatColorScheme.background
    )
    val wallpaperMonetSeed = wallpaperAppearance?.seed
    val chatColorScheme = remember(baseChatColorScheme, wallpaperMonetSeed) {
        wallpaperMonetSeed?.let { wallpaperMonetColorScheme(baseChatColorScheme, it) }
            ?: baseChatColorScheme
    }
    val liveRoomsState by liveRoomsViewModel.uiState.collectAsStateWithLifecycle()
    val pagingItems = viewModel.pagedMessages.collectAsLazyPagingItems()
    val currentPagingSnapshot: List<ChatMessage> = pagingItems.itemSnapshotList.items
    val pagingWindowKey = remember(currentPagingSnapshot) {
        "${currentPagingSnapshot.size}:${currentPagingSnapshot.firstOrNull()?.msgId}:${currentPagingSnapshot.lastOrNull()?.msgId}"
    }
    val pagingRefreshState = pagingItems.loadState.refresh
    val retainedPagingSnapshot by viewModel.loadedPagedMessages.collectAsStateWithLifecycle()
    val completedEmptyPagingRefresh = currentPagingSnapshot.isEmpty() &&
        pagingRefreshState is LoadState.NotLoading && pagingRefreshState.endOfPaginationReached
    val pagingSnapshot = when {
        currentPagingSnapshot.isNotEmpty() -> currentPagingSnapshot
        completedEmptyPagingRefresh -> emptyList()
        else -> retainedPagingSnapshot
    }
    val liveMessages = viewModel.messages.toList()
    val deletedMessageIds = viewModel.deletedMessageIds.toSet()
    val renderedMessageEntries: List<RenderedChatMessage> = remember(
        pagingSnapshot,
        liveMessages,
        deletedMessageIds
    ) {
        mergePagedAndLiveMessages(pagingSnapshot, liveMessages, deletedMessageIds)
    }
    val reversedMessages = remember(renderedMessageEntries) {
        renderedMessageEntries.map { it.message }
    }
    val messages = remember(reversedMessages) { reversedMessages.asReversed() }
    LaunchedEffect(pagingSnapshot, pagingRefreshState) {
        viewModel.updateLoadedPagedMessages(
            pagingSnapshot,
            clearIfEmpty = completedEmptyPagingRefresh
        )
    }
    val collapsedMessageIds = viewModel.collapsedMessageIds
    val messageItemKeys = remember(reversedMessages) {
        buildMessageItemKeys(reversedMessages)
    }
    // Animate only live messages newly inserted ahead of the existing window.
    // History loads, refreshes and reopening a chat must not replay insertion.
    val seenMessageKeys = remember(chatId, chatType) { messageItemKeys.toMutableSet() }
    val insertingMessageKeys = remember(chatId, chatType, messageItemKeys) {
        val liveMessageIds = liveMessages.mapTo(mutableSetOf()) { it.msgId }
        messageItemKeys.takeWhile { it !in seenMessageKeys }
            .filterIndexed { index, _ -> reversedMessages[index].msgId in liveMessageIds }
            .toSet()
    }
    SideEffect { seenMessageKeys.addAll(messageItemKeys) }
    val messageListIdentity = remember(messageItemKeys) {
        buildMessageListIdentity(messageItemKeys)
    }

    // 获取当前用户的权限等级
    val currentUserPermission = if (chatType == 2) {
        // 群聊时，从groupMembers中获取当前用户权限
        viewModel.getCurrentUserPermission()
    } else {
        0
    }
    val chatIdLong = remember(chatId) {
        try {
            chatId.toLong()
        } catch (e: Exception) {
            0
        }
    }
    var inputText by rememberSaveable(chatId) { mutableStateOf("") }
    val defaultSendMessageTypePref by rememberIntPreference("chat_settings", "default_send_message_type", 1)
    val defaultSendMessageType = remember(defaultSendMessageTypePref, useProvider) {
        if (useProvider) return@remember 1
        if (defaultSendMessageTypePref == 1 || defaultSendMessageTypePref == 3 || defaultSendMessageTypePref == 8) {
            defaultSendMessageTypePref
        } else {
            1
        }
    }
    var selectedMessageType by rememberSaveable(chatId) { mutableStateOf(defaultSendMessageType) } // 1-文本, 3-Markdown, 8-HTML
    var selectedInstruction by remember { mutableStateOf<com.yhchat.canary.data.model.Instruction?>(null) } // 选中的指令
    val listState = rememberLazyListState()
    val latestRows by androidx.compose.runtime.rememberUpdatedState(reversedMessages)
    var lastAutoAppendWindowKey by remember(chatId, chatType) { mutableStateOf<String?>(null) }

    // @用户状态 (userId -> userName)
    var mentionedUsers by remember(chatId) { mutableStateOf<Map<String, String>>(emptyMap()) }

    // 图片预览状态
    var showImageViewer by rememberSaveable { mutableStateOf(false) }
    var currentImageUrl by rememberSaveable { mutableStateOf<String?>(null) }

    // 用户点了某个 .splitfiles 后，解析出的清单暂存在这里，非空时显示下载弹窗
    var pendingSplitManifest by remember {
        mutableStateOf<com.yhchat.canary.data.model.SplitFileManifest?>(null)
    }
    var currentImageGallery by rememberSaveable { mutableStateOf<List<String>>(emptyList()) }
    var currentImageIndex by rememberSaveable { mutableStateOf(0) }
    var galleryMessageId by rememberSaveable(chatId, chatType) { mutableStateOf<String?>(null) }
    val chatImageGallery by remember(messages) {
        derivedStateOf { buildChatImageGallery(messages) }
    }
    val liveEnabled = !useProvider && BuildConfig.WITH_LIVE && chatType == 2
    var showLiveRoomsSheet by rememberSaveable(chatId) { mutableStateOf(false) }

    // 滚动到底部按钮状态
    var showScrollToBottomButton by remember { mutableStateOf(false) }
    // 用户是否处于“粘底”状态（只由用户滚动行为改变，不受新消息插入瞬时布局影响）
    var shouldStickToBottom by remember { mutableStateOf(true) }
    // WS 新消息到来后的待执行自动滚动标记（等列表插入完成后再滚动）
    var pendingAutoScrollToBottom by remember { mutableStateOf(false) }
    // WS 新消息到来且用户不在底部时，保持当前可视锚点，避免列表自己跳动
    var pendingPreserveVisibleAnchor by remember { mutableStateOf<ListAnchorSnapshot?>(null) }
    val coroutineScope = rememberCoroutineScope()

    // 引用消息状态
    var quotedMessageId by remember(chatId, chatType) { mutableStateOf<String?>(null) }
    var quotedMessageText by remember(chatId, chatType) { mutableStateOf<String?>(null) }
    var quotedImageUrl by remember(chatId, chatType) { mutableStateOf<String?>(null) }
    var quotedImageName by remember(chatId, chatType) { mutableStateOf<String?>(null) }
    var quotedVideoUrl by remember(chatId, chatType) { mutableStateOf<String?>(null) }
    var quotedVideoTime by remember(chatId, chatType) { mutableStateOf<Long?>(null) }

    // 编辑消息状态
    var editSubmitting by remember(chatId, chatType) { mutableStateOf(false) }
    var draftBeforeEdit by rememberSaveable(chatId, chatType) { mutableStateOf("") }
    var typeBeforeEdit by rememberSaveable(chatId, chatType) { mutableStateOf(1) }
    val editMessageSaver = remember {
        androidx.compose.runtime.saveable.Saver<ChatMessage?, String>(
            save = { message -> message?.let { com.google.gson.Gson().toJson(it) }.orEmpty() },
            restore = { json -> if (json.isBlank()) null else com.google.gson.Gson().fromJson(json, ChatMessage::class.java) }
        )
    }
    var messageToEdit by rememberSaveable(chatId, chatType, stateSaver = editMessageSaver) { mutableStateOf<ChatMessage?>(null) }

    fun finishEditing() {
        inputText = draftBeforeEdit
        selectedMessageType = typeBeforeEdit
        messageToEdit = null
        editSubmitting = false
    }
    androidx.activity.compose.BackHandler(enabled = messageToEdit != null) {
        if (!editSubmitting) finishEditing()
    }

    // 语音转文字状态
    var showSttDialog by remember { mutableStateOf(false) }
    var sttAudioUrl by remember { mutableStateOf<String?>(null) }
    var sttProgress by remember { mutableStateOf("") }
    var sttResult by remember { mutableStateOf<String?>(null) }

    // 注意：文件选择器已移至ChatActivity中处理，这里不再需要launcher
    var isSttProcessing by remember { mutableStateOf(false) }

    // 浮动TTS窗口状态
    var showFloatingTtsWindow by remember { mutableStateOf(false) }

    // 输入框焦点请求器
    val inputFocusRequester = remember { FocusRequester() }

    // 键盘显示状态
    var shouldShowKeyboard by remember { mutableStateOf(false) }

    // 机器人看板展开状态
    var showBotBoard by remember { mutableStateOf(false) }

    // 高亮消息ID（用于跳转到引用消息时高亮显示）
    var highlightedMessageId by remember { mutableStateOf<String?>(null) }

    // 多选模式状态
    var isMultiSelectMode by remember { mutableStateOf(false) }
    var selectedMessageIds by remember { mutableStateOf<Set<String>>(emptySet()) }

    // 生成图片预览状态
    var showImagePreviewDialog by remember { mutableStateOf(false) }
    var generatedImageBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var isGeneratingImage by remember { mutableStateOf(false) }
    var editingBotLlmParamsBotId by remember { mutableStateOf<String?>(null) }

    // 读取内容设置：是否允许发送空文本消息
    val isSendTextAllowEmptySetting = context.getSharedPreferences("send_text_settings", Context.MODE_PRIVATE).getBoolean("send_text_allow_empty", false)

    // 初始化聊天
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    LaunchedEffect(chatId, chatType, userId, owner) {
        viewModel.initChat(chatId, chatType, userId)
        if (useProvider) owner.lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) {
            viewModel.observeProvider(chatId, chatType) {
                listState.layoutInfo.visibleItemsInfo.mapNotNull { item ->
                    latestRows.getOrNull(item.index)?.takeIf { it.chatId == chatId && it.msgDeleteTime == null }
                }
            }
        }
    }
    if (useProvider) {
        val current by viewModel.providerAccount.collectAsStateWithLifecycle()
        LaunchedEffect(current, userId) { if (current != userId) onBackClick() }
    }

    // 读取布局设置：TTS按钮和TopAppBar显隐
    val showTtsButton by rememberBooleanPreference("layout_settings", "chat_show_tts_button", true)
    val showRefreshButton by rememberBooleanPreference("layout_settings", "chat_show_refresh_button", true)
    val hideTopAppBar by rememberBooleanPreference("layout_settings", "chat_hide_top_app_bar", false)
    val wallpaperMap = rememberChatBlurMap("wallpaper")
    val inputMap = rememberMappedHaze(rememberChatBlurMap("input"),
        inputBackdropEnabled && chatRegionProgressive(inputBackgroundMode, backgroundBlurType) && !isMultiSelectMode,
        reverse = inputBlurReverse)
    val innerMap = rememberMappedHaze(rememberChatBlurMap("inner"), inputInnerBackdropEnabled && pillBackgroundMode == "legacy" && !isMultiSelectMode)
    val topMap = rememberMappedHaze(
        rememberChatBlurMap("top"),
        topBlurEnabled && chatRegionProgressive(topBackgroundMode, topBlurType) && !hideTopAppBar,
        reverse = topBlurReverse
    )
    val groupBoardMap = rememberMappedHaze(
        rememberChatBlurMap("group_board"),
        groupBoardBlurEnabled && chatRegionProgressive(boardBackgroundMode, groupBoardBlurType),
        reverse = groupBoardBlurReverse
    )
    val enableChatContextMenu by rememberBooleanPreference(
        "chat_settings",
        "enable_chat_context_menu",
        true
    )
    val enableSwipeToQuote by rememberBooleanPreference(
        "chat_settings",
        "enable_swipe_to_quote",
        true
    )
    val swipeToQuoteDirectionPreference by rememberIntPreference(
        "chat_settings",
        "swipe_to_quote_direction",
        SwipeToQuoteDirection.BOTH.preferenceValue
    )
    val swipeToQuoteDirection = SwipeToQuoteDirection.fromPreference(swipeToQuoteDirectionPreference)
    val swipeMessageActionPreference by rememberIntPreference(
        "chat_settings",
        "swipe_message_action",
        SwipeMessageAction.QUOTE.preferenceValue
    )
    val swipeMessageAction = SwipeMessageAction.fromPreference(swipeMessageActionPreference)

    // 处理搜索跳转：当有搜索目标消息ID时，自动跳转到该消息
    LaunchedEffect(searchTargetMsgId, searchTargetMsgSeq) {
        if (useProvider) return@LaunchedEffect
        if (!searchTargetMsgId.isNullOrEmpty()) {
            // 延迟一下确保聊天已初始化
            kotlinx.coroutines.delay(500)
            viewModel.loadMessageByIdAndScroll(searchTargetMsgId, searchTargetMsgSeq)
        }
    }

    // 监听定向滚动/搜索跳转事件
    LaunchedEffect(uiState.scrollToMsgId, messages) {
        val targetId = uiState.scrollToMsgId
        if (!targetId.isNullOrEmpty() && messages.isNotEmpty()) {
            val targetIndex = reversedMessages.indexOfFirst { it.msgId == targetId }
            if (targetIndex != -1) {
                highlightedMessageId = targetId
                listState.animateScrollToItem(targetIndex)
                viewModel.clearScrollToMsgId()
                kotlinx.coroutines.delay(3000)
                highlightedMessageId = null
            }
        }
    }

    // 加载聊天背景
    LaunchedEffect(chatId) {
        viewModel.loadChatBackground(context, chatId)
    }

    LaunchedEffect(liveEnabled, chatId) {
        if (!liveEnabled) return@LaunchedEffect

        liveRoomsViewModel.refresh(groupId = chatId)
        while (true) {
            delay(15000)
            liveRoomsViewModel.refresh(groupId = chatId, silent = true)
        }
    }

    LaunchedEffect(liveEnabled) {
        if (!liveEnabled) return@LaunchedEffect

        liveRoomsViewModel.launchEvents.collectLatest { payload ->
            showLiveRoomsSheet = false
            val launched = LiveRoomLauncher.open(context, payload)
            if (!launched) {
                Toast.makeText(context, "live 页面未接入", Toast.LENGTH_SHORT).show()
            }
        }
    }

    // 处理图片发送
    LaunchedEffect(imageUriToSend) {
        imageUriToSend?.let { uri ->
            val imageSendJob = viewModel.uploadAndSendImage(
                context = context,
                imageUri = uri,
                quoteMsgId = quotedMessageId,
                quoteMsgText = quotedMessageText,
                quoteImageUrl = quotedImageUrl,
                quoteImageName = quotedImageName,
                quoteVideoUrl = quotedVideoUrl,
                quoteVideoTime = quotedVideoTime
            )
            // 仅文本支持引用的服务保留引用，供下一条文本使用。
            if (!useProvider) {
                quotedMessageId = null
                quotedMessageText = null
                quotedImageUrl = null
                quotedImageName = null
                quotedVideoUrl = null
                quotedVideoTime = null
            }
            // uploadAndSendImage 在 ViewModel 中异步执行；必须等待上传和发送
            // 都结束，才能让 Activity 推进下一张，否则会取消上一张上传。
            // 单张失败已有错误提示，仍继续处理其余已选图片。
            imageSendJob.join()
            onImageSent()
        }
    }

    // 监听待发送的文件
    LaunchedEffect(fileUriToSend) {
        fileUriToSend?.let { uri ->
            viewModel.uploadAndSendFile(
                context = context,
                fileUri = uri,
                quoteMsgId = quotedMessageId,
                quoteMsgText = quotedMessageText,
                quoteImageUrl = quotedImageUrl,
                quoteImageName = quotedImageName,
                quoteVideoUrl = quotedVideoUrl,
                quoteVideoTime = quotedVideoTime
            )
            // 仅文本支持引用的服务保留引用，供下一条文本使用。
            if (!useProvider) {
                quotedMessageId = null
                quotedMessageText = null
                quotedImageUrl = null
                quotedImageName = null
                quotedVideoUrl = null
                quotedVideoTime = null
            }
            // 通知已发送
            onFileSent()
        }
    }

    // 监听待发送的视频
    LaunchedEffect(videoUriToSend) {
        videoUriToSend?.let { uri ->
            viewModel.uploadAndSendVideo(
                context = context,
                videoUri = uri,
                quoteMsgId = quotedMessageId,
                quoteMsgText = quotedMessageText,
                quoteImageUrl = quotedImageUrl,
                quoteImageName = quotedImageName,
                quoteVideoUrl = quotedVideoUrl,
                quoteVideoTime = quotedVideoTime
            )
            // 仅文本支持引用的服务保留引用，供下一条文本使用。
            if (!useProvider) {
                quotedMessageId = null
                quotedMessageText = null
                quotedImageUrl = null
                quotedImageName = null
                quotedVideoUrl = null
                quotedVideoTime = null
            }
            // 通知已发送
            onVideoSent()
        }
    }

    // 退出时保存读取位置和草稿
    DisposableEffect(Unit) {
        onDispose {
            viewModel.saveCurrentReadPosition()
            // 保存草稿
            val savedText = if (messageToEdit != null) draftBeforeEdit else inputText
            if (savedText.isNotEmpty()) {
                viewModel.saveDraft(savedText)
            } else {
                viewModel.clearDraft()
            }
        }
    }

    // 进入时恢复草稿
    LaunchedEffect(chatId, chatType) {
        val draft = viewModel.getDraft(chatId, chatType)
        if (!draft.isNullOrEmpty() && messageToEdit == null) {
            inputText = draft
        }
    }

    // 监听远程草稿更新（多端同步）
    val remoteDraftInput by viewModel.remoteDraftInput.collectAsStateWithLifecycle()
    var lastAppliedDraft by remember { mutableStateOf<String?>(null) }
    var lastInputTime by remember { mutableLongStateOf(0L) }

    LaunchedEffect(remoteDraftInput) {
        remoteDraftInput?.let { draft ->
            val currentTime = System.currentTimeMillis()

            // 防止重复应用相同的草稿
            // 如果用户最近500ms内有输入操作，则忽略远程草稿（避免覆盖用户正在输入的内容）
            if (messageToEdit == null && draft != lastAppliedDraft &&
                draft != inputText &&
                (currentTime - lastInputTime > 100)) {

                inputText = draft
                lastAppliedDraft = draft

                // 延迟300ms后清除远程草稿状态（防抖）
                delay(300)
                viewModel.clearRemoteDraftInput()
            } else {
                viewModel.clearRemoteDraftInput()
            }
        }
    }

    // 跟踪用户输入时间（用于判断是否应该应用远程草稿）
    LaunchedEffect(inputText) {
        lastInputTime = System.currentTimeMillis()
    }

    // 与“回到最新消息”按钮保持一致：index=0 且 offset<=100 视为在底部
    fun isAtBottom(): Boolean {
        return listState.firstVisibleItemIndex == 0 &&
                listState.firstVisibleItemScrollOffset <= 100
    }

    // Paging 以最新消息为 index=0；用户向上浏览至当前已加载窗口的 80% 时提示加载更早历史。
    LaunchedEffect(listState, pagingItems, pagingWindowKey, renderedMessageEntries.size) {
        var appendWasLoading = false
        snapshotFlow {
            Triple(
                listState.firstVisibleItemIndex,
                listState.isScrollInProgress,
                pagingItems.loadState.append
            )
        }.collect { (firstVisibleIndex, isScrolling, appendState) ->
            val loadedCount = renderedMessageEntries.size
            val thresholdIndex = ((loadedCount * 8 + 9) / 10) - 1
            if (appendState is LoadState.Loading) appendWasLoading = true
            if (appendWasLoading && appendState is LoadState.NotLoading) {
                appendWasLoading = false
                lastAutoAppendWindowKey = null
            }
            val canAppend = when (appendState) {
                is LoadState.Loading, is LoadState.Error -> false
                is LoadState.NotLoading -> !appendState.endOfPaginationReached
            }
            if (loadedCount > 0 && firstVisibleIndex < thresholdIndex) {
                lastAutoAppendWindowKey = null
            }
            // Paging can refresh before this composition's captured snapshot is replaced.
            // Calculate the hint from the live presenter, never from the old window.
            val latestPagingSnapshot = pagingItems.itemSnapshotList
            if (
                isScrolling &&
                loadedCount > 0 &&
                firstVisibleIndex >= thresholdIndex &&
                latestPagingSnapshot.size > 0 &&
                canAppend &&
                lastAutoAppendWindowKey != pagingWindowKey
            ) {
                lastAutoAppendWindowKey = pagingWindowKey
                // get(index) emits a viewport hint; touching the final loaded item requests append.
                pagingItems[latestPagingSnapshot.size - 1]
            }
        }
    }

    // 监听滚动状态：更新“粘底”状态，并决定是否显示“回到最新消息”按钮
    LaunchedEffect(listState) {
        snapshotFlow { isAtBottom() to listState.isScrollInProgress }.collect { (atBottom, scrolling) ->
            // Ignore temporary offsets from inserts when the list is not scrolling.
            if (scrolling || atBottom) shouldStickToBottom = atBottom
            showScrollToBottomButton = !atBottom
        }
    }

    // WebSocket 新消息处理：仅在底部时自动滚动
    LaunchedEffect(uiState.newMessageReceived) {
        if (uiState.newMessageReceived) {
            // 记录是否需要在“消息真正插入后”执行自动滚动/保持当前可视位置
            if (shouldStickToBottom) {
                pendingAutoScrollToBottom = true
                pendingPreserveVisibleAnchor = null
            } else {
                pendingAutoScrollToBottom = false
                val anchorIndex = listState.firstVisibleItemIndex
                val anchorKey = messageItemKeys.getOrNull(anchorIndex)
                pendingPreserveVisibleAnchor = anchorKey?.let {
                    ListAnchorSnapshot(
                        messageKey = it,
                        scrollOffset = listState.firstVisibleItemScrollOffset,
                        listIdentity = messageListIdentity
                    )
                }
            }

            // 重置新消息标记
            viewModel.resetNewMessageFlag()
        }
    }

    // 消息数量变化后再执行自动滚动，避免时序问题导致“未滚到最新”
    LaunchedEffect(messageListIdentity, pendingAutoScrollToBottom, pendingPreserveVisibleAnchor) {
        if (pendingAutoScrollToBottom) {
            listState.scrollToItem(0)
            pendingAutoScrollToBottom = false
            return@LaunchedEffect
        }

        val anchorSnapshot = pendingPreserveVisibleAnchor
        if (anchorSnapshot != null && messageListIdentity != anchorSnapshot.listIdentity) {
            val restoredIndex = messageItemKeys.indexOf(anchorSnapshot.messageKey)
            if (restoredIndex >= 0) {
                listState.scrollToItem(
                    index = restoredIndex,
                    scrollOffset = anchorSnapshot.scrollOffset
                )
            }
            pendingPreserveVisibleAnchor = null
        }
    }

    // 处理系统返回键/手势返回
    BackHandler (enabled = isMultiSelectMode){
        if (isMultiSelectMode) {
            isMultiSelectMode = false
            selectedMessageIds = emptySet()
        } else {
            onBackClick()
        }
    }

    // 应用聊天背景与局部动态主题
    MaterialTheme(colorScheme = chatColorScheme) {
    CompositionLocalProvider(LocalChatWallpaperColors provides (wallpaperMonetSeed != null)) {
    val inputBackdropColor = MaterialTheme.colorScheme.surface
    val chatBackdropColor = MaterialTheme.colorScheme.background
    val wallpaperDarkText = wallpaperAppearance?.darkText == true
    CompositionLocalProvider(
        LocalChatWallpaper provides hasWallpaper,
        LocalChatWallpaperDarkText provides wallpaperDarkText,
        LocalChatWallpaperLabelColor provides (wallpaperAppearance?.labelColor ?: Color.Unspecified),
        LocalChatWallpaperTextAdaptive provides wallpaperTextAdaptive,
        LocalChatWallpaperTextStrength provides wallpaperTextStrength,
        LocalChatWallpaperLabelEnabled provides wallpaperLabelEnabled,
        LocalChatWallpaperLabelOpacity provides wallpaperLabelOpacity
    ) {
    Box(
        modifier = modifier.fillMaxSize().background(chatBackdropColor)
    ) {
        // The wallpaper is blurred once, behind every component; foreground content stays sharp.
        val inputInnerBlurModifier = if (inputInnerBackdropEnabled && !isMultiSelectMode) {
            Modifier.hazeEffect(inputBackdropState) {
                backgroundColor = chatBackdropColor
                progressive = if (pillBackgroundMode == "legacy") innerMap.value else null
                blurRadius = inputInnerBlurRadius.coerceIn(1f, 60f).dp
                tints = listOf(HazeTint(inputBackdropColor.copy(alpha = 0.18f)))
                noiseFactor = 0f
                fallbackTint = HazeTint(inputBackdropColor.copy(alpha = 0.72f))
            }
        } else {
            Modifier
        }
        if (hasWallpaper) {
            com.yhchat.canary.ui.background.ChatWallpaperImage(
                wallpaperUrl = uiState.chatBackgroundUrl.orEmpty(),
                animateLoad = enableAnimations,
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (chromeBackdropEnabled) Modifier.hazeSource(inputBackdropState, zIndex = -1f) else Modifier)
                    .then(if (wallpaperBlurEnabled && wallpaperBlurType == "progressive" && wallpaperMap.mode != "legacy") {
                        Modifier.mappedWallpaperBlur(wallpaperMap, wallpaperBlurRadius, wallpaperBlurReverse)
                    } else Modifier.chatWallpaperBlur(wallpaperBlurEnabled, wallpaperBlurType == "progressive",
                        wallpaperBlurRadius, backgroundBlurStart, wallpaperBlurReverse))
                    .then(Modifier.graphicsLayer { alpha = 0.88f })
            )
        }

        Surface(
            modifier = Modifier.fillMaxSize(),
            color = if (hasWallpaper) Color.Transparent else MaterialTheme.colorScheme.background
        ) {
            val density = androidx.compose.ui.platform.LocalDensity.current
            val statusBarHeight = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
            var topOverlayHeightPx by remember { mutableIntStateOf(0) }
            val topOverlayPadding = with(density) { topOverlayHeightPx.toDp() }
            ChatStatusBar(
                darkIcons = if (hasWallpaper && topGradientEnabled) wallpaperDarkText else chatBackdropColor.luminance() > 0.179f,
                enabled = !isLargeScreen
            )
            Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (!isLargeScreen) Modifier.imePadding() else Modifier)
            ) {
        // 消息列表和底部控件共用一个区域：列表铺满，控件叠放在列表上方。
        var bottomOverlayHeightPx by remember { mutableIntStateOf(0) }
        val bottomOverlayPadding = with(androidx.compose.ui.platform.LocalDensity.current) {
            bottomOverlayHeightPx.toDp()
        } + 8.dp
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
        // 消息列表铺满中间区域，为底部输入区提供模糊背景。
        val pullRefreshState = rememberPullToRefreshState()
        PullToRefreshBox(
            isRefreshing = pagingItems.loadState.refresh is LoadState.Loading,
            onRefresh = { viewModel.refreshLatestMessages() },
            state = pullRefreshState,
            indicator = {
                androidx.compose.material3.pulltorefresh.PullToRefreshDefaults.Indicator(
                    state = pullRefreshState,
                    isRefreshing = pagingItems.loadState.refresh is LoadState.Loading,
                    modifier = Modifier.align(Alignment.TopCenter)
                        .padding(top = maxOf(topOverlayPadding, statusBarHeight))
                )
            },
            modifier = Modifier
                .fillMaxSize()
                .clipToBounds()
                .then(
                    if (chromeBackdropEnabled) Modifier.hazeSource(inputBackdropState) else Modifier
                )
        ) {
            if (pagingItems.loadState.refresh is LoadState.Loading && messages.isEmpty()) {
                // 初始加载状态
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }
            } else {
                val groupOwnerId = uiState.groupInfo?.ownerId
                val groupAdminIds = uiState.groupInfo?.adminIds ?: emptyList()
                val messageListModifier = Modifier.fillMaxSize()

                LazyColumn(
                    state = listState,
                    modifier = messageListModifier,
                    contentPadding = PaddingValues(
                        start = 8.dp,
                        top = maxOf(topOverlayPadding, statusBarHeight) + 8.dp,
                        end = 8.dp,
                        bottom = bottomOverlayPadding
                    ),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    reverseLayout = true // 最新消息在底部
                ) {
                    items(
                        count = renderedMessageEntries.size,
                        key = { index -> messageItemKeys[index] },
                        contentType = { index -> reversedMessages[index].contentType }
                    ) { index ->
                        val entry = renderedMessageEntries[index]
                        entry.pagingIndex?.let { pagingIndex ->
                            // Retained rows may belong to the previous Paging generation.
                            // Only hint an index that still represents this message.
                            val latestSnapshot = pagingItems.itemSnapshotList
                            if (pagingIndex in 0 until latestSnapshot.size &&
                                latestSnapshot[pagingIndex]?.let { buildStableMessageIdentity(it) } ==
                                buildStableMessageIdentity(entry.message)
                            ) {
                                pagingItems[pagingIndex]
                            }
                        }
                        val message = entry.message
                        // 获取发送者的权限等级（仅群聊）
                        val memberPermission = uiState.groupMembers[message.sender.chatId]?.permissionLevel
                        val isMyMessage = if (userId.isNotBlank() && message.sender.chatId.isNotBlank()) {
                            message.sender.chatId == userId
                        } else {
                            viewModel.isMyMessage(message)
                        }
                        val isStreaming = viewModel.isMessageStreaming(message.msgId)
                        val itemModifier = Modifier.fillMaxWidth()

                        AnimatedMessageItem(
                            message = message,
                            isMyMessage = isMyMessage,
                            conversationChatType = chatType,
                            modifier = itemModifier,
                            enableAnimations = enableAnimations &&
                                shouldStickToBottom &&
                                messageItemKeys[index] in insertingMessageKeys,
                            isHighlighted = message.msgId == highlightedMessageId,
                            isMultiSelectMode = isMultiSelectMode,
                            isSelected = selectedMessageIds.contains(message.msgId),
                            isStreaming = isStreaming,
                            enableContextMenu = enableChatContextMenu,
                            basicActionsOnly = useProvider,
                            enableSwipeToQuote = enableSwipeToQuote,
                            swipeToQuoteDirection = swipeToQuoteDirection,
                            swipeMessageAction = swipeMessageAction,
                            onSplitFileClick = { fileUrl, fileName ->
                                // 点 .splitfiles：拉清单 → 解出分块信息 → 弹窗询问是否下载还原
                                coroutineScope.launch {
                                    val manifest = com.yhchat.canary.ui.chat.ChatComponents
                                        .loadSplitManifest(context, fileUrl)
                                    if (manifest == null) {
                                        android.widget.Toast.makeText(
                                            context,
                                            "无法解析分块清单：$fileName",
                                            android.widget.Toast.LENGTH_LONG
                                        ).show()
                                    } else {
                                        pendingSplitManifest = manifest
                                    }
                                }
                            },
                            onSelectionToggle = { msgId ->
                                selectedMessageIds = if (selectedMessageIds.contains(msgId)) {
                                    selectedMessageIds - msgId
                                } else {
                                    selectedMessageIds + msgId
                                }
                            },
                            onMultiSelect = {
                                isMultiSelectMode = true
                                selectedMessageIds = setOf(message.msgId)
                            },
                            onForward = { msg ->
                                // 转发消息：打开「选择会话」Activity（不再是 bottom sheet）
                                SendToChatActivity.start(
                                    context = context,
                                    content = SendToChatContent.ForwardMessage(
                                        msgIds = listOf(msg.msgId),
                                        sourceChatType = chatType
                                    ),
                                    title = "转发至"
                                )
                            },
                            onImageClick = { imageUrl ->
                                val picture = message.galleryPicture()
                                galleryMessageId = message.msgId.takeIf { picture?.url == imageUrl }
                                val gallery = if (chatImageGallery.isNotEmpty() && chatImageGallery.contains(imageUrl)) {
                                    chatImageGallery
                                } else {
                                    listOf(imageUrl)
                                }
                                currentImageUrl = imageUrl
                                currentImageGallery = gallery
                                currentImageIndex = gallery.indexOf(imageUrl).takeIf { it >= 0 } ?: 0
                                showImageViewer = true
                            },
                            onAvatarClick = avatar@ { senderId, name, senderChatType ->
                                if (useProvider) {
                                    senderId.removePrefix("oldchat:").toLongOrNull()?.let { peer ->
                                        com.yhchat.canary.ui.user.UserDetailActivity.startProvider(context, userId, peer)
                                    }
                                    return@avatar
                                }
                                // 处理头像点击事件
                                if (senderChatType == 3) { // 机器人
                                    val intent = Intent(context, BotDetailActivity::class.java).apply {
                                        putExtra(BotDetailActivity.EXTRA_BOT_ID, senderId)
                                        putExtra(BotDetailActivity.EXTRA_BOT_NAME, name)
                                    }
                                    context.startActivity(intent)
                                } else if (senderChatType == 1) {
                                    com.yhchat.canary.ui.user.UserDetailActivity.start(
                                        context = context,
                                        userId = senderId,
                                        userName = name,
                                        groupId = if (chatType == 2) chatId else null
                                    )
                                } else {
                                    onAvatarClick(senderId, name, senderChatType, currentUserPermission)
                                }
                            },
                            onAvatarLongClick = mention@ { userId, userName ->
                                if (useProvider && (chatType != 2 || userId == viewModel.providerAccount.value)) return@mention
                                // 长按头像@用户

                                // 添加@用户到映射表
                                mentionedUsers = mentionedUsers + (userId to userName)

                                // 在输入框添加@用户名
                                val mentionText = "@$userName "
                                inputText = if (inputText.isEmpty()) {
                                    mentionText
                                } else {
                                    "$inputText$mentionText"
                                }

                                // 自动聚焦输入框并显示键盘
                                coroutineScope.launch {
                                    inputFocusRequester.requestFocus()
                                    shouldShowKeyboard = true
                                    delay(100)
                                    shouldShowKeyboard = false
                                }
                            },
                            onAddExpression = viewModel::addExpressionToFavorites,
                            onQuote = quote@ { msgId, msgText ->
                                if (editSubmitting) return@quote
                                if (messageToEdit != null) finishEditing()
                                // 设置引用消息，格式：发送者名称 : 内容
                                val senderName = message.sender.name
                                val content = if (useProvider) message.attachmentPreview() else message.content.text.orEmpty()
                                val quotedText = "$senderName：$content"
                                quotedMessageId = msgId
                                quotedMessageText = quotedText

                                // 提取引用消息的图片信息（如果有）
                                when (message.contentType) {
                                    2 -> {
                                        // 图片消息
                                        val imageUrl = message.content.imageUrl?.takeIf { it.isNotBlank() }
                                        quotedImageUrl = imageUrl
                                        quotedImageName = imageUrl
                                            ?.substringAfterLast("/")
                                            ?.substringBefore("?")
                                            ?.takeIf { it.isNotBlank() }
                                    }
                                    10 -> {
                                        // 视频消息
                                        quotedVideoUrl = message.content.videoUrl
                                        quotedVideoTime = message.content.audioTime // 视频时长字段
                                    }
                                    else -> {
                                        // 清空媒体引用
                                        quotedImageUrl = null
                                        quotedImageName = null
                                        quotedVideoUrl = null
                                        quotedVideoTime = null
                                    }
                                }

                                // 自动聚焦输入框并显示键盘
                                coroutineScope.launch {
                                    inputFocusRequester.requestFocus()
                                    // 触发键盘显示
                                    shouldShowKeyboard = true
                                    // 延迟重置状态，避免重复触发
                                    delay(100)
                                    shouldShowKeyboard = false
                                }
                            },
                            onRecall = { msgId ->
                                // 撤回消息 - 执行撤回，动画自动触发
                                viewModel.recallMessage(msgId, message)
                                // 动画会在消息状态更新时自动触发
                            },
                            onEdit = { message ->
                                if (!editSubmitting) {
                                    if (messageToEdit == null) {
                                        draftBeforeEdit = inputText
                                        typeBeforeEdit = selectedMessageType
                                    }
                                    messageToEdit = message
                                    inputText = message.content.text.orEmpty()
                                    selectedMessageType = message.contentType
                                    coroutineScope.launch {
                                        inputFocusRequester.requestFocus()
                                        shouldShowKeyboard = true
                                        delay(100)
                                        shouldShowKeyboard = false
                                    }
                                }
                            },
                            onBlockUser = { userId, userName, avatarUrl ->
                                // 屏蔽用户
                                viewModel.blockUser(userId, userName, avatarUrl)
                                Toast.makeText(context, "已屏蔽用户：$userName", Toast.LENGTH_SHORT).show()
                            },
                            onSpeechToText = { audioUrl ->
                                // 语音转文字
                                sttAudioUrl = audioUrl
                                sttResult = null
                                sttProgress = "准备中..."
                                showSttDialog = true
                                isSttProcessing = true
                                coroutineScope.launch {
                                    com.yhchat.canary.utils.STTUtils.speechToText(
                                        context = context,
                                        audioUrl = audioUrl,
                                        onProgress = { progress -> sttProgress = progress }
                                    ).fold(
                                        onSuccess = { text ->
                                            sttResult = text
                                            sttProgress = "识别完成"
                                            isSttProcessing = false
                                        },
                                        onFailure = { error ->
                                            sttResult = null
                                            sttProgress = "识别失败: ${error.message}"
                                            isSttProcessing = false
                                        }
                                    )
                                }
                            },
                            onPlusOne = repeatText@ { msg ->
                                if (useProvider) {
                                    if (msg.contentType == 1) viewModel.sendMessage(msg.content.text.orEmpty())
                                    return@repeatText
                                }
                                // +1 发送同样消息

                                when (msg.contentType) {
                                    1, 3, 8 -> {
                                        // 文本/Markdown/HTML消息
                                        msg.content.text?.let { text ->
                                            viewModel.sendMessage(
                                                text = text,
                                                contentType = msg.contentType,
                                                isSendTextAllowEmptySetting = isSendTextAllowEmptySetting, // +1有必要允许发送空文本消息吗，嗯也许用来+1发送别人发的引用消息吧。嗯似乎引用消息的+1还没做好
                                            )
                                            Toast.makeText(context, "+1 文本消息已发送", Toast.LENGTH_SHORT).show()
                                        } ?: Toast.makeText(context, "消息内容为空", Toast.LENGTH_SHORT).show()
                                    }
                                    2 -> {
                                        // 图片消息 - 使用imageUrl发送
                                        msg.content.imageUrl?.let { imageUrl ->
                                            val width = msg.content.width?.toInt() ?: 0
                                            val height = msg.content.height?.toInt() ?: 0
                                            val fileSize = msg.content.fileSize ?: 0L

                                            viewModel.sendImageByUrl(imageUrl, width, height, fileSize)
                                            Toast.makeText(context, "+1 图片消息已发送", Toast.LENGTH_SHORT).show()
                                        } ?: Toast.makeText(context, "图片链接为空", Toast.LENGTH_SHORT).show()
                                    }
                                    4 -> {
                                        // 文件消息
                                        val fileName = msg.content.fileName
                                        val fileUrl = msg.content.fileUrl
                                        val fileSize = msg.content.fileSize

                                        if (!fileName.isNullOrEmpty() && !fileUrl.isNullOrEmpty()) {
                                            viewModel.sendFileByUrl(fileName, fileUrl, fileSize ?: 0L)
                                            Toast.makeText(context, "+1 文件消息已发送", Toast.LENGTH_SHORT).show()
                                        } else {
                                            Toast.makeText(context, "文件信息不完整", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                    6 -> {
                                        // 文章消息
                                        val postId = msg.content.postId
                                        val postTitle = msg.content.postTitle
                                        val postContent = msg.content.postContent
                                        val postContentType = msg.content.postContentType

                                        if (!postId.isNullOrEmpty()) {
                                            viewModel.sendPostMessage(
                                                postId = postId,
                                                postTitle = postTitle ?: "",
                                                postContent = postContent ?: "",
                                                postType = postContentType ?: "1"
                                            )
                                            Toast.makeText(context, "+1 文章消息已发送", Toast.LENGTH_SHORT).show()
                                        } else {
                                            Toast.makeText(context, "文章ID为空", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                    7 -> {
                                        // 表情消息（个人表情或表情包贴纸）
                                        val expressionId = msg.content.expressionId
                                        val stickerPackId = msg.content.stickerPackId
                                        val stickerItemId = msg.content.stickerItemId
                                        val imageUrl = msg.content.imageUrl

                                        when {
                                            !expressionId.isNullOrEmpty() && expressionId != "0" -> {
                                                // 个人收藏表情
                                                if (!imageUrl.isNullOrEmpty()) {
                                                    val expression = com.yhchat.canary.data.model.Expression(
                                                        id = expressionId.toLongOrNull() ?: 0L,
                                                        url = imageUrl,
                                                        urlOriginal = imageUrl,
                                                        createTime = System.currentTimeMillis(),
                                                        createBy = userId
                                                    )
                                                    viewModel.sendExpressionMessage(expression)
                                                    Toast.makeText(context, "+1 表情已发送", Toast.LENGTH_SHORT).show()
                                                } else {
                                                    Toast.makeText(context, "表情链接为空", Toast.LENGTH_SHORT).show()
                                                }
                                            }
                                            stickerPackId != null && stickerPackId != 0L && stickerItemId != null && stickerItemId != 0L -> {
                                                // 表情包贴纸
                                                if (!imageUrl.isNullOrEmpty()) {
                                                    val stickerUrl = msg.content.stickerUrl ?: imageUrl
                                                    val stickerItem = com.yhchat.canary.data.model.StickerItem(
                                                        id = stickerItemId,
                                                        name = "表情贴纸",
                                                        url = stickerUrl,
                                                        stickerPackId = stickerPackId,
                                                        createBy = userId,
                                                        createTime = System.currentTimeMillis()
                                                    )
                                                    viewModel.sendStickerMessage(stickerItem)
                                                    Toast.makeText(context, "+1 表情包已发送", Toast.LENGTH_SHORT).show()
                                                } else {
                                                    Toast.makeText(context, "表情包链接为空", Toast.LENGTH_SHORT).show()
                                                }
                                            }
                                            else -> {
                                                Toast.makeText(context, "表情信息不完整", Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    }
                                    10 -> {
                                        // 视频消息
                                        msg.content.videoUrl?.let { videoUrl ->
                                            viewModel.sendVideoByUrl(videoUrl)
                                            Toast.makeText(context, "+1 视频消息已发送", Toast.LENGTH_SHORT).show()
                                        } ?: Toast.makeText(context, "视频链接为空", Toast.LENGTH_SHORT).show()
                                    }
                                    11 -> {
                                        // 语音消息
                                        val audioUrl = msg.content.audioUrl
                                        val audioTime = msg.content.audioTime

                                        if (!audioUrl.isNullOrEmpty() && audioTime != null) {
                                            viewModel.sendAudioByUrl(audioUrl, audioTime)
                                            Toast.makeText(context, "+1 语音消息已发送", Toast.LENGTH_SHORT).show()
                                        } else {
                                            Toast.makeText(context, "语音信息不完整", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                    else -> {
                                        android.util.Log.w("ChatScreen", "⚠️ 不支持+1此类型消息: contentType=${msg.contentType}")
                                        Toast.makeText(context, "暂不支持+1此类型消息", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            },
                            onQuoteMessageClick = { quoteMsgId ->
                                viewModel.loadMessageByIdAndScroll(quoteMsgId, targetMsgSeq = -1L)
                            },
                            memberPermission = memberPermission,
                            groupOwnerId = groupOwnerId,
                            groupAdminIds = groupAdminIds,
                            isCollapsed = collapsedMessageIds.contains(message.msgId),
                            onToggleCollapse = { viewModel.toggleMessageCollapse(message.msgId) }
                        )
                    }

                    when (pagingItems.loadState.append) {
                        is LoadState.Loading -> item(
                            key = "chat-paging-append-loading",
                            contentType = "paging-loading"
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(24.dp))
                            }
                        }
                        is LoadState.Error -> item(
                            key = "chat-paging-append-error",
                            contentType = "paging-error"
                        ) {
                            TextButton(
                                onClick = { pagingItems.retry() },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("加载更早消息失败，点击重试", modifier = Modifier.chatWallpaperLabel(),
                                    color = chatWallpaperTextColor(MaterialTheme.colorScheme.primary))
                            }
                        }
                        else -> Unit
                    }

                    val refreshError = pagingItems.loadState.refresh as? LoadState.Error
                    if (refreshError != null) {
                        item(key = "chat-paging-refresh-error", contentType = "paging-error") {
                            TextButton(
                                onClick = { pagingItems.retry() },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                val refreshErrorMessage = refreshError.error.message ?: "未知错误"
                                Text("消息加载失败，点击重试：$refreshErrorMessage", modifier = Modifier.chatWallpaperLabel(),
                                    color = chatWallpaperTextColor(MaterialTheme.colorScheme.primary))
                            }
                        }
                    }

                    // 空状态仅在首屏加载成功且没有实时消息时显示。
                    if (messages.isEmpty() && pagingItems.loadState.refresh is LoadState.NotLoading) {
                        item(key = "chat-empty-state", contentType = "empty-state") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(32.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "暂无消息\n开始对话吧",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = chatWallpaperTextColor(MaterialTheme.colorScheme.onSurfaceVariant),
                                    modifier = Modifier.chatWallpaperLabel(),
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                }
            }

            // "回到最新消息"浮动按钮
            androidx.compose.animation.AnimatedVisibility(
                visible = showScrollToBottomButton,
                enter = slideInVertically { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut(),
                modifier = Modifier
                    .fillMaxSize()
                    .wrapContentSize(Alignment.BottomEnd)
                    .padding(
                        start = 16.dp,
                        top = 16.dp,
                        end = 16.dp,
                        bottom = bottomOverlayPadding + 16.dp
                    )
            ) {
                FloatingActionButton(
                    onClick = {
                        coroutineScope.launch {
                            shouldStickToBottom = true
                            pendingAutoScrollToBottom = false
                            // 滚动到最新消息（索引0，因为是 reverseLayout）
                            listState.scrollToItem(0)
                        }
                    },
                    modifier = Modifier.size(48.dp),
                    containerColor = MaterialTheme.colorScheme.primary
                ) {
                    Icon(
                        imageVector = Icons.Default.KeyboardArrowDown,
                        contentDescription = "回到最新消息"
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .onSizeChanged { bottomOverlayHeightPx = it.height }
                .background(if (isMultiSelectMode) chatChromeColor(inputBackdropColor, hasWallpaper) else if (inputSolid) chatBackdropColor else Color.Transparent)
                .clipToBounds()
                .then(
                    if (!isMultiSelectMode && inputBackdropEnabled) Modifier.hazeEffect(inputBackdropState) {
                        backgroundColor = chatBackdropColor
                        tints = listOf(HazeTint(inputBackdropColor.copy(alpha = 0.28f)))
                        blurRadius = inputBackgroundBlurRadius.coerceIn(1f, 60f).dp
                        progressive = if (chatRegionProgressive(inputBackgroundMode, backgroundBlurType)) {
                            inputMap.value ?: dev.chrisbanes.haze.HazeProgressive.verticalGradient(startIntensity = if (inputBlurReverse) 1f else 0f, endIntensity = if (inputBlurReverse) 0f else 1f)
                        } else null
                        noiseFactor = 0f
                        fallbackTint = HazeTint(inputBackdropColor.copy(alpha = 0.7f))
                    } else Modifier
                )
                .chatInputGradient(!isMultiSelectMode && !inputSolid && inputGradientEnabled,
                    (if (inputCustomColorEnabled) parseChatGradientColor(inputCustomColor) else null) ?: inputBackdropColor, inputGradientStrength)
        ) {
        // 菜单按钮栏（仅群聊显示，且设置允许）
        val showMenuButtons by rememberBooleanPreference("chat_settings", "show_menu_buttons", true)
        if (chatType == 2 && uiState.menuButtons.isNotEmpty() && showMenuButtons) {
            com.yhchat.canary.ui.components.MenuButtonBar(
                menuButtons = uiState.menuButtons,
                onButtonClick = { button ->
                    val buttonValue = button.content

                    // 检查按钮值是否是可处理的链接
                    when {
                        com.yhchat.canary.utils.UnifiedLinkHandler.isHandleableLink(buttonValue) -> {
                            // 使用 UnifiedLinkHandler 处理 yunhu://, yhfx 分享链接, yhchat.com 文章链接
                            com.yhchat.canary.utils.UnifiedLinkHandler.handleLink(context, buttonValue)
                        }
                        (buttonValue as String).startsWith("http://") || (buttonValue as String).startsWith("https://") -> {
                            // 其他 HTTP/HTTPS 链接，使用系统浏览器打开
                            try {
                                val intent = android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(buttonValue))
                                context.startActivity(intent)
                            } catch (e: Exception) {
                                android.widget.Toast.makeText(context, "无法打开链接", android.widget.Toast.LENGTH_SHORT).show()
                            }
                        }
                        else -> {
                            // 不是链接，发送按钮请求
                            viewModel.clickMenuButton(button)
                        }
                    }
                }
            )
        }

        // 底部栏：多选模式 vs 输入模式
        if (isMultiSelectMode) {
            // 多选模式底部操作栏（带上浮动画）
            AnimatedVisibility(
                visible = true,
                enter = slideInVertically(
                    initialOffsetY = { it },
                    animationSpec = tween(300)
                ) + fadeIn(animationSpec = tween(300)),
                exit = slideOutVertically(
                    targetOffsetY = { it },
                    animationSpec = tween(200)
                ) + fadeOut(animationSpec = tween(200))
            ) {
                MultiSelectBottomBar(
                    selectedCount = selectedMessageIds.size,
                    onForward = {
                        // 批量转发：打开「选择会话」Activity（不再是 bottom sheet）
                        if (selectedMessageIds.isNotEmpty()) {
                            val selectedMessages = messages.filter { selectedMessageIds.contains(it.msgId) }
                            SendToChatActivity.start(
                                context = context,
                                content = SendToChatContent.ForwardMessage(
                                    msgIds = selectedMessages.map { it.msgId },
                                    sourceChatType = chatType
                                ),
                                title = "转发至"
                            )
                        }
                    },
                    onGenerateImage = {
                        // 生成图片
                        if (selectedMessageIds.isNotEmpty()) {
                            isGeneratingImage = true
                            coroutineScope.launch {
                                try {
                                    val selectedMessages = messages
                                        .filter { selectedMessageIds.contains(it.msgId) }
                                        .sortedBy { it.sendTime }
                                    val bitmap = generateMessagesImage(
                                        context = context,
                                        messages = selectedMessages,
                                        chatName = chatName
                                    )
                                    generatedImageBitmap = bitmap
                                    showImagePreviewDialog = true
                                } catch (e: Exception) {
                                    android.util.Log.e("ChatScreen", "生成图片失败", e)
                                    Toast.makeText(context, "生成图片失败: ${e.message}", Toast.LENGTH_SHORT).show()
                                } finally {
                                    isGeneratingImage = false
                                }
                            }
                        }
                    },
                    onRecall = {
                        // 批量撤回
                        if (selectedMessageIds.isNotEmpty()) {
                            val selectedMessages = messages.filter { it.msgId in selectedMessageIds }
                            viewModel.recallMessagesBatch(
                                msgIds = selectedMessageIds.toList(),
                                originalMessages = selectedMessages
                            )
                            Toast.makeText(context, "正在撤回 ${selectedMessageIds.size} 条消息...", Toast.LENGTH_SHORT).show()
                            isMultiSelectMode = false
                            selectedMessageIds = emptySet()
                        }
                    },
                    onClose = {
                        isMultiSelectMode = false
                        selectedMessageIds = emptySet()
                    },
                    modifier = Modifier.navigationBarsPadding()
                )
            }
        } else {
            // 上传附件时的进度条
            if (uiState.uploadProgress != null) {
                androidx.compose.animation.AnimatedVisibility(
                    visible = true,
                    enter = androidx.compose.animation.expandVertically(),
                    exit = androidx.compose.animation.shrinkVertically()
                ) {
                    androidx.compose.foundation.layout.Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                    ) {
                        androidx.compose.foundation.layout.Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            androidx.compose.foundation.layout.Row(
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                androidx.compose.material3.Text(
                                    text = "正在上传附件...",
                                    style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                                    color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                androidx.compose.foundation.layout.Spacer(modifier = Modifier.width(8.dp))
                                androidx.compose.material3.Text(
                                    text = "${(uiState.uploadProgress!! * 100).toInt()}%",
                                    style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                                    color = androidx.compose.material3.MaterialTheme.colorScheme.primary
                                )
                            }
                            androidx.compose.material3.IconButton(
                                onClick = { viewModel.cancelUpload() },
                                modifier = Modifier.size(24.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "取消上传",
                                    modifier = Modifier.size(16.dp),
                                    tint = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        androidx.compose.foundation.layout.Spacer(modifier = Modifier.height(4.dp))
                        androidx.compose.material3.LinearProgressIndicator(
                            progress = { uiState.uploadProgress ?: 0f },
                            modifier = Modifier.fillMaxWidth().height(2.dp),
                            color = androidx.compose.material3.MaterialTheme.colorScheme.primary,
                            trackColor = androidx.compose.material3.MaterialTheme.colorScheme.primaryContainer
                        )
                    }
                }
            }

        // 底部输入栏
            ChatInputBar(
                basicActionsOnly = useProvider,
                onVoiceAttachment = if (useProvider) ({ uri -> viewModel.sendVoiceAttachment(chatId, uri) }) else null,
                innerBlurModifier = inputInnerBlurModifier,
                text = inputText,
                onTextChange = { if (!editSubmitting) inputText = it },
                isEditing = messageToEdit != null,
                editingOriginalText = messageToEdit?.content?.text.orEmpty(),
                editSubmitting = editSubmitting,
                onCancelEdit = { if (!editSubmitting) finishEditing() },
                onSendMessage = {
                    val editing = messageToEdit
                    if (editing != null) {
                        if (!editSubmitting && inputText.isNotBlank()) {
                            editSubmitting = true
                            viewModel.editMessage(
                                chatId = chatId, chatType = chatType, msgId = editing.msgId,
                                content = inputText, contentType = selectedMessageType,
                                quoteMsgId = editing.quoteMsgId, quoteMsgText = editing.content.quoteMsgText,
                                quoteImageUrl = editing.content.quoteImageUrl, quoteImageName = editing.content.quoteImageName,
                                quoteVideoUrl = editing.content.quoteVideoUrl, quoteVideoTime = editing.content.quoteVideoTime,
                                buttons = editing.content.buttons,
                                originalMessage = editing,
                                onFinished = { success ->
                                    editSubmitting = false
                                    if (success && messageToEdit?.msgId == editing.msgId) finishEditing()
                                }
                            )
                        }
                    } else if (inputText.isNotEmpty()||isSendTextAllowEmptySetting) {
                        val messageText = inputText

                        // 解析@用户，提取用户ID列表
                        val mentionedIdsList = if (useProvider) {
                            mentionedUsers.filterValues { name ->
                                messageText.contains("@$name ") || messageText.endsWith("@$name")
                            }.keys.toList()
                        } else {
                            Regex("@([^\\s@]+)").findAll(messageText).mapNotNull { match ->
                                mentionedUsers.entries.find { it.value == match.groupValues[1] }?.key
                            }.toList()
                        }
                        val sentQuoteId = quotedMessageId

                        // 根据选择的消息类型发送消息，带上引用信息、指令ID和@用户列表
                        viewModel.sendMessage(
                            text = messageText,
                            contentType = selectedMessageType,
                            quoteMsgId = quotedMessageId,
                            quoteMsgText = quotedMessageText,
                            quoteImageUrl = quotedImageUrl,
                            quoteImageName = quotedImageName,
                            quoteVideoUrl = quotedVideoUrl,
                            quoteVideoTime = quotedVideoTime,
                            commandId = selectedInstruction?.id,  // 传递指令ID
                            mentionedIds = if (mentionedIdsList.isNotEmpty()) mentionedIdsList else null,  // 传递@用户ID列表
                            onSuccess = sent@ {
                                if (useProvider && (inputText != messageText || quotedMessageId != sentQuoteId)) return@sent
                                inputText = ""
                                // 清除@用户映射
                                mentionedUsers = emptyMap()
                                // 发送后重置为默认类型
                                selectedMessageType = defaultSendMessageType
                                // 清除引用状态
                                quotedMessageId = null
                                quotedMessageText = null
                                quotedImageUrl = null
                                quotedImageName = null
                                quotedVideoUrl = null
                                quotedVideoTime = null
                                // 清除选中的指令
                                selectedInstruction = null
                                // 发送消息后自动滚动到最新消息
                                coroutineScope.launch {
                                    shouldStickToBottom = true
                                    pendingAutoScrollToBottom = false
                                    listState.scrollToItem(0)
                                }
                                // 发送成功后清除草稿
                                viewModel.clearDraft()
                            },
                            onError = { error: String ->
                                // 发送失败，保留输入框内容
                                android.util.Log.e("ChatScreen", "发送消息失败: $error")
                                // 可以选择显示Toast提示
                                // android.widget.Toast.makeText(context, "发送失败: $error", android.widget.Toast.LENGTH_SHORT).show()
                            },
                            isSendTextAllowEmptySetting = isSendTextAllowEmptySetting
                        )
                    }
                },
                onImageClick = {
                    // 使用从ChatActivity传递的回调
                    onImagePickerClick()
                },
                onFileClick = {
                    // 使用从ChatActivity传递的回调
                    onFilePickerClick()
                },
                onVideoClick = {
                    // 使用从ChatActivity传递的回调
                    onVideoPickerClick()
                },
                onVoiceMessageSend = { fileKey, fileHash, fileSize, audioDuration ->
                    android.util.Log.w(
                        "ChatScreen",
                        "🎤 voice message sent: chatId=$chatId chatType=$chatType key=$fileKey hash=$fileHash size=$fileSize duration=$audioDuration"
                    )
                },
                onDraftChange = { draftText ->
                    if (!useProvider && messageToEdit == null) viewModel.sendDraftInput(draftText)
                },
                onCameraClick = {
                    // 使用从ChatActivity传递的回调
                    onCameraClick()
                },
                selectedMessageType = selectedMessageType,
                onMessageTypeChange = if (useProvider) null else ({ newType ->
                    // 只能选择一个类型，点击已选中的类型则取消（回到文本）
                    if (!editSubmitting) selectedMessageType = if (messageToEdit != null) newType else if (selectedMessageType == newType) 1 else newType
                }),
                quotedMessageText = if (messageToEdit == null) quotedMessageText else null,
                onClearQuote = {
                    quotedMessageId = null
                    quotedMessageText = null
                    quotedImageUrl = null
                    quotedImageName = null
                    quotedVideoUrl = null
                    quotedVideoTime = null
                },
                onExpressionClick = { expression ->
                    // 发送表情消息（contentType=7）
                    viewModel.sendExpressionMessage(
                        expression = expression,
                        quoteMsgId = quotedMessageId,
                        quoteMsgText = quotedMessageText,
                        quoteImageUrl = quotedImageUrl,
                        quoteImageName = quotedImageName,
                        quoteVideoUrl = quotedVideoUrl,
                        quoteVideoTime = quotedVideoTime
                    )
                    // 清除引用状态
                    quotedMessageId = null
                    quotedMessageText = null
                    quotedImageUrl = null
                    quotedImageName = null
                    quotedVideoUrl = null
                    quotedVideoTime = null
                },
                onStickerClick = { stickerItem ->
                    // 发送表情包贴纸消息（contentType=7）
                    viewModel.sendStickerMessage(
                        stickerItem = stickerItem,
                        quoteMsgId = quotedMessageId,
                        quoteMsgText = quotedMessageText,
                        quoteImageUrl = quotedImageUrl,
                        quoteImageName = quotedImageName,
                        quoteVideoUrl = quotedVideoUrl,
                        quoteVideoTime = quotedVideoTime
                    )
                    // 清除引用状态
                    quotedMessageId = null
                    quotedMessageText = null
                    quotedImageUrl = null
                    quotedImageName = null
                    quotedVideoUrl = null
                    quotedVideoTime = null
                },
                onInstructionClick = { instruction ->

                    // 根据指令类型处理
                    when (instruction.type) {
                        1 -> {
                            // 普通指令：应用默认文本（如果有）
                            selectedInstruction = instruction
                            if (instruction.defaultText.isNotEmpty() && inputText.isBlank()) {
                                inputText = instruction.defaultText
                            }
                        }
                        2 -> {
                            // 直发指令：发送 "/{指令名称}"
                            val textToSend = "/${instruction.name}"

                            // 立即发送消息
                            selectedInstruction = instruction
                            viewModel.sendMessage(
                                text = textToSend,
                                contentType = selectedMessageType,
                                quoteMsgId = quotedMessageId,
                                quoteMsgText = quotedMessageText,
                                quoteImageUrl = quotedImageUrl,
                                quoteImageName = quotedImageName,
                                quoteVideoUrl = quotedVideoUrl,
                                quoteVideoTime = quotedVideoTime,
                                commandId = instruction.id,
                                isSendTextAllowEmptySetting = isSendTextAllowEmptySetting,// 这里有必要允许发送空文本消息吗，Bot的直发指令应该不能是空文本吧
                            )
                            inputText = ""
                            selectedInstruction = null
                            quotedMessageId = null
                            quotedMessageText = null
                            quotedImageUrl = null
                            quotedImageName = null
                            quotedVideoUrl = null
                            quotedVideoTime = null
                        }
                        5 -> {
                            // 表单指令：打开表单填写Activity
                            com.yhchat.canary.ui.bot.InstructionFormActivity.start(
                                context = context,
                                instruction = instruction,
                                chatId = chatId,
                                chatType = chatType,
                                chatName = chatName
                            )
                        }
                        else -> {
                            android.util.Log.w("ChatScreen", "⚠️ 未知指令类型: ${instruction.type}")
                            // 其他类型指令暂不处理
                            selectedInstruction = instruction
                        }
                    }
                },
                groupId = if (!useProvider && chatType == 2) chatId else null,  // 云湖群成员选择器
                botId = if (!useProvider && chatType == 3) chatId else null,
                selectedInstruction = selectedInstruction,  // 传递选中的指令
                onClearInstruction = {
                    selectedInstruction = null
                },
                focusRequester = inputFocusRequester,  // 传递焦点请求器
                shouldShowKeyboard = shouldShowKeyboard,  // 传递键盘显示状态
                chatId = chatId,
                chatType = chatType.toLong(),
                voiceViewModel = voiceMessageViewModel,
                modifier = Modifier
                    .navigationBarsPadding()  // 自适应导航栏
                    .padding(
                        start = 0.dp,  // 去掉左右padding让输入框占满宽度
                        end = 0.dp,
                        top = 1.dp,
                        bottom = 0.dp  // 导航栏padding已处理
                    )
            )
        }  // 闭合else（输入模式）
        }  // 闭合底部悬浮控件列
        }  // 闭合消息列表叠层区域
        }  // 闭合Column
        Column(
            modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth()
                .onSizeChanged { topOverlayHeightPx = it.height }
                .zIndex(3f)
        ) {
            ChatTopScrim(
                hasWallpaper, wallpaperDarkText,
                modifier = if (topBlurEnabled && !hideTopAppBar) Modifier.hazeEffect(inputBackdropState) {
                    backgroundColor = chatBackdropColor
                    blurRadius = topBlurRadius.coerceIn(1f, 60f).dp
                    progressive = if (chatRegionProgressive(topBackgroundMode, topBlurType)) {
                        topMap.value ?: dev.chrisbanes.haze.HazeProgressive.verticalGradient(
                            startIntensity = if (topBlurReverse) 0f else 1f,
                            endIntensity = if (topBlurReverse) 1f else 0f
                        )
                    } else null
                    tints = emptyList()
                    noiseFactor = 0f
                    fallbackTint = HazeTint((if (hasWallpaper && !wallpaperDarkText) Color.Black else if (hasWallpaper) Color.White else chatBackdropColor).copy(alpha = 0.8f))
                } else Modifier,
                blurred = topBlurEnabled && !hideTopAppBar,
                gradientEnabled = topGradientEnabled,
                gradientStrength = topGradientStrength,
                customGradientColor = if (topCustomColorEnabled) parseChatGradientColor(topCustomColor) else null,
                backgroundMode = effectiveTopMode
            ) {
                CompositionLocalProvider(LocalChatWallpaper provides (hasWallpaper && topGradientEnabled && effectiveTopMode != "solid")) {
                if (!hideTopAppBar) {
                    ChatTopAppBar(
                        chatId = chatId,
                        chatType = chatType,
                        chatName = chatName,
                        avatarUrl = chatAvatarUrl,
                        uiState = uiState,
                        enableDetails = !useProvider,
                        onProviderDetails = if (useProvider) ({
                            if (chatType == 2) {
                                groupDetails.launch(GroupInfoActivity.createIntent(context, chatId, chatName))
                            } else resolvingPeer = true
                        }) else null,
                        showTtsButton = !useProvider && showTtsButton,
                        showRefreshButton = showRefreshButton,
                        showLiveButton = liveEnabled && liveRoomsState.rooms.isNotEmpty(),
                        onBackClick = onBackClick,
                        onRefreshClick = { viewModel.refreshLatestMessages() },
                        onTtsClick = { showFloatingTtsWindow = true },
                        onLiveClick = {
                            showLiveRoomsSheet = true
                            liveRoomsViewModel.refresh(groupId = chatId)
                        }
                    )
                } else {
                    Spacer(Modifier.fillMaxWidth().height(statusBarHeight))
                }
                }
            }
        com.yhchat.canary.ui.chat.ChatComponents.MiniAudioPlayerBar(
            modifier = Modifier.zIndex(2.5f)
        )


        val boardBackdropModifier = Modifier.zIndex(2f).then(
                if (groupBoardBlurEnabled) Modifier.hazeEffect(inputBackdropState) {
                    backgroundColor = chatBackdropColor
                    blurRadius = groupBoardBlurRadius.coerceIn(1f, 60f).dp
                    progressive = if (chatRegionProgressive(boardBackgroundMode, groupBoardBlurType)) {
                        groupBoardMap.value ?: dev.chrisbanes.haze.HazeProgressive.verticalGradient(
                            startIntensity = if (groupBoardBlurReverse) 0f else 1f,
                            endIntensity = if (groupBoardBlurReverse) 1f else 0f
                        )
                    } else null
                    tints = emptyList()
                    noiseFactor = 0f
                    fallbackTint = HazeTint((if (hasWallpaper && !wallpaperDarkText) Color.Black else if (hasWallpaper) Color.White else chatBackdropColor).copy(alpha = 0.8f))
                } else Modifier
            )
        CompositionLocalProvider(LocalChatBoardBackgroundMode provides effectiveBoardMode) {
        // 单个机器人看板区域
        SingleBotBoardSection(
            chatId = chatId,
            chatType = chatType,
            uiState = uiState,
            onOpenBotLlmParams = { botId -> editingBotLlmParamsBotId = botId },
            modifier = boardBackdropModifier,
            onImageClick = { url ->
                currentImageUrl = url
                galleryMessageId = null
                currentImageGallery = listOf(url)
                currentImageIndex = 0
                showImageViewer = true
            }
        )

        // 群聊中的机器人看板列表
        GroupBotBoardsSection(
            chatType = chatType,
            groupBots = uiState.groupBots,
            groupBotBoards = uiState.groupBotBoards,
            botLlmRefParams = uiState.botLlmRefParams.associate { it.botId to it.botNickname },
            botLlmParamValues = uiState.botLlmParamValues,
            onOpenBotLlmParams = { botId -> editingBotLlmParamsBotId = botId },
            modifier = boardBackdropModifier,
            onImageClick = { url ->
                currentImageUrl = url
                galleryMessageId = null
                currentImageGallery = listOf(url)
                currentImageIndex = 0
                showImageViewer = true
            }
        )

        } // Shared board appearance

        // 错误信息
        uiState.error?.let { error ->
            Card(
                modifier = Modifier
                    .zIndex(2f)
                    .fillMaxWidth()
                    .padding(8.dp),
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = error,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = { viewModel.clearError() }
                    ) {
                        Text("关闭")
                    }
                }
            }
        }

        } // Top overlay
        } // Full-window content and chrome
        }  // 闭合Surface
    }  // 闭合Box（聊天背景容器）
    } // LocalChatWallpaper

    // 图片预览器
    if (showImageViewer && !currentImageUrl.isNullOrEmpty()) {
        val dismissViewer = {
            showImageViewer = false
            currentImageUrl = null
            currentImageGallery = emptyList()
            currentImageIndex = 0
            galleryMessageId = null
        }
        if (galleryMessageId != null) {
            com.yhchat.canary.ui.components.ChatImageViewer(
                chatId = chatId,
                chatType = chatType,
                initialMessages = messages,
                initialMessageId = galleryMessageId!!,
                fallbackUrl = currentImageUrl!!,
                onDismiss = dismissViewer
            )
        } else {
            ImageViewer(
                imageUrls = currentImageGallery.ifEmpty { listOf(currentImageUrl!!) },
                initialIndex = currentImageIndex,
                onDismiss = dismissViewer
            )
        }
    }

    // .splitfiles 清单的下载还原弹窗
    pendingSplitManifest?.let { manifest ->
        com.yhchat.canary.ui.chat.ChatComponents.SplitFileDownloadDialog(
            context = context,
            manifest = manifest,
            onDismiss = { pendingSplitManifest = null }
        )
    }

    val selectedBotLlmId = editingBotLlmParamsBotId
    if (selectedBotLlmId != null) {
        val llmValues = uiState.botLlmParamValues[selectedBotLlmId].orEmpty()
        if (llmValues.isNotEmpty()) {
            val llmName = uiState.botLlmRefParams
                .firstOrNull { it.botId == selectedBotLlmId }
                ?.botNickname
                .orEmpty()
            BotLlmParamsDialog(
                botName = llmName,
                params = llmValues,
                onDismiss = { editingBotLlmParamsBotId = null },
                onInputChange = { paramId, value ->
                    viewModel.updateBotLlmInputValue(selectedBotLlmId, paramId, value)
                },
                onSelectChange = { paramId, value ->
                    viewModel.updateBotLlmSelectValue(selectedBotLlmId, paramId, value)
                }
            )
        }
    }

    // 语音转文字对话框
    if (showSttDialog) {
        SpeechToTextDialog(
            isProcessing = isSttProcessing,
            progress = sttProgress,
            result = sttResult,
            onDismiss = {
                showSttDialog = false
                sttAudioUrl = null
                sttResult = null
                sttProgress = ""
                isSttProcessing = false
            },
            onCopyResult = { text ->
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                val clip = android.content.ClipData.newPlainText("stt_result", text)
                clipboard.setPrimaryClip(clip)
                Toast.makeText(context, "已复制识别结果", Toast.LENGTH_SHORT).show()
            },
            onInsertToInput = { text ->
                inputText = if (inputText.isEmpty()) text else "$inputText $text"
                showSttDialog = false
                sttAudioUrl = null
                sttResult = null
                sttProgress = ""
                isSttProcessing = false
            }
        )
    }

    // 生成图片加载中指示器
    if (isGeneratingImage) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text("生成中...") },
            text = {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }
            },
            confirmButton = {}
        )
    }

    // 消息图片预览对话框
    if (showImagePreviewDialog && generatedImageBitmap != null) {
        MessageImagePreviewDialog(
            bitmap = generatedImageBitmap!!,
            selectedCount = selectedMessageIds.size,
            chatName = chatName,
            onDismiss = {
                showImagePreviewDialog = false
                generatedImageBitmap?.recycle()
                generatedImageBitmap = null
            },
            onSave = {
                coroutineScope.launch {
                    val success = saveBitmapToGallery(context, generatedImageBitmap!!)
                    Toast.makeText(
                        context,
                        if (success) "图片已保存到 Pictures/YhChat" else "保存失败",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        )
    }

    if (showLiveRoomsSheet && liveEnabled) {
        LiveRoomsBottomSheet(
            rooms = liveRoomsState.rooms,
            isLoading = liveRoomsState.isLoading,
            joiningRoomId = liveRoomsState.joiningRoomId,
            error = liveRoomsState.error,
            onDismiss = { showLiveRoomsSheet = false },
            onRetry = {
                liveRoomsViewModel.clearError()
                liveRoomsViewModel.refresh(groupId = chatId)
            },
            onJoin = { room ->
                liveRoomsViewModel.join(room)
            }
        )
    }


    // 浮动TTS窗口
    TtsFloatingWindow(
        visible = !useProvider && showFloatingTtsWindow,
        chatId = chatId,
        chatType = chatType,
        quotedMessageId = quotedMessageId,
        quotedMessageText = quotedMessageText,
        quotedImageUrl = quotedImageUrl,
        quotedImageName = quotedImageName,
        quotedVideoUrl = quotedVideoUrl,
        quotedVideoTime = quotedVideoTime,
        viewModel = viewModel,
        onClose = { showFloatingTtsWindow = false },
        onQuoteClear = {
            quotedMessageId = null
            quotedMessageText = null
            quotedImageUrl = null
            quotedImageName = null
            quotedVideoUrl = null
            quotedVideoTime = null
        }
    )


    } // LocalChatWallpaperColors
    } // MaterialTheme: includes chat dialogs and sheets
}

private data class RenderedChatMessage(
    val message: ChatMessage,
    val pagingIndex: Int?
)

private fun mergePagedAndLiveMessages(
    pagedMessages: List<ChatMessage>,
    liveMessages: List<ChatMessage>,
    deletedMessageIds: Set<String>
): List<RenderedChatMessage> {
    val byIdentity = linkedMapOf<String, RenderedChatMessage>()
    pagedMessages.forEachIndexed { index, message ->
        if (message.msgId !in deletedMessageIds) {
            byIdentity.putIfAbsent(
                buildStableMessageIdentity(message),
                RenderedChatMessage(message, pagingIndex = index)
            )
        }
    }
    liveMessages.forEach { message ->
        if (message.msgId !in deletedMessageIds) {
            val identity = buildStableMessageIdentity(message)
            val existing = byIdentity[identity]
            byIdentity[identity] = RenderedChatMessage(
                message = message,
                pagingIndex = existing?.pagingIndex
            )
        }
    }
    return byIdentity.values.sortedWith(
        compareByDescending<RenderedChatMessage> { it.message.sendTime }
            .thenByDescending { buildStableMessageIdentity(it.message) }
    )
}

private data class ListAnchorSnapshot(
    val messageKey: String,
    val scrollOffset: Int,
    val listIdentity: String
)

private fun buildChatImageGallery(messages: List<ChatMessage>): List<String> {
    return messages.asSequence()
        .mapNotNull { message ->
            when (message.contentType) {
                2 -> message.content.imageUrl?.takeIf { it.isNotBlank() }
                7 -> message.content.imageUrl?.takeIf { it.isNotBlank() }
                    ?: message.content.stickerUrl
                        ?.takeIf { it.isNotBlank() }
                        ?.let { if (it.startsWith("http")) it else "https://chat-img.jwznb.com/$it" }
                else -> null
            }
        }
        .distinct()
        .toList()
}

private fun buildMessageItemKeys(messages: List<ChatMessage>): List<String> {
    val keyUsageCount = mutableMapOf<String, Int>()
    return messages.map { message ->
        val baseKey = buildStableMessageIdentity(message)
        val usedCount = keyUsageCount.getOrDefault(baseKey, 0)
        keyUsageCount[baseKey] = usedCount + 1
        if (usedCount == 0) baseKey else "$baseKey#dup$usedCount"
    }
}

private fun buildMessageListIdentity(keys: List<String>): String {
    return keys.joinToString(separator = "\u001F")
}

private fun buildStableMessageIdentity(message: ChatMessage): String {
    if (message.msgId.isNotBlank()) {
        return "msg:${message.msgId}"
    }

    val msgSeq = message.msgSeq
    if (msgSeq != null && msgSeq > 0L) {
        return "seq:${message.chatId.orEmpty()}:${message.chatType ?: -1}:$msgSeq"
    }

    return buildString {
        append("fallback:")
        append(message.sender.chatId)
        append('|')
        append(message.sender.chatType)
        append('|')
        append(message.chatId.orEmpty())
        append('|')
        append(message.chatType ?: -1)
        append('|')
        append(message.recvId.orEmpty())
        append('|')
        append(message.direction)
        append('|')
        append(message.contentType)
        append('|')
        append(message.sendTime)
    }
}
