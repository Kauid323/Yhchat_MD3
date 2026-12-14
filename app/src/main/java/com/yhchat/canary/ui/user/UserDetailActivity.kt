package com.yhchat.canary.ui.user

import kotlinx.coroutines.launch
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EmojiEmotions
import androidx.compose.material.icons.filled.Inbox
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.automirrored.filled.ManageSearch
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Report
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material.icons.Icons
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.yhchat.canary.data.model.MedalInfo
import com.yhchat.canary.data.model.RemarkExtraEntry
import com.yhchat.canary.data.model.RemarkInfo
import com.yhchat.canary.ui.components.LinkText
import com.yhchat.canary.data.model.UserDetail
import com.yhchat.canary.ui.base.BaseActivity
import com.yhchat.canary.ui.chat.ChatActivity
import com.yhchat.canary.ui.community.BoardDetailActivity
import com.yhchat.canary.ui.components.ImageUtils
import com.yhchat.canary.ui.components.ReportDialog
import com.yhchat.canary.ui.components.SheetMenuGroup
import com.yhchat.canary.ui.components.SheetMenuHeader
import com.yhchat.canary.ui.components.SheetMenuItem
import com.yhchat.canary.ui.components.TopBarActionButton
import com.yhchat.canary.ui.theme.YhchatCanaryTheme

/**
 * 用户详情Activity
 */
@dagger.hilt.android.AndroidEntryPoint
class UserDetailActivity : BaseActivity() {
    private val viewModel: UserDetailViewModel by viewModels()

    companion object {
        private const val EXTRA_USER_ID = "user_id"
        private const val EXTRA_USER_NAME = "user_name"
        private const val EXTRA_GROUP_ID = "group_id"
        
        fun startProvider(context: Context, account: String, target: Long) {
            if (target <= 0) return
            context.startActivity(Intent(context, UserDetailActivity::class.java).apply {
                putExtra("providerAccount", account)
                putExtra("providerPeer", target)
            })
        }

        fun start(context: Context, userId: String, userName: String = "", groupId: String? = null) {
            val intent = Intent(context, UserDetailActivity::class.java).apply {
                putExtra(EXTRA_USER_ID, userId)
                putExtra(EXTRA_USER_NAME, userName)
                groupId?.let { putExtra(EXTRA_GROUP_ID, it) }
            }
            context.startActivity(intent)
        }
    }
    
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        
        val userId = intent.getStringExtra(EXTRA_USER_ID) ?: ""
        val userName = intent.getStringExtra(EXTRA_USER_NAME) ?: ""
        val groupId = intent.getStringExtra(EXTRA_GROUP_ID)
        
        setContent {
            YhchatCanaryTheme {
                val account = intent.getStringExtra("providerAccount")
                if (account != null) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        com.yhchat.canary.ui.social.SocialScreen(account, intent.getLongExtra("providerPeer", 0L),
                            onBack = { finish() })
                    }
                } else UserDetailScreen(
                    userId = userId,
                    userName = userName,
                    groupId = groupId,
                    viewModel = viewModel,
                    onBackClick = { finish() }
                )
            }
        }
    }
}

@Composable
private fun RemarkEditorDialog(
    config: RemarkEditorConfig,
    remarkInfo: RemarkInfo,
    isSaving: Boolean,
    onDismiss: () -> Unit,
    onSave: (String, String, List<RemarkExtraEntry>) -> Unit
) {
    val mode = config.mode
    var primaryValue by remember(config) { mutableStateOf(config.initialPrimary) }
    var otherKey by remember(config) { mutableStateOf(config.initialKey) }
    var otherValue by remember(config) { mutableStateOf(config.initialValue) }

    val title = when (mode) {
        RemarkEditorMode.Name -> "编辑备注名"
        RemarkEditorMode.Phone -> "编辑手机号"
        is RemarkEditorMode.Other -> if (mode.isNew) "添加其他备注" else "编辑其他备注"
    }

    val confirmEnabled = when (mode) {
        is RemarkEditorMode.Other -> otherKey.isNotBlank() && otherValue.isNotBlank()
        else -> true
    } && !isSaving

    val showDelete = when (mode) {
        RemarkEditorMode.Name -> remarkInfo.remarkName.isNotEmpty()
        RemarkEditorMode.Phone -> remarkInfo.phoneNumber.isNotEmpty()
        is RemarkEditorMode.Other -> !mode.isNew && config.targetIndex != null
    }

    fun handleSave() {
        when (mode) {
            RemarkEditorMode.Name -> onSave(primaryValue.trim(), remarkInfo.phoneNumber, remarkInfo.extraRemarks)
            RemarkEditorMode.Phone -> onSave(remarkInfo.remarkName, primaryValue.trim(), remarkInfo.extraRemarks)
            is RemarkEditorMode.Other -> {
                val updated = remarkInfo.extraRemarks.toMutableList()
                val entry = RemarkExtraEntry(otherKey.trim(), otherValue.trim())
                val index = config.targetIndex
                if (!mode.isNew && index != null && index in updated.indices) {
                    updated[index] = entry
                } else {
                    updated.add(entry)
                }
                onSave(remarkInfo.remarkName, remarkInfo.phoneNumber, updated)
            }
        }
    }

    fun handleDelete() {
        when (mode) {
            RemarkEditorMode.Name -> onSave("", remarkInfo.phoneNumber, remarkInfo.extraRemarks)
            RemarkEditorMode.Phone -> onSave(remarkInfo.remarkName, "", remarkInfo.extraRemarks)
            is RemarkEditorMode.Other -> {
                val updated = remarkInfo.extraRemarks.toMutableList()
                val index = config.targetIndex
                if (index != null && index in updated.indices) {
                    updated.removeAt(index)
                }
                onSave(remarkInfo.remarkName, remarkInfo.phoneNumber, updated)
            }
        }
    }

    AlertDialog(
        onDismissRequest = {
            if (!isSaving) onDismiss()
        },
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                when (mode) {
                    RemarkEditorMode.Name, RemarkEditorMode.Phone -> {
                        OutlinedTextField(
                            value = primaryValue,
                            onValueChange = { primaryValue = it },
                            singleLine = true,
                            label = { Text(if (mode is RemarkEditorMode.Name) "备注名" else "手机号") },
                            enabled = !isSaving
                        )
                    }

                    is RemarkEditorMode.Other -> {
                        OutlinedTextField(
                            value = otherKey,
                            onValueChange = { otherKey = it },
                            singleLine = true,
                            label = { Text("备注名") },
                            enabled = !isSaving
                        )
                        OutlinedTextField(
                            value = otherValue,
                            onValueChange = { otherValue = it },
                            label = { Text("备注内容") },
                            enabled = !isSaving
                        )
                    }
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (showDelete) {
                    TextButton(onClick = { if (!isSaving) handleDelete() }, enabled = !isSaving) {
                        Text("删除")
                    }
                }
                Button(onClick = { handleSave() }, enabled = confirmEnabled) {
                    if (isSaving) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Text("确定")
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = { if (!isSaving) onDismiss() }, enabled = !isSaving) {
                Text("取消")
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UserDetailScreen(
    userId: String,
    userName: String,
    groupId: String?,
    viewModel: UserDetailViewModel,
    onBackClick: () -> Unit
) {
    val context = LocalContext.current
    val view = LocalView.current
    val activity = context as? Activity
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    val showCollapsedTitle by remember { computedStateOf { listState.firstVisibleItemIndex > 0 } }

    val isLightTheme = !androidx.compose.foundation.isSystemInDarkTheme()
    
    val navigationBarColor = MaterialTheme.colorScheme.background

    SideEffect {
        val window = activity?.window ?: return@SideEffect

        // 设置 system bars 颜色
        @Suppress("DEPRECATION")
        window.statusBarColor = navigationBarColor.toArgb()
        @Suppress("DEPRECATION")
        com.yhchat.canary.ui.base.SystemBarUtils.transparentNavigationBar(window)

        // 设置图标颜色：浅色主题用深色图标；深色主题用浅色图标
        val controller = WindowCompat.getInsetsController(window, view)
        controller.isAppearanceLightStatusBars = isLightTheme
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            controller.isAppearanceLightNavigationBars = isLightTheme
        }

        // Android 10+ 禁用系统强制对比度，避免导航栏被强制变亮
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
    }
    
    LaunchedEffect(userId, groupId) {
        viewModel.load(userId, groupId)
    }

    LaunchedEffect(uiState.actionMessage) {
        uiState.actionMessage?.let {
            Toast.makeText(context, it, Toast.LENGTH_SHORT).show()
            viewModel.consumeActionMessage()
        }
    }

    LaunchedEffect(uiState.friendDeleted) {
        if (uiState.friendDeleted) {
            viewModel.consumeFriendDeleted()
            onBackClick()
        }
    }
    
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(rememberTopAppBarState())

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = if (showCollapsedTitle) {
                            uiState.userDetail?.name ?: userName.ifBlank { "用户详情" }
                        } else {
                            "用户详情"
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontWeight = FontWeight.SemiBold
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回")
                    }
                },
                actions = {
                    // 顶栏主操作（更多）：MD3 Expressive 的填充按钮
                    TopBarActionButton(
                        icon = Icons.Default.MoreVert,
                        contentDescription = "更多",
                        onClick = { viewModel.openMoreSheet() }
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    scrolledContainerColor = MaterialTheme.colorScheme.background
                ),
                scrollBehavior = scrollBehavior
            )
        }
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            when {
                uiState.isLoading -> {
                    CircularProgressIndicator(
                        modifier = Modifier.align(Alignment.Center)
                    )
                }
                uiState.error != null -> {
                    Column(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = uiState.error ?: "加载失败",
                            color = MaterialTheme.colorScheme.error
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Button(onClick = { viewModel.load(userId, groupId) }) {
                            Text("重试")
                        }
                    }
                }
                uiState.userDetail != null -> {
                    val userDetail = uiState.userDetail!!
                    UserDetailContent(
                        userDetail = userDetail,
                        createdBoards = uiState.createdBoards,
                        isLoadingBoards = uiState.isLoadingBoards,
                        createdStickerPacks = uiState.createdStickerPacks,
                        isLoadingStickerPacks = uiState.isLoadingStickerPacks,
                        token = uiState.token,
                        listState = listState,
                        isInAddressBook = uiState.isInAddressBook,
                        isCheckingAddressBook = uiState.isCheckingAddressBook,
                        onPrimaryAction = {
                            if (uiState.isInAddressBook) {
                                val intent = Intent(context, ChatActivity::class.java).apply {
                                    putExtra("chatId", userId)
                                    putExtra("chatType", 1)
                                    putExtra("chatName", userDetail.name)
                                }
                                context.startActivity(intent)
                            } else {
                                viewModel.openAddFriendDialog()
                            }
                        },
                        onShowUserInfo = viewModel::openUserInfoDialog,
                        onAvatarClick = viewModel::openImageViewer,
                        onEditRemarkName = { viewModel.openNameEditor(userDetail.id) },
                        onEditRemarkPhone = { viewModel.openPhoneEditor(userDetail.id) },
                        onAddOtherRemark = { viewModel.openOtherRemarkEditor(userDetail.id, null, "", "") },
                        onEditOtherRemark = { index, entry ->
                            viewModel.openOtherRemarkEditor(
                                userDetail.id,
                                index,
                                entry.key,
                                entry.value
                            )
                        }
                    )
                }
            }
        }

        if (uiState.showUserInfoDialog && uiState.userDetail != null) {
            UserInfoDialog(
                userDetail = uiState.userDetail!!,
                onDismiss = viewModel::dismissUserInfoDialog
            )
        }

        if (uiState.showImageViewer && uiState.currentImageUrl.isNotBlank()) {
            com.yhchat.canary.ui.components.ImageViewer(
                imageUrl = uiState.currentImageUrl,
                onDismiss = viewModel::dismissImageViewer
            )
        }

        if (uiState.remarkEditorConfig != null && uiState.userDetail != null) {
            val remarkInfo = uiState.userDetail?.remarkInfo ?: RemarkInfo("", "", "", emptyList())
            val config = uiState.remarkEditorConfig!!
            RemarkEditorDialog(
                config = config,
                remarkInfo = remarkInfo,
                isSaving = uiState.isSavingRemark,
                onDismiss = {
                    if (!uiState.isSavingRemark) {
                        viewModel.dismissRemarkEditor()
                    }
                },
                onSave = { name, phone, others ->
                    if (!uiState.isSavingRemark) {
                        viewModel.saveRemark(config.friendId, name, phone, others)
                    }
                }
            )
        }
        
        if (uiState.showAddFriendDialog) {
            AlertDialog(
                onDismissRequest = {
                    if (!uiState.isAddingFriend) {
                        viewModel.dismissAddFriendDialog()
                    }
                },
                title = { Text("添加好友") },
                text = {
                    Column {
                        Text("确定要添加 ${uiState.userDetail?.name ?: userName} 为好友吗？")
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedTextField(
                            value = uiState.addFriendRemark,
                            onValueChange = viewModel::updateAddFriendRemark,
                            label = { Text("申请备注（可选）") },
                            singleLine = true,
                            enabled = !uiState.isAddingFriend,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            if (uiState.isAddingFriend) return@Button
                            viewModel.confirmAddFriend(userId)
                        },
                        enabled = !uiState.isAddingFriend
                    ) {
                        if (uiState.isAddingFriend) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else {
                            Text("添加")
                        }
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = viewModel::dismissAddFriendDialog,
                        enabled = !uiState.isAddingFriend
                    ) {
                        Text("取消")
                    }
                }
            )
        }

        if (uiState.showGagDialog && groupId != null) {
            GagMemberDialog(
                userName = uiState.userDetail?.name ?: userName,
                isLoading = uiState.isProcessingMemberAction,
                onConfirm = { gagTime ->
                    if (!uiState.isProcessingMemberAction) {
                        viewModel.gagMember(groupId, userId, gagTime)
                        viewModel.dismissGagDialog()
                    }
                },
                onDismiss = {
                    if (!uiState.isProcessingMemberAction) {
                        viewModel.dismissGagDialog()
                    }
                }
            )
        }

        if (uiState.showMoreSheet) {
            // 点菜单项不再自动关掉弹窗：只有「会跳转到其它页面」的项才关闭，
            // 弹对话框（账号信息/分享/举报/删除确认等）、开关和原地执行的动作保持打开，
            // 免得点一下整个弹窗就没了、还得重新打开。
            ModalBottomSheet(
                onDismissRequest = viewModel::dismissMoreSheet,
                sheetState = rememberModalBottomSheetState()
            ) {
                val scrollState = rememberScrollState()
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(scrollState)
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    SheetMenuGroup {
                        SheetMenuHeader(title = "互动")

                        SheetMenuItem(
                            icon = Icons.AutoMirrored.Filled.ManageSearch,
                            title = "搜索聊天记录",
                            onClick = {
                                viewModel.dismissMoreSheet()
                                com.yhchat.canary.ui.group.ChatSearchActivity.start(
                                    context,
                                    userId,
                                    1,
                                    uiState.userDetail?.name ?: userName
                                )
                            }
                        )

                        SheetMenuItem(
                            icon = Icons.Default.Search,
                            title = "账号信息",
                            onClick = {
                                viewModel.openUserInfoDialog()
                            }
                        )

                        SheetMenuItem(
                            icon = Icons.Default.Share,
                            title = "分享好友",
                            onClick = {
                                viewModel.openShareDialog()
                            }
                        )

                        SheetMenuItem(
                            icon = Icons.Default.Report,
                            title = "举报",
                            onClick = {
                                viewModel.openReportDialog()
                            }
                        )

                        SheetMenuItem(
                            icon = Icons.Default.Wallpaper,
                            title = "聊天背景",
                            onClick = {
                                viewModel.dismissMoreSheet()
                                com.yhchat.canary.ui.background.ChatBackgroundActivity.start(
                                    context,
                                    userId,
                                    uiState.userDetail?.name ?: userName
                                )
                            }
                        )

                        SheetMenuItem(
                            icon = if (uiState.isNoNotify) {
                                Icons.Default.NotificationsOff
                            } else {
                                Icons.Default.Notifications
                            },
                            title = "免打扰",
                            subtitle = if (uiState.isNoNotify) "已开启" else "未开启",
                            enabled = !uiState.isSettingNoNotify,
                            onClick = {
                                if (uiState.isSettingNoNotify) return@SheetMenuItem
                                viewModel.setNoNotify(userId, !uiState.isNoNotify)
                            },
                            trailing = {
                                if (uiState.isSettingNoNotify) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(20.dp),
                                        strokeWidth = 2.dp
                                    )
                                } else {
                                    Switch(
                                        checked = uiState.isNoNotify,
                                        onCheckedChange = { checked ->
                                            if (uiState.isSettingNoNotify) return@Switch
                                            viewModel.setNoNotify(userId, checked)
                                        },
                                        enabled = !uiState.isSettingNoNotify
                                    )
                                }
                            }
                        )
                    }

                    if (!uiState.isCheckingAddressBook && uiState.isInAddressBook) {
                        SheetMenuGroup {
                            SheetMenuItem(
                                icon = Icons.Default.Delete,
                                title = "删除好友",
                                isDestructive = true,
                                onClick = {
                                    viewModel.openDeleteFriendDialog()
                                }
                            )
                        }
                    }

                    if (groupId != null) {
                        SheetMenuGroup {
                            SheetMenuHeader(title = "群聊管理")

                            if (uiState.targetUserPermission == 2) {
                                SheetMenuItem(
                                    icon = Icons.Default.AdminPanelSettings,
                                    title = "卸任管理员",
                                    enabled = !uiState.isProcessingMemberAction,
                                    onClick = {
                                        if (!uiState.isProcessingMemberAction) {
                                            viewModel.setMemberRole(groupId, userId, 0)
                                        }
                                    }
                                )
                            } else if (uiState.targetUserPermission == 0) {
                                SheetMenuItem(
                                    icon = Icons.Default.AdminPanelSettings,
                                    title = "设为管理员",
                                    enabled = !uiState.isProcessingMemberAction,
                                    onClick = {
                                        if (!uiState.isProcessingMemberAction) {
                                            viewModel.setMemberRole(groupId, userId, 2)
                                        }
                                    }
                                )
                            }

                            SheetMenuItem(
                                icon = Icons.Default.Delete,
                                title = "踢出群聊",
                                enabled = !uiState.isProcessingMemberAction,
                                isDestructive = true,
                                onClick = {
                                    if (!uiState.isProcessingMemberAction) {
                                        viewModel.removeMember(groupId, userId)
                                    }
                                }
                            )
                            SheetMenuItem(
                                icon = Icons.Default.Block,
                                title = "禁言",
                                enabled = !uiState.isProcessingMemberAction,
                                onClick = {
                                    viewModel.openGagDialog()
                                }
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                }
            }
        }

        if (uiState.showDeleteFriendDialog) {
            AlertDialog(
                onDismissRequest = viewModel::dismissDeleteFriendDialog,
                title = {
                    Text(
                        text = "删除好友",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                },
                text = {
                    Text("确定要删除好友「${uiState.userDetail?.name ?: userName}」吗？")
                },
                confirmButton = {
                    Button(
                        onClick = {
                            viewModel.dismissDeleteFriendDialog()
                            viewModel.deleteFriend(userId)
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError
                        )
                    ) {
                        Text("删除", color = MaterialTheme.colorScheme.onError)
                    }
                },
                dismissButton = {
                    TextButton(onClick = viewModel::dismissDeleteFriendDialog) {
                        Text("取消")
                    }
                }
            )
        }

        if (uiState.showReportDialog) {
            ReportDialog(
                chatId = userId,
                chatType = 1,
                chatName = uiState.userDetail?.name ?: userName,
                onDismiss = viewModel::dismissReportDialog,
                onSuccess = {
                    Toast.makeText(context, "举报已提交", Toast.LENGTH_SHORT).show()
                }
            )
        }
        
        if (uiState.showShareDialog) {
            com.yhchat.canary.ui.components.ShareDialog(
                chatId = userId,
                chatType = 1, // 用户
                chatName = uiState.userDetail?.name ?: userName,
                onDismiss = viewModel::dismissShareDialog
            )
        }
    }
}

@Composable
private fun GagMemberDialog(
    userName: String,
    isLoading: Boolean,
    onConfirm: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val gagOptions = listOf(
        0 to "取消禁言",
        600 to "禁言10分钟",
        3600 to "禁言1小时",
        21600 to "禁言6小时",
        43200 to "禁言12小时",
        1 to "永久禁言"
    )

    AlertDialog(
        onDismissRequest = if (!isLoading) onDismiss else { {} },
        title = { Text("禁言 $userName") },
        text = {
            Column {
                Spacer(modifier = Modifier.height(8.dp))
                gagOptions.forEach { (gagTime, label) ->
                    TextButton(
                        onClick = { onConfirm(gagTime) },
                        enabled = !isLoading,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(label, modifier = Modifier.fillMaxWidth())
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isLoading) {
                Text("取消")
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun UserDetailContent(
    userDetail: UserDetail,
    createdBoards: List<com.yhchat.canary.data.model.BoardsByCreateItem>,
    isLoadingBoards: Boolean,
    createdStickerPacks: List<com.yhchat.canary.data.model.StickerCatalogPack>,
    isLoadingStickerPacks: Boolean,
    token: String,
    listState: androidx.compose.foundation.lazy.LazyListState,
    isInAddressBook: Boolean,
    isCheckingAddressBook: Boolean,
    onPrimaryAction: () -> Unit,
    onShowUserInfo: () -> Unit,
    onAvatarClick: (String) -> Unit,
    onEditRemarkName: () -> Unit,
    onEditRemarkPhone: () -> Unit,
    onAddOtherRemark: () -> Unit,
    onEditOtherRemark: (Int, RemarkExtraEntry) -> Unit
) {
    val context = LocalContext.current

    val tabs = remember { listOf("备注与资料", "表情包", "创建的板块") }
    // 切换用户时回到第一个标签，旋转屏幕时仍恢复当前标签。
    var selectedTab by rememberSaveable(userDetail.id) { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        // 头部不放进 pager：它是所有页签共享的身份信息，
        // 跟着页签一起滑动会让用户在切换时丢失「我在看谁」的上下文
        item(key = "hero") {
            Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                UserHeroCard(
                    avatarUrl = userDetail.avatarUrl,
                    name = userDetail.name,
                    idText = userDetail.id,
                    isVip = userDetail.isVip == 1,
                    medals = userDetail.medalList,
                    isPrimaryLoading = isCheckingAddressBook,
                    primaryButtonText = if (isInAddressBook) "发消息" else "添加",
                    onPrimaryAction = onPrimaryAction,
                    onInfoClick = onShowUserInfo,
                    onAvatarClick = onAvatarClick
                )
            }
        }

        stickyHeader(key = "tabs") {
            val icons = listOf(Icons.Default.Person, Icons.Default.EmojiEmotions, Icons.Default.Dashboard)
            val counts = listOf(
                null,
                if (isLoadingStickerPacks) "…" else createdStickerPacks.size.toString(),
                if (isLoadingBoards) "…" else createdBoards.size.toString()
            )
            // 保留原生 Tab 的选中语义，用色面和形状区分当前内容。
            Row(
                modifier = Modifier
                    .background(MaterialTheme.colorScheme.background)
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .fillMaxWidth()
                    .selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                tabs.forEachIndexed { index, title ->
                    val selected = index == selectedTab
                    val cornerRadius by animateDpAsState(
                        targetValue = if (selected) 24.dp else 16.dp,
                        animationSpec = spring(dampingRatio = 0.8f, stiffness = 500f),
                        label = "profileTabShape"
                    )
                    val background by animateColorAsState(
                        targetValue = if (selected) MaterialTheme.colorScheme.secondaryContainer
                            else MaterialTheme.colorScheme.surfaceContainerLow,
                        label = "profileTabColor"
                    )
                    Tab(
                        selected = selected,
                        onClick = {
                            if (selectedTab != index) {
                                selectedTab = index
                                // 已滚过头部时，新标签从内容开头展示。
                                if (listState.firstVisibleItemIndex > 0) {
                                    scope.launch { listState.scrollToItem(1) }
                                }
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(cornerRadius))
                            .background(background),
                        selectedContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(icons[index], contentDescription = null, modifier = Modifier.size(20.dp))
                                counts[index]?.let { Text(it, style = MaterialTheme.typography.labelMedium) }
                            }
                            Text(
                                text = title,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            }
        }

        when (selectedTab) {
            2 -> boardsTab(
                boards = createdBoards,
                isLoading = isLoadingBoards,
                onBoardClick = { board ->
                    val intent = Intent(context, BoardDetailActivity::class.java).apply {
                        putExtra("board_id", board.id)
                        putExtra("board_name", board.name)
                        putExtra("token", token)
                    }
                    context.startActivity(intent)
                }
            )
            1 -> stickerPacksTab(
                packs = createdStickerPacks,
                isLoading = isLoadingStickerPacks,
                onPackClick = { pack ->
                    com.yhchat.canary.ui.sticker.StickerPackDetailActivity.start(context, pack.id.toString())
                }
            )
            else -> item(key = "profile") {
                ProfileAndRemarkTab(
                    userDetail = userDetail,
                    onEditRemarkName = onEditRemarkName,
                    onEditRemarkPhone = onEditRemarkPhone,
                    onAddOtherRemark = onAddOtherRemark,
                    onEditOtherRemark = onEditOtherRemark
                )
            }
        }
    }
}

/** 分区行直接加入外层列表，滚动时只创建可见内容。 */
private fun LazyListScope.boardsTab(
    boards: List<com.yhchat.canary.data.model.BoardsByCreateItem>,
    isLoading: Boolean,
    onBoardClick: (com.yhchat.canary.data.model.BoardsByCreateItem) -> Unit
) {
    when {
        isLoading -> item(key = "boards_loading") { ProfileTabLoading() }
        boards.isEmpty() -> item(key = "boards_empty") { EmptyTabHint("还没有创建任何板块") }
        else -> itemsIndexed(boards, key = { _, board -> "board_${board.id}" }) { index, board ->
            Box(Modifier.padding(horizontal = 16.dp, vertical = 1.dp)) {
                ListRow(
                    leading = {
                        AsyncImage(
                            model = ImageUtils.createBoardImageRequest(LocalContext.current, board.avatar),
                            contentDescription = null,
                            modifier = Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)),
                            contentScale = ContentScale.Crop
                        )
                    },
                    title = board.name,
                    subtitle = "ID ${board.id}",
                    onClick = { onBoardClick(board) },
                    first = index == 0,
                    last = index == boards.lastIndex
                )
            }
        }
    }
}

/** 第三方表情包目录与分区共用外层滚动容器，独立显示加载状态。 */
private fun LazyListScope.stickerPacksTab(
    packs: List<com.yhchat.canary.data.model.StickerCatalogPack>,
    isLoading: Boolean,
    onPackClick: (com.yhchat.canary.data.model.StickerCatalogPack) -> Unit
) {
    when {
        isLoading -> item(key = "packs_loading") { ProfileTabLoading() }
        packs.isEmpty() -> item(key = "packs_empty") {
            EmptyTabHint("在表情包目录里没有找到这个作者的作品")
        }
        else -> itemsIndexed(packs, key = { _, pack -> "pack_${pack.id}" }) { index, pack ->
            Box(Modifier.padding(horizontal = 16.dp, vertical = 1.dp)) {
                ListRow(
                    leading = {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.tertiaryContainer,
                            modifier = Modifier.size(44.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Default.EmojiEmotions,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    },
                    title = pack.name.ifBlank { "未命名表情包" },
                    subtitle = "${pack.stickerCount} 个表情 · ID ${pack.id}",
                    onClick = { onPackClick(pack) },
                    first = index == 0,
                    last = index == packs.lastIndex
                )
            }
        }
    }
}

@Composable
private fun ProfileTabLoading() {
    Box(
        modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
        contentAlignment = Alignment.Center
    ) {
        CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
    }
}
/**
 * 「备注与资料」页签：原来的备注信息 + 个人资料合并成一页。
 *
 * 两段之间用带标题的分隔区隔开，不再各自套一层卡片 ——
 * 卡片套卡片在 Expressive 里是反模式，层级应该靠字重和留白建立。
 */
@Composable
private fun ProfileAndRemarkTab(
    userDetail: UserDetail,
    onEditRemarkName: () -> Unit,
    onEditRemarkPhone: () -> Unit,
    onAddOtherRemark: () -> Unit,
    onEditOtherRemark: (Int, RemarkExtraEntry) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        val remark = userDetail.remarkInfo
        if (remark != null) {
            SectionLabel(
                text = "备注信息",
                action = {
                    TextButton(onClick = onAddOtherRemark) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("添加备注")
                    }
                }
            )
            Surface(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                Column {
                    ProfileDetailRow("备注名", remark.remarkName.ifBlank { "未设置" }, onEditRemarkName)
                    ProfileDetailRow("手机号", remark.phoneNumber.ifBlank { "未设置" }, onEditRemarkPhone)
                    remark.extraRemarks.forEachIndexed { index, entry ->
                        ProfileDetailRow(
                            entry.key.ifBlank { "备注${index + 1}" },
                            entry.value,
                            onClick = { onEditOtherRemark(index, entry) }
                        )
                    }
                }
            }
        }

        val profile = userDetail.profileInfo
        if (profile != null) {
            SectionLabel(text = "个人资料")
            Surface(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                Column {
                    if (profile.introduction.isNotBlank()) ProfileDetailRow("简介", profile.introduction, linkify = true)
                    if (profile.lastActiveTime.isNotBlank()) ProfileDetailRow("上次活跃", profile.lastActiveTime)
                    ProfileDetailRow("性别", when (profile.gender) {
                        1 -> "男"
                        2 -> "女"
                        else -> "其他"
                    })
                    if (profile.birthday > 0) {
                        val birthday = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.getDefault())
                            .format(java.util.Date(profile.birthday * 1000))
                        ProfileDetailRow("生日", birthday)
                    }
                    if (profile.city.isNotBlank()) ProfileDetailRow("城市", profile.city)
                    if (profile.district.isNotBlank()) ProfileDetailRow("地区", profile.district)
                }
            }
        }
        if (remark == null && profile == null) EmptyTabHint("暂时没有可展示的资料")
    }
}

/** 标签与值上下排列，给长简介留足宽度；可编辑的行明确显示编辑入口。 */
@Composable
private fun ProfileDetailRow(
    label: String,
    value: String,
    onClick: (() -> Unit)? = null,
    linkify: Boolean = false
) {
    val interactionModifier = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(interactionModifier)
            .heightIn(min = 72.dp)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (linkify) {
                LinkText(
                    text = value,
                    style = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface)
                )
            } else {
                Text(value, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
            }
        }
        if (onClick != null) {
            Icon(
                Icons.Default.Edit,
                contentDescription = "编辑$label",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

/** 页签内的小节标题，可带右侧操作 */
@Composable
private fun SectionLabel(
    text: String,
    action: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.weight(1f)
        )
        action?.invoke()
    }
}

/** 通用的「图标 + 两行文字 + 箭头」列表行，行高和留白按 Expressive 的手感给 */
@Composable
private fun ListRow(
    leading: @Composable () -> Unit,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    first: Boolean = true,
    last: Boolean = true
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(
                topStart = if (first) 24.dp else 4.dp,
                topEnd = if (first) 24.dp else 4.dp,
                bottomStart = if (last) 24.dp else 4.dp,
                bottomEnd = if (last) 24.dp else 4.dp
            ))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .clickable(onClick = onClick)
            .heightIn(min = 80.dp)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        leading()
        Spacer(modifier = Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Icon(
            imageVector = androidx.compose.material.icons.Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
        )
    }
}

/** 空页签的统一提示 */
@Composable
private fun EmptyTabHint(text: String) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Surface(
            modifier = Modifier.size(72.dp),
            shape = RoundedCornerShape(26.dp),
            color = MaterialTheme.colorScheme.secondaryContainer
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    Icons.Default.Inbox,
                    contentDescription = null,
                    modifier = Modifier.size(32.dp),
                    tint = MaterialTheme.colorScheme.onSecondaryContainer
                )
            }
        }
        Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun UserHeroCard(
    avatarUrl: String,
    name: String,
    idText: String,
    isVip: Boolean,
    medals: List<MedalInfo>,
    isPrimaryLoading: Boolean,
    primaryButtonText: String,
    onPrimaryAction: () -> Unit,
    onInfoClick: () -> Unit,
    onAvatarClick: (String) -> Unit,
    showPrimary: Boolean = true,
    coverUrl: String = "",
    identityExtra: (@Composable () -> Unit)? = null
) {
    val context = LocalContext.current
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        // 身份区用一整块色面，操作放在色面之外，避免卡片中再叠卡片。
        Surface(
            shape = RoundedCornerShape(topStart = 36.dp, topEnd = 36.dp, bottomEnd = 36.dp, bottomStart = 12.dp),
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                if (coverUrl.isNotBlank()) AsyncImage(coverUrl, "个人封面",
                    Modifier.fillMaxWidth().height(144.dp).clip(MaterialTheme.shapes.large).clickable { onAvatarClick(coverUrl) },
                    contentScale = ContentScale.Crop)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(32.dp),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.size(96.dp)
                    ) {
                        AsyncImage(
                            model = ImageRequest.Builder(context).data(avatarUrl).crossfade(true).build(),
                            contentDescription = "查看用户头像",
                            modifier = Modifier
                                .padding(4.dp)
                                .clip(RoundedCornerShape(28.dp))
                                .clickable(enabled = avatarUrl.isNotBlank()) { onAvatarClick(avatarUrl) },
                            contentScale = ContentScale.Crop
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "用户主页",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        if (isVip) VipBadge()
                        identityExtra?.invoke()
                    }
                }
                // 昵称独占一行，长昵称和放大字体都不会挤掉 VIP 标识。
                Text(
                    text = name.ifBlank { "未命名用户" },
                    style = MaterialTheme.typography.headlineLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                Surface(
                    onClick = {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE)
                            as? android.content.ClipboardManager
                        clipboard?.setPrimaryClip(android.content.ClipData.newPlainText("userId", idText))
                        Toast.makeText(context, "已复制用户 ID", Toast.LENGTH_SHORT).show()
                    },
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.65f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.ContentCopy, contentDescription = "复制用户 ID", modifier = Modifier.size(16.dp))
                        Text("ID $idText", style = MaterialTheme.typography.labelLarge)
                    }
                }
                if (medals.isNotEmpty()) {
                    // 勋章换行显示且不截掉数量，适应窄屏和大字体。
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        medals.forEach { medal ->
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                            ) {
                                Text(
                                    text = medal.name,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                        }
                    }
                }
            }
        }
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (showPrimary) Button(
                onClick = onPrimaryAction,
                modifier = Modifier.heightIn(min = 56.dp),
                shape = RoundedCornerShape(20.dp),
                contentPadding = PaddingValues(horizontal = 24.dp, vertical = 14.dp),
                enabled = !isPrimaryLoading
            ) {
                if (isPrimaryLoading) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                } else {
                    Icon(
                        imageVector = if (primaryButtonText == "发消息") Icons.AutoMirrored.Filled.Chat else Icons.Default.PersonAdd,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(if (isPrimaryLoading) "正在检查…" else primaryButtonText, style = MaterialTheme.typography.titleSmall)
            }
            FilledTonalButton(
                onClick = onInfoClick,
                modifier = Modifier.heightIn(min = 56.dp),
                shape = RoundedCornerShape(20.dp),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp)
            ) {
                Icon(Icons.Default.Info, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text("账号信息", style = MaterialTheme.typography.titleSmall)
            }
        }
    }
}

@Composable
private fun VipBadge() {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = MaterialTheme.colorScheme.primary
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.Star,
                contentDescription = "VIP",
                modifier = Modifier.size(14.dp),
                tint = MaterialTheme.colorScheme.onPrimary
            )
            Text(
                text = "VIP",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onPrimary,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun UserInfoDialog(
    userDetail: UserDetail,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("确定")
            }
        },
        title = {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(userDetail.name)
                if (userDetail.isVip == 1) {
                    VipBadge()
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                InfoRow("UID", userDetail.id)
                InfoRow("注册时间", userDetail.registerTime)
                InfoRow("在线天数", "${userDetail.onlineDay} 天")
                InfoRow("连续在线", "${userDetail.continuousOnlineDay} 天")
                if (userDetail.ipGeo.isNotEmpty()) {
                    InfoRow("IP归属地", userDetail.ipGeo)
                }
                if (userDetail.isVip == 1 && userDetail.vipExpiredTime > 0) {
                    val expireDate = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.getDefault())
                        .format(java.util.Date(userDetail.vipExpiredTime * 1000))
                    InfoRow("VIP到期时间", expireDate)
                }
                if (userDetail.banTime > 0) {
                    val banDate = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.getDefault())
                        .format(java.util.Date(userDetail.banTime * 1000))
                    InfoRow("封禁结束时间", banDate, MaterialTheme.colorScheme.error)
                }
            }
        }
    )
}

@Composable
fun InfoRow(
    label: String,
    value: String,
    valueColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurface,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(0.4f),
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(0.6f),
            textAlign = TextAlign.End,
            color = valueColor
        )
    }
}

