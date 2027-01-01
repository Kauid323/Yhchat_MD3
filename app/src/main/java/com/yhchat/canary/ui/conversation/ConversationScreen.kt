@file:OptIn(ExperimentalMaterial3Api::class)
package com.yhchat.canary.ui.conversation

import com.yhchat.canary.ui.components.ImageKind
import com.yhchat.canary.ui.components.imageKind

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.SideEffect
import com.yhchat.canary.ui.settings.ConversationSortSettings
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanIntentResult
import com.journeyapps.barcodescanner.ScanOptions
import com.yhchat.canary.R
import com.yhchat.canary.data.model.ChatType
import com.yhchat.canary.data.model.Conversation
import com.yhchat.canary.data.model.StickyItem
import com.yhchat.canary.data.websocket.ConnectionState
import com.yhchat.canary.ui.components.ImageLoadPolicy
import com.yhchat.canary.ui.components.ImageUtils
import com.yhchat.canary.ui.components.mainBottomInset
import com.yhchat.canary.ui.components.mainListPadding
import com.yhchat.canary.ui.components.mainScreenInsets
import com.yhchat.canary.ui.components.observeScrollForNavigation
import com.yhchat.canary.ui.components.rememberBooleanPreference
import com.yhchat.canary.ui.components.rememberScrollAwareNavigationState
import com.yhchat.canary.ui.components.rememberSharedPreferences
import com.yhchat.canary.ui.components.rememberStringPreference
import com.yhchat.canary.ui.profile.ProfileViewModel
import com.yhchat.canary.ui.search.ComprehensiveSearchActivity
import com.yhchat.canary.ui.search.SearchViewModel
import com.yhchat.canary.utils.QRCodeUtil
import com.yhchat.canary.utils.UnifiedLinkHandler
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@Composable
private fun ConversationProfileAvatar(userId: String, model: ConversationViewModel) {
    val context = LocalContext.current
    // 与 MainActivity 中的「我的」使用同一份分账号资料，侧栏刷新/换头像后同步更新。
    val profileModel = viewModel<ProfileViewModel>(key = "profile:$userId")
    val state by profileModel.uiState.collectAsStateWithLifecycle()
    val sidebar = LocalConversationOverlay.current.profileHidden
    val connection by ImageLoadPolicy.get(context).current.collectAsStateWithLifecycle()
    val online = connection.network != null
    LaunchedEffect(profileModel, sidebar, online) {
        // 侧栏首次加载由 ProfileScreen 负责；断网失败后恢复连接再重试。
        val current = profileModel.uiState.value
        if (current.userProfile == null && !current.isLoading &&
            (!sidebar || (online && current.error != null))) {
            profileModel.loadUserProfile()
        }
    }
    val profile = state.userProfile?.takeIf { it.userId == userId }
    val url = if (profile != null) profile.avatarUrl else {
        val saved by remember(model, userId) { model.savedAvatarUrl(userId) }
            .collectAsStateWithLifecycle(initialValue = null)
        saved
    }
    val request = remember(context, url) {
        url?.trim()?.takeIf { it.isNotEmpty() }?.let {
            ImageUtils.createAvatarImageRequest(context, it).newBuilder().crossfade(false).build()
        }
    }
    Box(
        Modifier.size(32.dp).clip(CircleShape)
            .background(MaterialTheme.colorScheme.primaryContainer)
            .border(2.dp, MaterialTheme.colorScheme.primary, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        val fallback: @Composable () -> Unit = {
            Icon(Icons.Default.Person, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
        }
        androidx.compose.runtime.key(online) {
            SubcomposeAsyncImage(
                model = request, contentDescription = "我的头像",
                modifier = Modifier.size(28.dp).clip(CircleShape), contentScale = ContentScale.Crop,
                loading = { fallback() }, error = { fallback() }
            )
        }
    }
}

/**
 * 会话列表界面
 */
@Composable
fun ConversationScreen(
    signedIn: Boolean,
    userId: String,
    onConversationClick: (String, Int, String, String?) -> Unit, // chatId, chatType, chatName, avatarUrl
    onSearchClick: () -> Unit,
    onSearchBoundsChanged: (androidx.compose.ui.geometry.Rect) -> Unit = {},
    onMenuClick: () -> Unit,
    onProfileClick: () -> Unit = {},
    viewModel: ConversationViewModel = viewModel(),
    modifier: Modifier = Modifier,
    navigationState: com.yhchat.canary.ui.components.ScrollAwareNavigationState? = null
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val rawConversations by viewModel.conversations.collectAsStateWithLifecycle()
    val conversations = rememberSortedConversations(rawConversations)
    val manualUnread by viewModel.manualUnread.collectAsStateWithLifecycle()
    val connection by viewModel.connectionState.collectAsStateWithLifecycle(initialValue = ConnectionState.Disconnected)
    val overlay = LocalConversationOverlay.current
    val pinRowState = rememberLazyListState()
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val gestures = remember(userId, overlay, viewModel, pinRowState, rtl) {
        ConversationGestures(overlay, viewModel, pinRowState, rtl)
    }
    val pinDragEnabled by rememberPinDragEnabled()
    val pinSource = if (pinDragEnabled && uiState.legacyPinOrder) viewModel.legacyStickyData else viewModel.serverStickyData
    val stickyData by pinSource.collectAsStateWithLifecycle()
    var showSorting by rememberSaveable { mutableStateOf(false) }
    val stickyLoading by viewModel.stickyLoading.collectAsStateWithLifecycle()
    
    // 读取显示置顶会话的设置
    val context = LocalContext.current
    val showStickyConversations by rememberBooleanPreference("display_settings", "show_sticky_conversations", true)
    val stickyLayoutMode by rememberStringPreference("display_settings", "sticky_layout_mode", "single_line")
    val stickyDisplayMode by rememberStringPreference("display_settings", "sticky_display_mode", "no_name")
    val stickyAlignment by rememberStringPreference("display_settings", "sticky_alignment", "center")
    val showStickyCollapseToggle by rememberBooleanPreference("display_settings", "show_sticky_collapse_toggle", true)
    var isStickyExpanded by rememberSaveable { mutableStateOf(true) }

    // 列表状态
    val listState = rememberLazyListState()
    val searchListState = rememberLazyListState()
    
    // 监听滚动状态，自动隐藏/显示导航栏
    if (navigationState != null) {
        observeScrollForNavigation(listState, navigationState)
    }

    val syncing = uiState.syncing || stickyLoading || uiState.updatingPins
    var refreshing by remember(userId) { mutableStateOf(false) }
    LaunchedEffect(syncing, refreshing) { if (!syncing) refreshing = false }

    // 协程作用域
    val coroutineScope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    
    val savedPins = stickyData?.sticky.orEmpty()
    val stickyChatIds = remember(savedPins) { savedPins.map { it.chatId }.toSet() }
    val moving = overlay.floating?.takeUnless { it.badge }
    val stickyList = remember(savedPins, moving, gestures.slot) {
        previewPins(savedPins, moving?.chat, gestures.slot)
    }
    val pinOrder = remember(stickyList) { stickyList.map { it.chatId } }
    SideEffect { gestures.syncPins(pinOrder, stickyLayoutMode, moving != null) }
    PinDragScroll(gestures, listState, stickyLayoutMode, moving)
    val pins = remember(stickyList, conversations, manualUnread) {
        val byId = conversations.associateBy { it.chatId }
        stickyList.map { item ->
            byId[item.chatId] ?: Conversation(
                chatId = item.chatId, chatType = item.chatType, name = item.chatName,
                chatContent = "", timestampMs = 0L, timestamp = 0L, at = 0,
                unreadMessage = if (item.chatId in manualUnread) 1 else 0,
                avatarUrl = item.avatarUrl, certificationLevel = item.certificationLevel
            )
        }
    }
    val openChat: (Conversation) -> Unit = { chat ->
        viewModel.markConversationAsRead(chat.chatId)
        onConversationClick(chat.chatId, chat.chatType, chat.name, chat.avatarUrl)
    }
    LaunchedEffect(listState.isScrollInProgress) {
        if (listState.isScrollInProgress) gestures.openRow = null
    }

    // 添加菜单 BottomSheet 状态
    var showAddMenuBottomSheet by rememberSaveable { mutableStateOf(false) }
    
    // 布局设置
    val layoutShowAvatar by rememberBooleanPreference("layout_settings", "conversation_show_title", true)
    val layoutShowSearch by rememberBooleanPreference("layout_settings", "conversation_show_search", true)
    val layoutShowAddButton by rememberBooleanPreference("layout_settings", "conversation_show_add", true)
    val layoutShowUnreadBadge by rememberBooleanPreference("layout_settings", "conversation_show_unread_badge", true)
    val layoutShowConversationList by rememberBooleanPreference("layout_settings", "conversation_show_list", true)
    val layoutShowAddUser by rememberBooleanPreference("layout_settings", "add_menu_show_user", true)
    val layoutShowAddGroup by rememberBooleanPreference("layout_settings", "add_menu_show_group", true)
    val layoutShowScan by rememberBooleanPreference("layout_settings", "add_menu_show_scan", true)

    // 顶部搜索栏状态
    val searchField = rememberSaveable(userId, saver = TextFieldState.Saver) { TextFieldState() }
    val searchQuery = searchField.text.toString()
    var isSearchActive by rememberSaveable(userId) { mutableStateOf(false) }
    val searchFocusRequester = remember { FocusRequester() }
    // 搜索栏"展开程度"：0 = 完全收起，1 = 完全展开。
    // 整段过渡（高度、图标、列表切换）都只由这一个值驱动，避免出现
    // "框先凭空出现、框里内容再自己动一下"的割裂感。
    val searchReveal = remember { Animatable(if (isSearchActive) 1f else 0f) }

    // 监听搜索状态变化：先把搜索栏展开到位，再请求焦点弹键盘。
    // 以前是固定 delay(100) 后抢焦点，键盘会在框还没长出来的时候就先弹起来，看着很假。
    LaunchedEffect(isSearchActive) {
        if (isSearchActive) {
            try {
                searchReveal.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(
                        dampingRatio = 0.9f,
                        stiffness = Spring.StiffnessMedium
                    )
                )
                searchFocusRequester.requestFocus()
            } catch (_: Exception) {}
        } else {
            try {
                focusManager.clearFocus()
                searchFocusRequester.freeFocus()
            } catch (_: Exception) {}
            searchReveal.animateTo(
                targetValue = 0f,
                animationSpec = spring(
                    dampingRatio = 1f,
                    stiffness = Spring.StiffnessMediumLow
                )
            )
        }
    }

    // 搜索ViewModel（用于API搜索）
    val searchViewModel: SearchViewModel = androidx.lifecycle.viewmodel.compose.viewModel(key = "home_search:$userId")
    val searchUiState by searchViewModel.uiState.collectAsStateWithLifecycle()
    val searchResult by searchViewModel.searchResult.collectAsStateWithLifecycle()
    LaunchedEffect(searchField, searchViewModel) {
        snapshotFlow { searchField.text.toString() }.collect { query ->
            if (query.isEmpty()) searchViewModel.clearSearch() else searchViewModel.search(query)
        }
    }

    // 本地会话过滤（按名称匹配）
    val filteredConversations = remember(conversations, searchQuery) {
        if (searchQuery.isBlank()) conversations
        else conversations.filter { it.name.contains(searchQuery, ignoreCase = true) }
    }

    // 搜索激活时拦截返回键
    BackHandler(enabled = isSearchActive) {
        if (searchQuery.isNotEmpty()) {
            searchField.clearText()
        } else {
            isSearchActive = false
            focusManager.clearFocus()
        }
    }

    // 扫一扫相关逻辑
    // 处理扫描结果
    val handleScanResult = remember(context) {
        { text: String ->
            if (text.isNotEmpty()) {
                if (UnifiedLinkHandler.isHandleableLink(text)) {
                    UnifiedLinkHandler.handleLink(context, text)
                } else {
                    // 尝试用浏览器打开
                    try {
                        val intent = Intent(Intent.ACTION_VIEW, android.net.Uri.parse(text))
                        context.startActivity(intent)
                    } catch (e: Exception) {
                        android.widget.Toast.makeText(context, "无法识别的内容: $text", android.widget.Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }
    // 扫码启动器
    val scanLauncher = rememberLauncherForActivityResult(ScanContract()) { result: ScanIntentResult ->
        if (result.contents != null) {
            handleScanResult(result.contents)
        }
    }
    // 相册启动器
    val galleryLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            coroutineScope.launch {
                val text = QRCodeUtil.decodeFromUri(context, uri)
                if (text != null) {
                    handleScanResult(text)
                } else {
                    android.widget.Toast.makeText(context, "未识别到二维码", android.widget.Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    // 扫描方式选择弹窗状态
    var showScanMethodDialog by remember { mutableStateOf(false) }
    
    // 检查是否禁用了 WebSocket
    val isWebSocketDisabledValue by rememberBooleanPreference("display_settings", "disable_websocket", false)
    LaunchedEffect(signedIn, userId, isWebSocketDisabledValue) {
        if (signedIn && userId.isNotEmpty() && !isWebSocketDisabledValue) {
            viewModel.startWebSocket(userId)
        }
    }
    
    // 监听账号变化：当切换账号或初次进入时，初始化对应账号专属数据库与会话缓存
    LaunchedEffect(userId, signedIn) {
        if (userId.isNotEmpty() && signedIn) {
            viewModel.initForUser(userId)
        }
    }

    // 回到前台时（从后台切回来 / 从聊天页返回）如果列表数据比较旧且有网，静默刷新一次
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, signedIn, userId) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                if (signedIn) viewModel.refreshConversationsIfStale(userId)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }
    
    val acknowledgeHint = rememberProfileHintAction(userId)
    val scrollBehavior = if (acknowledgeHint != null) {
        TopAppBarDefaults.pinnedScrollBehavior()
    } else {
        TopAppBarDefaults.exitUntilCollapsedScrollBehavior(rememberTopAppBarState())
    }

    Scaffold(
        modifier = modifier,
        contentWindowInsets = mainScreenInsets(),
        topBar = {
            ConversationTopBar(
                onAcknowledgeHint = acknowledgeHint,
                showAvatar = layoutShowAvatar,
                onProfileClick = onProfileClick,
                title = {
                    Row(Modifier.clip(RoundedCornerShape(10.dp)).clickable(onClickLabel = "会话排序") {
                        showSorting = true
                    }, verticalAlignment = Alignment.CenterVertically) {
                        Text("消息", fontWeight = FontWeight.SemiBold, maxLines = 1)
                        Icon(Icons.Default.KeyboardArrowDown, "会话排序", Modifier.size(20.dp))
                    }
                },
                avatar = { androidx.compose.runtime.key(userId) { ConversationProfileAvatar(userId, viewModel) } },
                actions = {
                    // 搜索栏展开时，顶栏这两个按钮跟着一起淡出（同一个 progress 驱动），
                    // 不会出现"搜索框已经打开、搜索图标还杵在那儿"的重复感
                    val actionsAlpha = (1f - searchReveal.value).coerceIn(0f, 1f)
                    Row(
                        modifier = Modifier.alpha(actionsAlpha),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ConnectionLights(connection, syncing, isWebSocketDisabledValue, uiState.syncFailed)
                        if (layoutShowSearch) {
                            IconButton(
                                onClick = onSearchClick,
                                modifier = Modifier.onGloballyPositioned { onSearchBoundsChanged(it.boundsInWindow()) }
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Search,
                                    contentDescription = "搜索",
                                    tint = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                        if (layoutShowAddButton) {
                            IconButton(
                                onClick = { showAddMenuBottomSheet = true },
                                enabled = !isSearchActive
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Add,
                                    contentDescription = "添加",
                                    tint = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                },
                scrollBehavior = scrollBehavior
            )
        }
    ) { innerPadding ->
        val canDragPins = pinDragEnabled && showStickyConversations && !isSearchActive && !uiState.updatingPins
        Box(Modifier.fillMaxSize().conversationDrags(gestures, canDragPins)) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
        // 搜索栏：从顶栏下沿被裁剪着"抽"出来，整条只跟 searchReveal 一个进度走
        ConversationSearchBar(
            reveal = searchReveal,
            field = searchField,
            onClose = {
                searchField.clearText()
                isSearchActive = false
                focusManager.clearFocus()
            },
            onClear = { searchField.clearText() },
            onSearchAction = {
                if (searchQuery.isNotEmpty()) searchViewModel.search(searchQuery)
                focusManager.clearFocus()
            },
            focusRequester = searchFocusRequester,
            enabled = isSearchActive
        )

        uiState.error?.let { error ->
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                color = MaterialTheme.colorScheme.errorContainer,
                shadowElevation = 0.dp,
                shape = RoundedCornerShape(12.dp)
            ) {
                Text(
                    text = error,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(16.dp)
                )
            }
        }

        if (isSearchActive) {
            // ========== 搜索模式 ==========
            LazyColumn(
                state = searchListState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = mainListPadding(vertical = 8.dp)
            ) {
                // 本地会话匹配结果
                if (filteredConversations.isNotEmpty()) {
                    // 空查询时本地结果就是全部会话，这时候不加分组标题，
                    // 让"进入搜索"这一步看起来只是顶栏多了一条搜索栏，列表不跳
                    if (searchQuery.isNotBlank()) {
                        item(key = "local_header") {
                            Text(
                                text = "本地筛选",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                            )
                        }
                    }
                    items(
                        items = filteredConversations,
                        key = { "local_${it.chatId}" },
                        contentType = { "conversation" }
                    ) { conversation ->
                        SwipeConversation(conversation, gestures, conversation.chatId in stickyChatIds,
                            conversation.chatId in manualUnread, layoutShowUnreadBadge, openChat, Modifier.animateItem())
                    }
                }

                // API搜索结果
                if (searchUiState.isLoading) {
                    item(key = "search_loading") {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(24.dp))
                        }
                    }
                }

                searchResult?.let { result ->
                    result.list.forEachIndexed { catIndex, category ->
                        category.list?.let { items ->
                            if (items.isNotEmpty()) {
                                item(key = "api_header_${catIndex}_${category.title}") {
                                    Text(
                                        text = category.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                                    )
                                }
                                itemsIndexed(
                                    items = category.list ?: emptyList(),
                                    key = { index, item -> "api_${catIndex}_${item.friendId}_${item.friendType}_$index" }
                                ) { index, searchItem ->
                                    Surface(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                viewModel.markConversationAsRead(searchItem.friendId)
                                                onConversationClick(
                                                    searchItem.friendId,
                                                    searchItem.friendType,
                                                    searchItem.nickname,
                                                    searchItem.avatarUrl
                                                )
                                            },
                                        color = MaterialTheme.colorScheme.surface
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 16.dp, vertical = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            val avatarRequest = remember(searchItem.avatarUrl) {
                                                ImageRequest.Builder(context).imageKind(ImageKind.AVATAR)
                                                    .data(searchItem.avatarUrl)
                                                    .addHeader("Referer", "https://myapp.jwznb.com")
                                                    .crossfade(true)
                                                    .build()
                                            }
                                            AsyncImage(
                                                model = avatarRequest,
                                                contentDescription = searchItem.nickname,
                                                modifier = Modifier
                                                    .size(48.dp)
                                                    .clip(CircleShape),
                                                contentScale = ContentScale.Crop,
                                                error = painterResource(id = R.drawable.ic_person)
                                            )
                                            Spacer(modifier = Modifier.width(12.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = searchItem.nickname,
                                                    style = MaterialTheme.typography.bodyLarge,
                                                    fontWeight = FontWeight.Medium,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                val idLabel = when (searchItem.friendType) {
                                                    1 -> "用户"
                                                    2 -> "群组"
                                                    3 -> "机器人"
                                                    else -> "ID"
                                                }
                                                Text(
                                                    text = "$idLabel: ${searchItem.friendId}",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            Surface(
                                                color = when (searchItem.friendType) {
                                                    1 -> MaterialTheme.colorScheme.primaryContainer
                                                    2 -> MaterialTheme.colorScheme.secondaryContainer
                                                    3 -> MaterialTheme.colorScheme.tertiaryContainer
                                                    else -> MaterialTheme.colorScheme.surfaceVariant
                                                },
                                                shape = RoundedCornerShape(4.dp)
                                            ) {
                                                Text(
                                                    text = when (searchItem.friendType) {
                                                        1 -> "用户"
                                                        2 -> "群组"
                                                        3 -> "机器人"
                                                        else -> "未知"
                                                    },
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                    style = MaterialTheme.typography.labelSmall
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // 无结果提示
                if (searchQuery.isNotBlank() && filteredConversations.isEmpty() && searchResult == null && !searchUiState.isLoading) {
                    item(key = "no_results") {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(32.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "未找到相关结果",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        } else {
            // ========== 正常模式 ==========
            // 会话列表（支持下拉刷新）
            PullToRefreshBox(
                isRefreshing = refreshing,
                onRefresh = {
                    refreshing = true
                    if (signedIn) viewModel.loadConversations(isForceOrPullRefresh = true)
                    viewModel.loadStickyConversations()
                },
                state = rememberPullToRefreshState(),
                modifier = Modifier.fillMaxSize()
            ) {
                if (uiState.isLoading && conversations.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }
                } else {
                    val isListLayout = showStickyConversations && stickyLayoutMode == "list"
                    val displayConversations = remember(conversations, stickyChatIds, isListLayout) {
                        if (isListLayout) conversations.filterNot { it.chatId in stickyChatIds } else conversations
                    }

                    LazyColumn(
                        state = listState,
                        // 下拉的剩余距离从内向外分发：列表到顶后先展开顶栏，再交给外层刷新。
                        modifier = Modifier.fillMaxSize()
                            .nestedScroll(scrollBehavior.nestedScrollConnection)
                            .onGloballyPositioned { gestures.viewport = it.boundsInRoot() },
                        contentPadding = mainListPadding(vertical = 8.dp)
                    ) {
                        // 置顶会话列表
                        if (moving != null && savedPins.isEmpty() && stickyList.isEmpty()) {
                            item(key = "pin_empty") {
                                Box(Modifier.fillMaxWidth().height(72.dp).padding(horizontal = 8.dp)
                                    .onGloballyPositioned { gestures.tray = it.boundsInRoot() }
                                    .border(1.dp, MaterialTheme.colorScheme.primary, MaterialTheme.shapes.medium),
                                    contentAlignment = Alignment.Center) {
                                    Text("拖到这里置顶", color = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                        if (showStickyConversations && stickyList.isNotEmpty()) {
                            if (isListLayout) {
                                if (showStickyCollapseToggle) {
                                    item(key = "sticky_list_toggle_header") {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable { isStickyExpanded = !isStickyExpanded }
                                                .padding(horizontal = 16.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Icon(
                                                    imageVector = Icons.Default.PushPin,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(16.dp),
                                                    tint = MaterialTheme.colorScheme.primary
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(
                                                    text = "置顶会话 (${pins.size})",
                                                    style = MaterialTheme.typography.labelLarge,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                            Icon(
                                                imageVector = if (isStickyExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                                contentDescription = if (isStickyExpanded) "收起" else "展开",
                                                modifier = Modifier.size(20.dp),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }

                                if (!showStickyCollapseToggle || isStickyExpanded || moving != null) {
                                    items(
                                        items = pins,
                                        key = { conv -> "sticky_list_${conv.chatId}" },
                                        contentType = { "sticky_conversation" }
                                    ) { conversation ->
                                        SwipeConversation(conversation, gestures, true, conversation.chatId in manualUnread,
                                            layoutShowUnreadBadge, openChat, Modifier.animateItem(), pinRow = true)
                                    }

                                    if (displayConversations.isNotEmpty()) {
                                        item(key = "sticky_list_divider") {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 16.dp, vertical = 6.dp)
                                                    .height(1.dp)
                                                    .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                                            )
                                        }
                                    }
                                }
                            } else {
                                // 模式1与模式2：单行横滑或平铺展示
                                item(key = "sticky_conversations_section") {
                                    Column(Modifier.onGloballyPositioned { gestures.tray = it.boundsInRoot() }) {
                                        if (stickyLayoutMode == "grid") {
                                            val flowArrangement = when (stickyAlignment) {
                                                "start" -> Alignment.Start
                                                "end" -> Alignment.End
                                                else -> Alignment.CenterHorizontally
                                            }
                                            FlowRow(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp, flowArrangement),
                                                verticalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                stickyList.forEachIndexed { index, item ->
                                                    androidx.compose.runtime.key(item.chatId) {
                                                        PinCard(item, pins[index], stickyDisplayMode, gestures, openChat, Modifier.animateGridPin())
                                                    }
                                                }
                                            }
                                        } else {
                                            // 单行展示
                                            LazyRow(
                                                state = pinRowState,
                                                contentPadding = PaddingValues(horizontal = 8.dp),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                itemsIndexed(stickyList, key = { _, item -> "sticky_${item.chatId}" }) { index, item ->
                                                    val placement = if (moving?.chat?.chatId == item.chatId) Modifier
                                                        else Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null)
                                                    PinCard(item, pins[index], stickyDisplayMode, gestures, openChat, placement)
                                                }
                                            }
                                        }
                                        
                                        // 分隔线
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 8.dp)
                                                .height(1.dp)
                                                .background(MaterialTheme.colorScheme.outlineVariant)
                                        )
                                    }
                                }
                            }
                        }
                        
                        // 普通会话列表 - 受布局设置控制
                        if (layoutShowConversationList) {
                            items(
                                items = displayConversations,
                                key = { conversation -> "conversation_${conversation.chatId}" },
                                contentType = { "conversation" }
                            ) { conversation ->
                                SwipeConversation(conversation, gestures, conversation.chatId in stickyChatIds,
                                    conversation.chatId in manualUnread, layoutShowUnreadBadge, openChat, Modifier.animateItem())
                            }
                            if (displayConversations.isEmpty() && (!isListLayout || stickyList.isEmpty())) {
                                item {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(32.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "暂无会话",
                                            style = MaterialTheme.typography.bodyLarge,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )

                                    }
                                }
                            }
                        } else {
                            item {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(32.dp),
                                    contentAlignment = Alignment.CenterStart
                                ) {
                                    Text(
                                        text = "会话列表已隐藏",
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                        // 加载更多提示
                        if (uiState.isLoading && conversations.isNotEmpty()) {
                            item {
                                Box(
                                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    CircularProgressIndicator(modifier = Modifier.size(24.dp))
                                }
                            }
                        }
                    }
                }
            }
        } // end if isSearchActive / else
        } // end Column
            if (moving != null && moving.chat.chatId in stickyChatIds) {
                Surface(Modifier.align(Alignment.BottomCenter).padding(bottom = 20.dp + mainBottomInset())
                    .onGloballyPositioned { gestures.unpin = it.boundsInRoot() },
                    shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer, shadowElevation = 5.dp) {
                    Text("拖到这里取消置顶", Modifier.padding(horizontal = 20.dp, vertical = 14.dp))
                }
            }
        }
    } // end Scaffold
    ConversationActions(gestures)
    if (showSorting) {
        ModalBottomSheet(
            onDismissRequest = { showSorting = false },
            sheetState = rememberBottomSheetState(
                initialValue = SheetValue.Hidden,
                enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
            )
        ) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
                ConversationSortSettings(
                    quickAccess = true,
                    legacyPinOrder = uiState.legacyPinOrder.takeIf { viewModel.hasLegacyPinOrder() },
                    onLegacyPinOrderChange = viewModel::setLegacyPinOrder,
                    updatingPins = uiState.updatingPins
                )
            }
        }
    }

    // 扫描方式选择弹窗
    if (showScanMethodDialog) {
        AlertDialog(
            onDismissRequest = { showScanMethodDialog = false },
            title = { Text("扫一扫") },
            text = { Text("请选择扫描方式") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showScanMethodDialog = false
                        val options = ScanOptions()
                        options.setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                        options.setPrompt("扫描二维码")
                        options.setBeepEnabled(false)
                        options.setBarcodeImageEnabled(true)
                        options.setOrientationLocked(false)
                        scanLauncher.launch(options)
                    }
                ) {
                    Text("相机扫码")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showScanMethodDialog = false
                        galleryLauncher.launch("image/*")
                    }
                ) {
                    Text("从相册选取")
                }
            }
        )
    }

    if (showAddMenuBottomSheet) {
        ModalBottomSheet(
            onDismissRequest = { showAddMenuBottomSheet = false }
        ) {
            val activity = context as? android.app.Activity
            val sheetColor = MaterialTheme.colorScheme.surface
            val darkIcons = sheetColor.luminance() > 0.5f
            if (activity != null) {
                com.yhchat.canary.ui.base.SystemBarUtils.ApplyNavigationBarColor(activity, sheetColor, darkIcons)
            }
            AddMenuBottomSheetContent(
                onAddUserGroupBot = {
                    showAddMenuBottomSheet = false
                    val intent = Intent(context, ComprehensiveSearchActivity::class.java)
                    context.startActivity(intent)
                },
                onCreateGroupBot = {
                    showAddMenuBottomSheet = false
                    val intent = Intent(context, com.yhchat.canary.ui.create.CreateActivity::class.java)
                    context.startActivity(intent)
                },
                onScan = {
                    showAddMenuBottomSheet = false
                    showScanMethodDialog = true
                },
                showAddUser = layoutShowAddUser,
                showAddGroup = layoutShowAddGroup,
                showScan = layoutShowScan
                )
            }
        }
}

/**
 * 主界面顶部搜索栏。
 *
 * 旧实现用 AnimatedVisibility 把一整块带底色的圆角框从上方滑下来：框先成型，落位之后
 * 框里的内容再各自淡入，观感上就是"凭空冒出一个盒子、盒子里再动一下"。
 *
 * 现在整条搜索栏只由 reveal 这一个进度驱动：
 *  - 外层容器高度从 0 连续长到 56dp，并且 clipToBounds()；
 *  - 内层内容保持固定尺寸、自己不做任何淡入/位移动画，纯粹被外层"裁"出来。
 * 于是视觉上它是从顶栏下沿被抽出来的一条，而不是啪地贴上去一个框。
 */
@Composable
private fun ConversationSearchBar(
    reveal: Animatable<Float, AnimationVector1D>,
    field: TextFieldState,
    onClose: () -> Unit,
    onClear: () -> Unit,
    onSearchAction: () -> Unit,
    focusRequester: FocusRequester,
    enabled: Boolean
) {
    val progress = reveal.value.coerceIn(0f, 1f)
    if (progress <= 0f) return

    val backgroundColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.75f)
    val contentColor = MaterialTheme.colorScheme.onSurfaceVariant

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp * progress)
            .clipToBounds()
    ) {
        // requiredHeight 让内层始终按 44dp 排版，超出的部分交给外层裁剪，
        // 这样内容是"被露出来"的，而不是跟着容器一起被压扁
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 12.dp, top = 6.dp)
                .requiredHeight(44.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(backgroundColor)
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "退出搜索",
                tint = contentColor,
                modifier = Modifier
                    .size(20.dp)
                    .clickable(onClick = onClose)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterStart
            ) {
                if (field.text.isEmpty()) {
                    Text(
                        text = "搜索会话、联系人...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = contentColor.copy(alpha = 0.6f),
                        maxLines = 1
                    )
                }
                BasicTextField(
                    state = field,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = contentColor),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester),
                    cursorBrush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    onKeyboardAction = { onSearchAction() },
                    lineLimits = TextFieldLineLimits.SingleLine,
                    enabled = enabled
                )
            }
            AnimatedVisibility(
                visible = field.text.isNotEmpty(),
                enter = fadeIn(animationSpec = tween(120)) +
                        scaleIn(initialScale = 0.85f, animationSpec = tween(140)),
                exit = fadeOut(animationSpec = tween(90)) +
                        scaleOut(targetScale = 0.85f, animationSpec = tween(90))
            ) {
                IconButton(
                    onClick = onClear,
                    modifier = Modifier.size(20.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Clear,
                        contentDescription = "清除",
                        tint = contentColor
                    )
                }
            }
        }
    }
}

/**
 * 添加菜单 BottomSheet 内容
 */
@Composable
private fun AddMenuBottomSheetContent(
    onAddUserGroupBot: () -> Unit,
    onCreateGroupBot: () -> Unit,
    onScan: () -> Unit,
    showAddUser: Boolean = true,
    showAddGroup: Boolean = true,
    showScan: Boolean = true
) {
    // 选项统一收进一张 surfaceContainerHigh 的圆角卡里：
    // 之前 ListItem 用的是默认容器色，跟 sheet 背景几乎同色又不完全一样，
    // 一列看下来每条颜色都不均匀，还会被 sheet 自身的 ripple/遮罩再压一层。
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 32.dp)
    ) {
        Text(
            text = "添加",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 4.dp, bottom = 12.dp)
        )

        val itemColors = ListItemDefaults.colors(
            containerColor = Color.Transparent
        )

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // 添加用户/群聊/机器人
                if (showAddUser) {
                    ListItem(
                        content = { Text("添加用户/群聊/机器人") },
                        supportingContent = { Text("通过ID搜索并添加好友、群聊或机器人") },
                        leadingContent = {
                            Icon(
                                imageVector = Icons.Default.PersonAdd,
                                contentDescription = "添加",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(24.dp)
                            )
                        },
                        modifier = Modifier.clickable(onClick = onAddUserGroupBot),
                        colors = itemColors
                    )
                }

                if (showAddUser && (showAddGroup || showScan)) {
                    AddMenuItemDivider()
                }

                // 创建群聊/机器人
                if (showAddGroup) {
                    ListItem(
                        content = { Text("创建群聊/机器人") },
                        supportingContent = { Text("创建新的群聊或机器人") },
                        leadingContent = {
                            Icon(
                                imageVector = Icons.Default.GroupAdd,
                                contentDescription = "创建",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(24.dp)
                            )
                        },
                        modifier = Modifier.clickable(onClick = onCreateGroupBot),
                        colors = itemColors
                    )
                }

                if (showAddGroup && showScan) {
                    AddMenuItemDivider()
                }

                // 扫一扫
                if (showScan) {
                    ListItem(
                        content = { Text("扫一扫") },
                        supportingContent = { Text("扫描二维码添加好友或加入群聊") },
                        leadingContent = {
                            Icon(
                                imageVector = Icons.Default.QrCodeScanner,
                                contentDescription = "扫一扫",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(24.dp)
                            )
                        },
                        modifier = Modifier.clickable(onClick = onScan),
                        colors = itemColors
                    )
                }
            }
        }
    }
}

/** 添加菜单里选项之间的极细分隔线，比 Divider 更安静。 */
@Composable
private fun AddMenuItemDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 56.dp, end = 16.dp)
            .height(0.5.dp)
            .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    )
}

/**
 * 认证角标，用 Material 的 Verified 图标代替原来的「官 / 地」文字圆点。
 *
 * - 官方（1）：实心徽章 + 白勾
 * - 地区（2）：同形状，换蓝色
 * 图标本身不自带底色，所以先铺一个圆形底、再叠白色图标，
 * 尺寸完全由调用方决定，标题旁和头像角标能复用同一个。
 */
@Composable
private fun CertificationBadge(
    level: Int,
    size: androidx.compose.ui.unit.Dp,
    modifier: Modifier = Modifier
) {
    val badgeColor = when (level) {
        1 -> Color(0xFF4CAF50) // 官方 - 绿色
        2 -> Color(0xFF2196F3) // 地区 - 蓝色
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val description = when (level) {
        1 -> "官方认证"
        2 -> "地区认证"
        else -> "已认证"
    }

    Box(
        modifier = modifier
            .size(size)
            .background(badgeColor, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Filled.Verified,
            contentDescription = description,
            tint = Color.White,
            // 图标留一点点内边距，徽章边缘才不会被勾的尖角顶满
            modifier = Modifier.size(size * 0.78f)
        )
    }
}

/**
 * 会话项
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ConversationItem(
    conversation: Conversation,
    isSticky: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showBadge: Boolean = conversation.doNotDisturb != 1,
    badgeModifier: Modifier = Modifier
) {
    val previewLines by com.yhchat.canary.ui.components.rememberIntPreference(
        "display_settings", "conversation_preview_lines", 1
    )
    val avatarUrl72 = remember(conversation.avatarUrl) {
        val url = conversation.avatarUrl
        if (url.isNullOrBlank()) {
            url
        } else if (url.contains("?")) {
            url
        } else {
            url + "?imageView2/2/w/72/h/72"
        }
    }

    // 性能优化：remember时间格式化对象和结果，避免每次重组都创建新对象
    val timeText = remember(conversation.timestampMs) {
        val nowCal = Calendar.getInstance()
        val msgCal = Calendar.getInstance().apply { timeInMillis = conversation.timestampMs }
        val isSameYear = nowCal.get(Calendar.YEAR) == msgCal.get(Calendar.YEAR)

        val todayStart = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        when {
            conversation.timestampMs >= todayStart -> {
                SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(conversation.timestampMs))
            }
            conversation.timestampMs >= todayStart - 86400000 -> {
                "昨天"
            }
            isSameYear -> {
                SimpleDateFormat("MM-dd", Locale.getDefault()).format(Date(conversation.timestampMs))
            }
            else -> {
                SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date(conversation.timestampMs))
            }
        }
    }
    
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = if (isSticky) 2.dp else 3.dp),
        color = if (isSticky) {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
        } else {
            Color.Transparent
        },
        shadowElevation = 0.dp,
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // 头像 - 性能优化：remember ImageRequest避免重复构建
                Box {
                    val context = LocalContext.current
                    val avatarModel = remember(avatarUrl72) {
                        if (avatarUrl72 != null) {
                            ImageRequest.Builder(context).imageKind(ImageKind.AVATAR)
                                .data(avatarUrl72)
                                .addHeader("Referer", "https://myapp.jwznb.com")
                                .crossfade(true)
                                .build()
                        } else {
                            null
                        }
                    }
                    AsyncImage(
                        model = avatarModel,
                        contentDescription = "头像",
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape),
                        contentScale = ContentScale.Crop,
                        error = painterResource(id = com.yhchat.canary.R.drawable.ic_person)
                    )
                    
                    // 未读消息徽章
                    if (showBadge) UnreadBadge(
                        count = conversation.unreadMessage,
                        modifier = Modifier.align(Alignment.TopEnd).then(badgeModifier)
                    )
                }
                
                Spacer(modifier = Modifier.width(12.dp))
                
                // 会话信息
                Column(
                    modifier = Modifier.weight(1f)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = conversation.name,
                                modifier = Modifier.weight(1f, fill = false),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            
                            // 认证标识
                            val certificationLevel = conversation.certificationLevel
                            if (certificationLevel != null && certificationLevel > 0) {
                                Spacer(modifier = Modifier.width(4.dp))
                                CertificationBadge(
                                    level = certificationLevel,
                                    size = 16.dp
                                )
                            }
                            
                            // 免打扰图标
                            if (conversation.doNotDisturb == 1) {
                                Spacer(modifier = Modifier.width(4.dp))
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.VolumeOff,
                                    contentDescription = "免打扰",
                                    modifier = Modifier.size(16.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        
                        Text(
                            text = timeText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    
                    Spacer(modifier = Modifier.height(2.dp))
                    
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // 性能优化：remember displayContent避免重复计算
                        val displayContent = remember(conversation.chatContent, conversation.at) {
                            if (conversation.at > 0) {
                                "@${conversation.chatContent}"
                            } else {
                                conversation.chatContent
                            }
                        }
                        
                        Text(
                            text = displayContent,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (conversation.at > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = previewLines.coerceIn(1, 10),
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        
                        // @标识
                        if (conversation.at > 0) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .background(
                                        MaterialTheme.colorScheme.primary,
                                        CircleShape
                                    )
                            )
                        }
                    }
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 70.dp)
                    .height(0.5.dp)
                    .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
            )
        }
    }
}

/**
 * 未读消息徽章组件 - 圆形设计
 *
 * @param count 未读消息数量
 * @param isDoNotDisturb 是否开启免打扰
 * @param modifier 修饰符
 */
@Composable
fun UnreadBadge(
    count: Int,
    isDoNotDisturb: Boolean = false,
    modifier: Modifier = Modifier
) {
    // 免打扰模式下不显示徽章
    if (isDoNotDisturb || count <= 0) return
    
    val displayText = remember(count) { count.toString() }
    val digitCount = remember(displayText) { displayText.length.coerceAtLeast(1) }
    
    val badgeSize by animateDpAsState(
        targetValue = (18 + (digitCount - 1) * 6).dp,
        animationSpec = tween(durationMillis = 200),
        label = "BadgeSize"
    )
    
    val fontSize = remember(digitCount) {
        when {
            digitCount >= 5 -> 7.sp
            digitCount >= 4 -> 8.sp
            digitCount >= 3 -> 8.5.sp
            digitCount >= 2 -> 9.sp
            else -> 10.sp
        }
    }
    
    Box(
        modifier = modifier
            .height(18.dp)
            .widthIn(min = 18.dp, max = badgeSize)
            .background(
                MaterialTheme.colorScheme.error,
                CircleShape
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = displayText,
            color = MaterialTheme.colorScheme.onError,
            fontSize = fontSize,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            style = MaterialTheme.typography.labelSmall.copy(
                lineHeight = fontSize
            )
        )
    }
}

/**
 * 会话类型图标
 */
@Composable
fun ChatTypeIcon(chatType: Int) {
    val icon = when (chatType) {
        ChatType.USER.value -> "👤"
        ChatType.GROUP.value -> "👥"
        ChatType.BOT.value -> "🤖"
        else -> "💬"
    }
    
    Text(
        text = icon,
        fontSize = 20.sp
    )
}

/**
 * 置顶会话卡片 - 支持带名称、纯头像、纯名称标签三种外观
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun StickyConversationCard(
    stickyItem: StickyItem,
    displayMode: String = "no_name",
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    
    when (displayMode) {
        "no_avatar" -> {
            // 不显示头像：以胶囊/标签样式展示会话名称
            Surface(
                modifier = modifier
                    .border(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                        shape = RoundedCornerShape(16.dp)
                    )
                    .clickable(onClick = onClick),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    val certificationLevel = stickyItem.certificationLevel
                    if (certificationLevel > 0) {
                        CertificationBadge(
                            level = certificationLevel,
                            size = 14.dp
                        )
                    }
                    Text(
                        text = stickyItem.chatName,
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        "with_name" -> {
            // 显示会话名称：头像 + 底部文字
            Column(
                modifier = modifier
                    .width(56.dp)
                    .clickable(onClick = onClick)
                    .padding(4.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier.size(48.dp)
                ) {
                    val avatarRequest = remember(stickyItem.avatarUrl) {
                        ImageRequest.Builder(context).imageKind(ImageKind.AVATAR)
                            .data(stickyItem.avatarUrl)
                            .addHeader("Referer", "https://myapp.jwznb.com")
                            .crossfade(true)
                            .build()
                    }
                    AsyncImage(
                        model = avatarRequest,
                        contentDescription = stickyItem.chatName,
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(CircleShape),
                        contentScale = ContentScale.Crop,
                        error = painterResource(id = com.yhchat.canary.R.drawable.ic_person)
                    )

                    // 认证标识
                    val certificationLevel = stickyItem.certificationLevel
                    if (certificationLevel > 0) {
                        CertificationBadge(
                            level = certificationLevel,
                            size = 14.dp,
                            modifier = Modifier.align(Alignment.BottomEnd)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    text = stickyItem.chatName,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.width(58.dp),
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
        else -> {
            // 默认不显示会话名称：纯头像（带认证角标）
            Box(
                modifier = modifier
                    .clickable(onClick = onClick)
                    .padding(4.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier.size(48.dp)
                ) {
                    val avatarRequest = remember(stickyItem.avatarUrl) {
                        ImageRequest.Builder(context).imageKind(ImageKind.AVATAR)
                            .data(stickyItem.avatarUrl)
                            .addHeader("Referer", "https://myapp.jwznb.com")
                            .crossfade(true)
                            .build()
                    }
                    AsyncImage(
                        model = avatarRequest,
                        contentDescription = stickyItem.chatName,
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(CircleShape),
                        contentScale = ContentScale.Crop,
                        error = painterResource(id = com.yhchat.canary.R.drawable.ic_person)
                    )

                    // 认证标识
                    val certificationLevel = stickyItem.certificationLevel
                    if (certificationLevel > 0) {
                        CertificationBadge(
                            level = certificationLevel,
                            size = 14.dp,
                            modifier = Modifier.align(Alignment.BottomEnd)
                        )
                    }
                }
            }
        }
    }
}
