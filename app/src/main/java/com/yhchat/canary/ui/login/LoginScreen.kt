package com.yhchat.canary.ui.login

import android.graphics.BitmapFactory
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MarkEmailRead
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.drop
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import coil.compose.AsyncImage
import coil.request.ImageRequest
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.yhchat.canary.R
import com.yhchat.canary.data.sync.LoginSync
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 登录界面 - 原生质感、符合人体工学交互
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LoginScreen(
    onLoginSuccess: (String) -> Unit,
    viewModel: LoginViewModel = viewModel()
) {
    val focusManager = LocalFocusManager.current
    val clipboard = LocalClipboard.current
    val coroutineScope = rememberCoroutineScope()
    val uiState by viewModel.uiState.collectAsState()
    val captchaData by viewModel.captchaData.collectAsState()
    val slideCaptcha by viewModel.slideCaptcha.collectAsState()
    
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var mobile by remember { mutableStateOf("") }
    var imageCaptcha by remember { mutableStateOf("") }
    var smsCaptcha by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    val passwordFieldState = remember { TextFieldState() }
    val password = passwordFieldState.text.toString()
    val tokenFieldState = remember { TextFieldState() }
    val tokenInput = tokenFieldState.text.toString()
    LaunchedEffect(passwordFieldState, tokenFieldState) {
        snapshotFlow { passwordFieldState.text to tokenFieldState.text }
            .drop(1).collect { viewModel.clearError() }
    }
    var isRegistering by rememberSaveable { mutableStateOf(false) }
    var nickname by rememberSaveable { mutableStateOf("") }
    var inviteCode by rememberSaveable { mutableStateOf("") }
    var agreedToTerms by rememberSaveable { mutableStateOf(false) }

    // 短信倒计时
    var smsCountdown by remember { mutableIntStateOf(0) }
    LaunchedEffect(uiState.smsSuccess) {
        if (uiState.smsSuccess) {
            smsCountdown = 60
            while (smsCountdown > 0) {
                delay(1000)
                smsCountdown--
            }
        }
    }
    
    // 登录成功监听
    LaunchedEffect(uiState.loggedInUserId) {
        uiState.loggedInUserId?.let(onLoginSuccess)
    }
    
    // 自动获取图形验证码
    LaunchedEffect(Unit) {
        if (captchaData == null) viewModel.getCaptcha()
    }

    // 解析验证码图片 Bitmap
    val captchaBitmap = remember(captchaData?.b64s) {
        val base64Str = captchaData?.b64s?.substringAfter(",")
        if (!base64Str.isNullOrEmpty()) {
            runCatching {
                val bytes = android.util.Base64.decode(base64Str, android.util.Base64.DEFAULT)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
            }.getOrNull()
        } else {
            null
        }
    }

    val isFormValid = when (selectedTab) {
        0 -> mobile.isNotBlank() && smsCaptcha.isNotBlank() && (!isRegistering || agreedToTerms)
        1 -> email.isNotBlank() && password.isNotBlank()
        2 -> tokenInput.isNotBlank()
        else -> false
    }
    
    fun loginWithPassword() {
        viewModel.loginWithEmail(email.trim(), password.trim())
    }

    fun submitManualLogin() {
        if (selectedTab != 2 || tokenInput.isBlank() || uiState.isLoading) return
        val action = LoginSync.ManualSignIn(tokenInput)
        tokenFieldState.clearText()
        viewModel.loginManually(action)
    }
    val scrollState = rememberScrollState()
    
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 460.dp)
                .verticalScroll(scrollState)
                .padding(horizontal = 24.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(modifier = Modifier.height(24.dp))

            // 头部品牌与欢迎区
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.Start
            ) {
                AsyncImage(
                    model = ImageRequest.Builder(LocalContext.current)
                        .data(R.mipmap.ic_launcher)
                        .crossfade(true)
                        .build(),
                    contentDescription = "云湖",
                    modifier = Modifier
                        .size(56.dp)
                        .clip(RoundedCornerShape(14.dp)),
                    contentScale = ContentScale.Crop
                )

                Spacer(modifier = Modifier.height(16.dp))

                Text(
                    text = if (isRegistering) "创建云湖账号" else "欢迎登录",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground
                )

                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    text = if (isRegistering) "使用手机号验证并创建新账号" else "选择适合你的方式登录云湖账号",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(modifier = Modifier.height(28.dp))

            if (!isRegistering) {
            // 现代化胶囊分段选择器（手机号 / 邮箱 / Token）
            val loginTabs = listOf(
                Triple("短信登录", Icons.Default.Phone, 0),
                Triple("密码登录", Icons.Default.Lock, 1),
                Triple("Token", Icons.Default.Key, 2)
            )

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 2.dp)
            ) {
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(4.dp)
                ) {
                    val tabSpacing = 4.dp
                    val tabWidth = (maxWidth - tabSpacing * (loginTabs.size - 1)) / loginTabs.size
                    val indicatorOffset by animateDpAsState(
                        targetValue = (tabWidth + tabSpacing) * selectedTab,
                        animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
                        label = "loginTabIndicator"
                    )

                    Box(modifier = Modifier.fillMaxWidth()) {
                        // 选中的胶囊指示块：随 tab 切换平滑滑动过去（以前是原地淡入淡出）
                        Box(modifier = Modifier.matchParentSize()) {
                            Box(
                                modifier = Modifier
                                    .offset(x = indicatorOffset)
                                    .width(tabWidth)
                                    .fillMaxHeight()
                                    .shadow(elevation = 2.dp, shape = RoundedCornerShape(12.dp), clip = false)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.surface)
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(tabSpacing)
                        ) {
                            loginTabs.forEach { (label, icon, index) ->
                                val isSelected = selectedTab == index
                                val contentColor by animateColorAsState(
                                    targetValue = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    animationSpec = tween(durationMillis = 220),
                                    label = "loginTabColor"
                                )

                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable {
                                            selectedTab = index
                                            viewModel.clearError()
                                        }
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 10.dp, horizontal = 4.dp),
                                        horizontalArrangement = Arrangement.Center,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = icon,
                                            contentDescription = null,
                                            tint = contentColor,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = label,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                            color = contentColor,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            }

            Spacer(modifier = Modifier.height(20.dp))

            // 表单输入区 - 丝滑左右平滑过渡
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                AnimatedContent(
                    targetState = selectedTab,
                    transitionSpec = {
                        if (targetState > initialState) {
                            (slideInHorizontally(animationSpec = tween(260, easing = FastOutSlowInEasing)) { width -> width } +
                                    fadeIn(animationSpec = tween(220))) togetherWith
                                    (slideOutHorizontally(animationSpec = tween(200, easing = FastOutSlowInEasing)) { width -> -width } +
                                            fadeOut(animationSpec = tween(180)))
                        } else {
                            (slideInHorizontally(animationSpec = tween(260, easing = FastOutSlowInEasing)) { width -> -width } +
                                    fadeIn(animationSpec = tween(220))) togetherWith
                                    (slideOutHorizontally(animationSpec = tween(200, easing = FastOutSlowInEasing)) { width -> width } +
                                            fadeOut(animationSpec = tween(180)))
                        }
                    },
                    label = "LoginFormTransition"
                ) { targetTab ->
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        when (targetTab) {
                            0 -> {
                                // 手机号输入
                                OutlinedTextField(
                                    value = mobile,
                                    onValueChange = { 
                                        mobile = it
                                        viewModel.clearError()
                                    },
                                    label = { Text("手机号") },
                                    placeholder = { Text("请输入手机号码") },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Default.Phone,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    },
                                    trailingIcon = {
                                        if (mobile.isNotEmpty()) {
                                            IconButton(onClick = { mobile = "" }) {
                                                Icon(imageVector = Icons.Default.Clear, contentDescription = "清除")
                                            }
                                        }
                                    },
                                    keyboardOptions = KeyboardOptions(
                                        keyboardType = KeyboardType.Phone,
                                        imeAction = ImeAction.Next
                                    ),
                                    keyboardActions = KeyboardActions(
                                        onNext = { focusManager.moveFocus(FocusDirection.Down) }
                                    ),
                                    modifier = Modifier.fillMaxWidth(),
                                    singleLine = true
                                )

                                // 图形验证码 - 人体工学并列设计（输入框与图片相邻并支持直接点击刷新）
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    OutlinedTextField(
                                        value = imageCaptcha,
                                        onValueChange = { 
                                            imageCaptcha = it
                                            viewModel.clearError()
                                        },
                                        label = { Text("图形验证码") },
                                        placeholder = { Text("请输入图形码") },
                                        keyboardOptions = KeyboardOptions(
                                            keyboardType = KeyboardType.Text,
                                            imeAction = ImeAction.Next
                                        ),
                                        keyboardActions = KeyboardActions(
                                            onNext = { focusManager.moveFocus(FocusDirection.Down) }
                                        ),
                                        modifier = Modifier.weight(1f),
                                        singleLine = true
                                    )

                                    // 图形码预览区。
                                    // 点击 = 换一张（原有逻辑），长按 = 改用滑块验证码。
                                    // 用 combinedClickable 而不是外面再套一层长按手势：
                                    // 同一块区域两个手势必须由同一个手势识别器仲裁，
                                    // 分成两层的话长按会先被内层 clickable 吃掉。
                                    Surface(
                                        modifier = Modifier
                                            .height(56.dp)
                                            .width(112.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .border(
                                                width = 1.dp,
                                                color = MaterialTheme.colorScheme.outlineVariant,
                                                shape = RoundedCornerShape(8.dp)
                                            )
                                            .combinedClickable(
                                                enabled = !uiState.isLoading,
                                                onClick = { viewModel.getCaptcha() },
                                                onLongClick = { viewModel.loadSlideCaptcha() }
                                            ),
                                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                                    ) {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier.fillMaxSize()
                                        ) {
                                            if (captchaBitmap != null) {
                                                Image(
                                                    bitmap = captchaBitmap,
                                                    contentDescription = "验证码，点击刷新，长按使用滑块验证",
                                                    modifier = Modifier.fillMaxSize(),
                                                    contentScale = ContentScale.Fit
                                                )
                                            } else {
                                                Row(
                                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.Refresh,
                                                        contentDescription = "刷新",
                                                        modifier = Modifier.size(16.dp),
                                                        tint = MaterialTheme.colorScheme.primary
                                                    )
                                                    Text(
                                                        text = "点击加载",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.primary
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                // 短信验证码
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    OutlinedTextField(
                                        value = smsCaptcha,
                                        onValueChange = { 
                                            smsCaptcha = it
                                            viewModel.clearError()
                                        },
                                        label = { Text("短信验证码") },
                                        placeholder = { Text("请输入6位验证码") },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Default.MarkEmailRead,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        },
                                        keyboardOptions = KeyboardOptions(
                                            keyboardType = KeyboardType.Number,
                                            imeAction = ImeAction.Done
                                        ),
                                        keyboardActions = KeyboardActions(
                                            onDone = {
                                                if (isFormValid) {
                                                    focusManager.clearFocus()
                                                    if (isRegistering) {
                                                        viewModel.registerWithCaptcha(
                                                            mobile.trim(), smsCaptcha.trim(), nickname, inviteCode
                                                        )
                                                    } else {
                                                        viewModel.loginWithCaptcha(mobile.trim(), smsCaptcha.trim())
                                                    }
                                                }
                                            }
                                        ),
                                        modifier = Modifier.weight(1f),
                                        singleLine = true
                                    )

                                    // 发送验证码按钮
                                    Button(
                                        onClick = { 
                                            focusManager.clearFocus()
                                            viewModel.getSmsCaptcha(mobile.trim(), imageCaptcha.trim())
                                        },
                                        enabled = !uiState.isLoading && smsCountdown == 0 && mobile.isNotBlank() && imageCaptcha.isNotBlank(),
                                        modifier = Modifier
                                            .height(60.dp)
                                            .widthIn(min = 108.dp)
                                    ) {
                                        Text(
                                            text = if (smsCountdown > 0) "${smsCountdown}s" else "获取验证码",
                                            style = MaterialTheme.typography.labelLarge
                                        )
                                    }
                                }

                                if (isRegistering) {
                                    OutlinedTextField(
                                        value = nickname,
                                        onValueChange = { nickname = it; viewModel.clearError() },
                                        label = { Text("昵称（可选）") },
                                        placeholder = { Text("请输入昵称") },
                                        modifier = Modifier.fillMaxWidth(),
                                        singleLine = true
                                    )
                                    OutlinedTextField(
                                        value = inviteCode,
                                        onValueChange = { inviteCode = it; viewModel.clearError() },
                                        label = { Text("邀请码（可选）") },
                                        placeholder = { Text("如有邀请码，请填写") },
                                        modifier = Modifier.fillMaxWidth(),
                                        singleLine = true
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Checkbox(
                                            checked = agreedToTerms,
                                            onCheckedChange = { agreedToTerms = it }
                                        )
                                        Text(
                                            text = "我已阅读并同意用户服务协议与隐私保护指引",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }

                                // 短信成功发送提示
                                if (uiState.smsSuccess && smsCountdown > 0) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier.padding(horizontal = 4.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.CheckCircle,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = "短信验证码已发送至手机，请注意查收",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }

                            1 -> {
                                PasswordLoginFields(
                                    account = email, passwordFieldState = passwordFieldState,
                                    onAccountChange = { email = it; viewModel.clearError() },
                                    canSubmit = targetTab == selectedTab && isFormValid && !uiState.isLoading,
                                    onSubmit = ::loginWithPassword
                                )
                            }

                            2 -> {
                                // Token 输入
                                OutlinedSecureTextField(
                                    state = tokenFieldState,
                                    label = { Text("账号 Token") },
                                    placeholder = { Text("粘贴已有的用户 Token 凭证...") },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Default.Key,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    },
                                    trailingIcon = {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            if (tokenInput.isEmpty()) {
                                                IconButton(onClick = {
                                                    coroutineScope.launch {
                                                        val clip = clipboard.getClipEntry()?.clipData?.getItemAt(0)?.text?.toString()
                                                        if (!clip.isNullOrBlank()) {
                                                            tokenFieldState.setTextAndPlaceCursorAtEnd(clip.trim())
                                                        }
                                                    }
                                                }) {
                                                    Icon(
                                                        imageVector = Icons.Default.ContentPaste,
                                                        contentDescription = "粘贴"
                                                    )
                                                }
                                            } else {
                                                IconButton(onClick = { tokenFieldState.clearText() }) {
                                                    Icon(imageVector = Icons.Default.Clear, contentDescription = "清除")
                                                }
                                            }
                                        }
                                    },
                                    textObfuscationMode = TextObfuscationMode.Hidden,
                                    keyboardOptions = KeyboardOptions(
                                        keyboardType = KeyboardType.Password,
                                        imeAction = ImeAction.Done
                                    ),
                                    onKeyboardAction = {
                                        if (isFormValid) {
                                            focusManager.clearFocus()
                                            submitManualLogin()
                                        } else {
                                            it()
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                )

                                Text(
                                    text = "可通过粘贴旧设备或授权提取的 Token 快速登入账号",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 4.dp)
                                )
                            }
                        }
                    }
                }

                // 错误提示条
                AnimatedVisibility(
                    visible = !uiState.error.isNullOrBlank(),
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically()
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.8f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Error,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = uiState.error.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // 登录提交按钮
                Button(
                    onClick = {
                        focusManager.clearFocus()
                        when (selectedTab) {
                            0 -> if (isRegistering) {
                                viewModel.registerWithCaptcha(mobile.trim(), smsCaptcha.trim(), nickname, inviteCode)
                            } else {
                                viewModel.loginWithCaptcha(mobile.trim(), smsCaptcha.trim())
                            }
                            1 -> loginWithPassword()
                            2 -> submitManualLogin()
                        }
                    },
                    enabled = !uiState.isLoading && isFormValid,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    if (uiState.isLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.5.dp
                        )
                    } else {
                        Text(
                            text = if (isRegistering) "注 册" else "登 录",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                Text(
                    text = if (isRegistering) "已有账号？返回登录" else "还没有账号？立即注册",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            isRegistering = !isRegistering
                            if (isRegistering) selectedTab = 0
                            viewModel.clearError()
                        }
                        .padding(vertical = 12.dp),
                    textAlign = TextAlign.Center
                )
            }

            Spacer(modifier = Modifier.weight(1f, fill = false))
            Spacer(modifier = Modifier.height(36.dp))

            // 底部条款提示
            Text(
                text = "登录即代表同意 用户服务协议 与 隐私保护指引",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(16.dp))
        }

        // 滑块验证码弹窗：长按图形验证码后出现。
        // 挂在 Box 这一层而不是 Column 里面 —— Column 是可滚动的，
        // Dialog 虽然是独立窗口不受裁剪影响，但状态宿主放外层语义更清楚。
        slideCaptcha?.let { slide ->
            SlideCaptchaDialog(
                data = slide,
                onDismiss = { viewModel.clearSlideCaptcha() },
                onConfirm = { x ->
                    viewModel.getSmsCaptchaBySlide(mobile.trim(), x)
                }
            )
        }
    }
}

@Composable
private fun PasswordLoginFields(
    account: String,
    passwordFieldState: TextFieldState,
    onAccountChange: (String) -> Unit,
    canSubmit: Boolean,
    onSubmit: () -> Unit
) {
    val focusManager = LocalFocusManager.current
    var passwordVisible by remember { mutableStateOf(false) }
    // 账号输入
    OutlinedTextField(
        value = account,
        onValueChange = {
            onAccountChange(it)
        },
        label = { Text("邮箱地址") },
        placeholder = { Text("请输入你的邮箱") },
        leadingIcon = {
            Icon(
                imageVector = Icons.Default.Email,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        trailingIcon = {
            if (account.isNotEmpty()) {
                IconButton(onClick = { onAccountChange("") }) {
                    Icon(imageVector = Icons.Default.Clear, contentDescription = "清除")
                }
            }
        },
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Email,
            imeAction = ImeAction.Next
        ),
        keyboardActions = KeyboardActions(
            onNext = { focusManager.moveFocus(FocusDirection.Down) }
        ),
        modifier = Modifier.fillMaxWidth(),
        singleLine = true
    )

    // 密码输入
    OutlinedSecureTextField(
        state = passwordFieldState,
        label = { Text("登录密码") },
        placeholder = { Text("请输入密码") },
        leadingIcon = {
            Icon(
                imageVector = Icons.Default.Lock,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        textObfuscationMode = if (passwordVisible) TextObfuscationMode.Visible else TextObfuscationMode.Hidden,
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Password,
            imeAction = ImeAction.Done
        ),
        onKeyboardAction = {
            if (canSubmit) {
                focusManager.clearFocus()
                onSubmit()
            } else {
                it()
            }
        },
        trailingIcon = {
            IconButton(onClick = { passwordVisible = !passwordVisible }) {
                Icon(
                    imageVector = if (passwordVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                    contentDescription = if (passwordVisible) "隐藏密码" else "显示密码"
                )
            }
        },
        modifier = Modifier.fillMaxWidth()
    )
}
