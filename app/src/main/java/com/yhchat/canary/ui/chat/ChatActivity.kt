package com.yhchat.canary.ui.chat

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.ui.base.BaseActivity
import com.yhchat.canary.ui.components.rememberBooleanPreference
import com.yhchat.canary.ui.theme.YhchatCanaryTheme
import com.yhchat.canary.ui.user.UserDetailActivity
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@AndroidEntryPoint
class ChatActivity : BaseActivity() {
    @Inject lateinit var owner: SessionOwner
    
    // 使用状态管理会话参数，以便在 onNewIntent 中更新
    private var chatId by mutableStateOf("")
    private var chatType by mutableStateOf(1)
    private var chatName by mutableStateOf("")
    private var chatAvatarUrl by mutableStateOf<String?>(null)
    private var currentUserId by mutableStateOf("")
    
    // 搜索跳转参数
    private var searchTargetMsgId by mutableStateOf<String?>(null)
    private var searchTargetMsgSeq by mutableStateOf<Long?>(null)
    private var launchedFromBubble by mutableStateOf(false)
    
    private data class PendingImage(val uri: Uri, val originalGif: Boolean = false)
    private var pendingImages by mutableStateOf<List<PendingImage>>(emptyList())
    private var gifToConfirm by mutableStateOf<Uri?>(null)

    private val imageEditorLauncher = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val editedUri = result.data?.data
        if (result.resultCode == RESULT_OK && editedUri != null) {
            pendingImages = listOf(PendingImage(editedUri))
        }
    }

    private fun editImage(uri: Uri, mimeType: String) {
        val editIntent = Intent(this, org.avium.screenshotedit.MainActivity::class.java).apply {
            action = Intent.ACTION_EDIT
            setDataAndType(uri, mimeType)
            putExtra(org.avium.screenshotedit.EXTRA_PRESERVE_SOURCE, true)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        imageEditorLauncher.launch(editIntent)
    }

    private fun pickedImageType(uri: Uri): String {
        val mime = runCatching { contentResolver.getType(uri) }.getOrNull()
        if (!mime.isNullOrBlank() && mime != "image/*" && mime != "application/octet-stream") return mime
        val gif = runCatching {
            contentResolver.openInputStream(uri)?.use { input ->
                val signature = ByteArray(6)
                java.io.DataInputStream(input).readFully(signature)
                String(signature, Charsets.US_ASCII) in listOf("GIF87a", "GIF89a")
            }
        }.getOrNull()
        return if (gif == true) "image/gif" else mime ?: "image/*"
    }

    // 图片选择器 - 系统选择器多选
    private val imagePickerLauncher = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.GetMultipleContents()
    ) { uris ->
        val selected = uris.filterNotNull()
        if (selected.isNotEmpty()) {
            if (selected.size == 1) {
                val uri = selected.single()
                val target = chatId to chatType
                lifecycleScope.launch {
                    val mime = withContext(Dispatchers.IO) { pickedImageType(uri) }
                    if (target != (chatId to chatType)) return@launch
                    if (mime.equals("image/gif", ignoreCase = true)) gifToConfirm = uri
                    else editImage(uri, mime)
                }
            } else {
                pendingImages = selected.map { PendingImage(it) }
            }
        }
    }
    
    // 文件选择器
    private val filePickerLauncher = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.GetContent()
    ) { uri ->
        uri?.let { selectedUri ->
            fileUriToSend = selectedUri
        }
    }
    
    // 视频选择器
    private val videoPickerLauncher = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.GetContent()
    ) { uri ->
        uri?.let { selectedUri ->
            videoUriToSend = selectedUri
        }
    }
    
    // 相机拍照
    private var cameraImageUri by mutableStateOf<android.net.Uri?>(null)
    private val cameraLauncher = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.TakePicture()
    ) { success ->
        if (success) {
            cameraImageUri?.let { uri ->
                pendingImages = listOf(PendingImage(uri))
            }
        }
    }
    
    private var fileUriToSend by mutableStateOf<android.net.Uri?>(null)
    private var videoUriToSend by mutableStateOf<android.net.Uri?>(null)
    
    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        
        // 从Intent中读取参数
        updateChatParams(intent)
        
        setContent {
            YhchatCanaryTheme {
                val enableAnimations by rememberBooleanPreference(
                    preferencesName = "chat_settings",
                    key = "enable_chat_animations",
                    defaultValue = true,
                    mode = Context.MODE_PRIVATE
                )
                val navigationBarColor = android.graphics.Color.TRANSPARENT
                val view = LocalView.current
                val isLightTheme = !androidx.compose.foundation.isSystemInDarkTheme()
                
                SideEffect {
                    val insetsController = WindowCompat.getInsetsController(window, view)

                    // ChatScreen owns status-bar appearance using the actual wallpaper.
                    
                    // 设置导航栏，让手势线自动适配
                    window.navigationBarColor = navigationBarColor
                    
                    // Android 8.0+ 设置导航栏图标和手势线颜色
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        insetsController.isAppearanceLightNavigationBars = isLightTheme
                    }
                    
                    // Android 10+ 禁用强制对比度
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        window.isNavigationBarContrastEnforced = false
                    }
                }
                Surface(color = MaterialTheme.colorScheme.background) {
                    if (chatId.isBlank()) {
                        Box(
                            modifier = androidx.compose.ui.Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (launchedFromBubble) "对话泡未拿到会话参数" else "会话参数为空",
                                color = MaterialTheme.colorScheme.onBackground
                            )
                        }
                    } else {
                        gifToConfirm?.let { uri ->
                            AlertDialog(
                                onDismissRequest = { gifToConfirm = null },
                                title = { Text("是否直接发送 GIF 原图？") },
                                text = { Text("编辑后发送会变成静态图片，直接发送原图可保留动画。") },
                                confirmButton = {
                                    TextButton(onClick = {
                                        gifToConfirm = null
                                        pendingImages = listOf(PendingImage(uri, originalGif = true))
                                    }) { Text("发送原图") }
                                },
                                dismissButton = {
                                    TextButton(onClick = {
                                        gifToConfirm = null
                                        editImage(uri, "image/gif")
                                    }) { Text("继续编辑") }
                                }
                            )
                        }
                        val image = pendingImages.firstOrNull()
                        ChatScreen(
                            chatId = chatId,
                            chatType = chatType,
                            chatName = chatName,
                            chatAvatarUrl = chatAvatarUrl,
                            enableAnimations = enableAnimations,
                            userId = currentUserId,
                            onBackClick = { finish() },
                            onAvatarClick = { userId, userName, chatType, currentUserPermission -> 
                                if (chatType != 3) {
                                    UserDetailActivity.start(
                                        context = this@ChatActivity,
                                        userId = userId,
                                        userName = userName,
                                        groupId = if (this@ChatActivity.chatType == 2) this@ChatActivity.chatId else null
                                    )
                                }
                            },
                            onImagePickerClick = {
                                imagePickerLauncher.launch("image/*")
                            },
                            onCameraClick = {
                                val photoFile = java.io.File(cacheDir, "camera_${System.currentTimeMillis()}.jpg")
                                cameraImageUri = androidx.core.content.FileProvider.getUriForFile(
                                    this@ChatActivity,
                                    "${packageName}.fileprovider",
                                    photoFile
                                )
                                cameraImageUri?.let { uri ->
                                    cameraLauncher.launch(uri)
                                }
                            },
                            onFilePickerClick = {
                                filePickerLauncher.launch("*/*")
                            },
                            onVideoPickerClick = {
                                videoPickerLauncher.launch("video/*")
                            },
                            imageUriToSend = image?.uri,
                            originalGif = image?.originalGif == true,
                            fileUriToSend = fileUriToSend,
                            videoUriToSend = videoUriToSend,
                            onImageSent = {
                                pendingImages = pendingImages.drop(1)
                                if (pendingImages.isEmpty()) {
                                    cameraImageUri = null
                                }
                            },
                            onFileSent = {
                                fileUriToSend = null
                            },
                            onVideoSent = {
                                videoUriToSend = null
                            },
                            searchTargetMsgId = searchTargetMsgId,
                            searchTargetMsgSeq = searchTargetMsgSeq
                        )
                    }
                }
            }
        }
    }
    
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // 当Activity被复用时，更新参数
        updateChatParams(intent)
        // 更新当前Intent
        setIntent(intent)
    }
    
    private fun updateChatParams(intent: Intent) {
        val newChatId = intent.getStringExtra("chatId") ?: ""
        val newChatType = intent.getIntExtra("chatType", 1)
        val newChatName = intent.getStringExtra("chatName") ?: ""
        val newChatAvatarUrl = intent.getStringExtra("avatarUrl")
        
        // 读取搜索跳转参数
        val newSearchTargetMsgId = intent.getStringExtra("searchTargetMsgId")
        val newSearchTargetMsgSeq = intent.getLongExtra("searchTargetMsgSeq", -1L).let { 
            if (it == -1L) null else it 
        }
        
        
        if (chatId != newChatId || chatType != newChatType) gifToConfirm = null
        chatId = newChatId
        chatType = newChatType
        chatName = newChatName
        chatAvatarUrl = newChatAvatarUrl
        currentUserId = owner.currentUserId().orEmpty()
        searchTargetMsgId = newSearchTargetMsgId
        searchTargetMsgSeq = newSearchTargetMsgSeq
        launchedFromBubble = intent.getBooleanExtra("fromBubble", false)
    }
    
    companion object {
        /**
         * 启动ChatActivity并跳转到指定消息
         */
        fun startWithSearchTarget(
            context: android.content.Context,
            chatId: String,
            chatType: Int,
            chatName: String,
            targetMsgId: String,
            targetMsgSeq: Long? = null
        ) {
            val intent = Intent(context, ChatActivity::class.java).apply {
                putExtra("chatId", chatId)
                putExtra("chatType", chatType)
                putExtra("chatName", chatName)
                putExtra("searchTargetMsgId", targetMsgId)
                targetMsgSeq?.let { putExtra("searchTargetMsgSeq", it) }
                // 在搜索页面上方新建聊天页，返回时保留搜索条件、结果及滚动位置。
            }
            context.startActivity(intent)
        }
    }
}
