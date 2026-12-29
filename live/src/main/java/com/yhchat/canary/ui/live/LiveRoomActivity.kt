package com.yhchat.canary.ui.live

import android.Manifest
import android.annotation.SuppressLint
import android.app.PictureInPictureParams
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.util.Base64
import android.util.Rational
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.core.content.ContextCompat
import androidx.media3.common.util.UnstableApi
import com.google.gson.Gson
import com.google.gson.JsonParser
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

@OptIn(UnstableApi::class)
class LiveRoomActivity : ComponentActivity() {

    companion object {
        private const val EXTRA_ROOM_ID = "live_room_id"
        private const val EXTRA_CHAT_ID = "live_chat_id"
        private const val EXTRA_ROOM_TITLE = "live_room_title"
        private const val EXTRA_JOIN_TOKEN = "live_join_token"
        private const val EXTRA_ROOM_INFO = "live_room_info_json"
        private const val EXTRA_ROOM_AVATAR_URL = "live_room_avatar_url"
        private const val EXTRA_HOST_NICKNAME = "live_host_nickname"
        private const val EXTRA_USER_TOKEN = "live_user_token"
        private const val EXTRA_CURRENT_USER_ID = "live_current_user_id"
        private const val EXTRA_AUTO_MIC = "live_auto_mic"

        private const val ASSET_HOST = "appassets.androidplatform.net"
        private const val LIVE_PAGE_URL = "https://$ASSET_HOST/assets/live/room.html"
        private const val LIVEKIT_SCRIPT_PATH = "/assets/live/livekit-client.umd.js"
        private const val ROOM_PAGE_ASSET = "live/room.html"
        private const val LIVEKIT_SCRIPT_ASSET = "live/livekit-client.umd.js"
        private const val USER_HOMEPAGE_URL = "https://chat-web-go.jwzhd.com/v1/user/homepage"
        private const val IMAGE_REFERER = "https://myapp.jwznb.com"
        private const val IMAGE_USER_AGENT =
            "Mozilla/5.0 (Linux; Android 10; Mobile) AppleWebKit/537.36"
        private const val PROFILE_CACHE_MILLIS = 30 * 60 * 1000L
        private const val MAX_AVATAR_REDIRECTS = 3
        private const val STREAM_INFO_URL = "https://chat-go.jwzhd.com/v1/live/stream-info"
    }

    private val roomConfig by lazy {
        LiveRoomSessionConfig(
            roomId = intent.getStringExtra(EXTRA_ROOM_ID).orEmpty(),
            chatId = intent.getStringExtra(EXTRA_CHAT_ID).orEmpty(),
            roomTitle = intent.getStringExtra(EXTRA_ROOM_TITLE).orEmpty(),
            joinToken = intent.getStringExtra(EXTRA_JOIN_TOKEN).orEmpty(),
            roomInfoJson = intent.getStringExtra(EXTRA_ROOM_INFO).orEmpty(),
            roomAvatarUrl = intent.getStringExtra(EXTRA_ROOM_AVATAR_URL).orEmpty(),
            hostNickname = intent.getStringExtra(EXTRA_HOST_NICKNAME).orEmpty(),
            userToken = intent.getStringExtra(EXTRA_USER_TOKEN).orEmpty(),
            currentUserId = intent.getStringExtra(EXTRA_CURRENT_USER_ID).orEmpty(),
            autoMic = intent.getBooleanExtra(EXTRA_AUTO_MIC, false)
        )
    }

    private val viewModel: LiveRoomViewModel by viewModels {
        LiveRoomViewModel.Factory(application, roomConfig)
    }

    private var roomWebView: WebView? = null
    private var pendingWebPermission: PermissionRequest? = null
    private var pendingScreenShareOptions: ScreenCaptureOptions? = null
    private var configSent = false
    private var leaving = false
    private var destroyed = false
    private var pipMode by mutableStateOf(false)
    private var miniFloatingOpen by mutableStateOf(false)
    private var nativeImmersive by mutableStateOf(false)
    private var nativeRoomState by mutableStateOf(LiveNativeRoomState())
    private var nativeSettingsOpen by mutableStateOf(false)
    private var audioDiagnosticsOpen by mutableStateOf(false)
    private var audioDiagnostics by mutableStateOf<List<LiveAudioDiagnostic>>(emptyList())
    private var nativeQualityState by mutableStateOf(LiveQualityPanelState())
    private var media3Player by mutableStateOf<LiveFrameMedia3Player?>(null)
    private var media3Title by mutableStateOf("")
    private var media3Status by mutableStateOf("")
    private var streamInfoUi by mutableStateOf<LiveStreamInfoUiState?>(null)
    private var streamInfoRequestSeq = 0

    private data class CachedProfile(
        val name: String,
        val avatarUrl: String,
        val fetchedAt: Long
    )

    private val profileCache = ConcurrentHashMap<String, CachedProfile>()
    private val loadingProfiles = ConcurrentHashMap.newKeySet<String>()
    private val profileExecutor = Executors.newFixedThreadPool(4)
    private val streamInfoExecutor = Executors.newSingleThreadExecutor()
    private val profileClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .callTimeout(12, TimeUnit.SECONDS)
        .build()
    private val imageClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    private val recordingStore by lazy {
        LiveRecordingStore(applicationContext) { payload ->
            runOnUiThread {
                if (!destroyed && !leaving) {
                    val quoted = Gson().toJson(payload)
                    roomWebView?.evaluateJavascript(
                        "if (window.liveRecordingEvent) window.liveRecordingEvent($quoted);",
                        null
                    )
                    // Recording start/stop/save prompts use a native Toast instead of the
                    // web overlay: it stays visible even if the WebView is backgrounded or
                    // the toast div is covered, and matches the rest of the app's native UI.
                    runCatching {
                        val obj = org.json.JSONObject(payload)
                        val state = obj.optString("state")
                        val message = obj.optString("message")
                        if (message.isNotBlank() && (state == "saved" || state == "error")) {
                            android.widget.Toast.makeText(this, message, android.widget.Toast.LENGTH_LONG).show()
                        }
                    }
                }
            }
        }
    }


    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        grantPendingWebPermission()
        continuePendingScreenShare()
    }

    private val screenCaptureLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val options = pendingScreenShareOptions
        pendingScreenShareOptions = null
        if (options == null) {
            logAudioDiagnostic("屏幕授权", "收到系统授权结果，但没有待处理的共享请求（可能因 Activity 重建而丢失）")
            return@registerForActivityResult
        }
        if (result.resultCode != RESULT_OK || result.data == null) {
            logAudioDiagnostic("屏幕授权", "用户取消或拒绝了屏幕共享授权（resultCode=${result.resultCode}）")
            LiveScreenCaptureBus.emit("error", "已取消屏幕共享授权")
            return@registerForActivityResult
        }
        logAudioDiagnostic("屏幕授权", "系统授权通过，准备启动采集服务，audioMode=${options.audioMode}")
        if (options.audioMode != "none" && !hasRuntimePermission(Manifest.permission.RECORD_AUDIO)) {
            logAudioDiagnostic("录音权限", "授权通过后发现仍无录音权限，取消启动")
            LiveScreenCaptureBus.emit("error", "没有录音权限，无法携带共享音频")
            return@registerForActivityResult
        }
        LiveScreenCaptureBus.resetPipes()
        runCatching {
            LiveScreenCaptureService.start(this, result.resultCode, result.data!!, options)
        }.onSuccess {
            logAudioDiagnostic("采集服务", "已请求启动采集服务")
        }.onFailure {
            LiveScreenCaptureBus.closePipes()
            logAudioDiagnostic("采集服务", "启动失败：${it.message ?: it.javaClass.simpleName}")
            LiveScreenCaptureBus.emit(
                "error",
                "无法启动屏幕共享服务：${it.message ?: it.javaClass.simpleName}"
            )
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        LiveScreenCaptureBus.listener = { payload ->
            runOnUiThread {
                if (!destroyed && !leaving) {
                    val quoted = Gson().toJson(payload)
                    roomWebView?.evaluateJavascript(
                        "if (window.liveScreenShareEvent) window.liveScreenShareEvent($quoted);",
                        null
                    )
                }
            }
        }
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )

        setContent {
            val systemDark = isSystemInDarkTheme()
            val appContext = androidx.compose.ui.platform.LocalContext.current
            val host = appContext.applicationContext as? LiveThemeHost
            val colors = if (host != null) {
                host.appColorScheme()
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (systemDark) androidx.compose.material3.dynamicDarkColorScheme(appContext)
                else androidx.compose.material3.dynamicLightColorScheme(appContext)
            } else if (systemDark) {
                darkColorScheme()
            } else {
                lightColorScheme()
            }
            MaterialExpressiveTheme(
                colorScheme = colors,
                motionScheme = MotionScheme.expressive()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background)
                ) {
                    AndroidView(
                        modifier = if (miniFloatingOpen) Modifier.size(1.dp) else Modifier.fillMaxSize(),
                        factory = { createRoomWebView() }
                    )
                    if (!nativeImmersive && !miniFloatingOpen) {
                        LiveNativeRoomControls(
                            title = roomConfig.roomTitle,
                            state = nativeRoomState,
                            pipMode = pipMode,
                            onAction = ::sendNativeRoomAction,
                            onSettings = {
                            // The native panel only shows whatever was last pushed from the
                            // WebView; that can be stale (e.g. after an automatic restart the
                            // JS side triggered on its own). Pull a fresh snapshot before
                            // showing the sheet so the displayed audio mode matches what is
                            // actually running.
                                roomWebView?.evaluateJavascript(
                                    "(function(){try{var s=window.liveGetQualityState&&window.liveGetQualityState();" +
                                        "if(s&&window.AndroidLive&&window.AndroidLive.onQualityStateChanged)" +
                                        "window.AndroidLive.onQualityStateChanged(s);}catch(e){}})();",
                                    null
                                )
                                nativeSettingsOpen = true
                            },
                            onAudioDetails = { audioDiagnosticsOpen = true },
                            onMinimize = { miniFloatingOpen = true },
                            onLeave = { requestLeave() },
                            onTopBarHeightChanged = { heightDp ->
                                roomWebView?.evaluateJavascript(
                                    "if (window.liveSetInsets) window.liveSetInsets(${heightDp.value}, null);",
                                    null
                                )
                            },
                            onBottomBarHeightChanged = { heightDp ->
                                roomWebView?.evaluateJavascript(
                                    "if (window.liveSetInsets) window.liveSetInsets(null, ${heightDp.value});",
                                    null
                                )
                            }
                        )
                    }
                    if (miniFloatingOpen) {
                        LiveFloatingMiniWindow(
                            title = roomConfig.roomTitle,
                            avatarUrl = roomConfig.roomAvatarUrl,
                            state = nativeRoomState,
                            onAction = ::sendNativeRoomAction,
                            onMaximize = { miniFloatingOpen = false },
                            onLeave = { requestLeave() }
                        )
                    }
                }

                if (nativeSettingsOpen && !pipMode && !miniFloatingOpen) {
                    LiveRoomSettingsSheet(
                        state = nativeQualityState,
                        onDismiss = { nativeSettingsOpen = false },
                        onApplyCamera = { camera ->
                            nativeQualityState = nativeQualityState.copy(camera = camera)
                            // Camera-only change: never re-send the screen/audio profile here.
                            // It used to always ship nativeQualityState.screen too, which could
                            // be stale and would silently overwrite the live screen-audio
                            // profile the next time screen sharing restarts.
                            sendNativeQualitySettings(includeScreen = false)
                        },
                        onApplyScreen = { screen ->
                            val restart = nativeQualityState.screenSharing
                            logAudioDiagnostic("设置面板-应用",
                                "收到 onApplyScreen，screen.audioMode=" + screen.audioMode + "，restart=" + restart)
                            nativeQualityState = nativeQualityState.copy(screen = screen)
                            sendNativeQualitySettings(
                                action = if (restart) "restart-screen" else null,
                                includeCamera = false
                            )
                        },
                        onStartScreen = { screen ->
                            logAudioDiagnostic("设置面板-开始",
                                "收到 onStartScreen，screen.audioMode=" + screen.audioMode)
                            nativeQualityState = nativeQualityState.copy(screen = screen)
                            sendNativeQualitySettings("start-screen", includeCamera = false)
                        },
                        onStopScreen = {
                            sendNativeQualitySettings(
                                "stop-screen",
                                includeCamera = false,
                                includeScreen = false
                            )
                        },
                        onOpenMedia3 = { openMedia3Player() },
                        onOpenStreamInfo = { requestStreamInfo() },
                        onApplyPush = { push ->
                            nativeQualityState = nativeQualityState.copy(push = push)
                            if (nativeQualityState.pushActive) {
                                startPushStream(push)
                            } else {
                                sendNativeQualitySettings(
                                    includeCamera = false,
                                    includeScreen = false,
                                    includePush = true
                                )
                            }
                        },
                        onStartPush = { push ->
                            nativeQualityState = nativeQualityState.copy(push = push)
                            startPushStream(push)
                        },
                        onStopPush = { stopPushStream() },
                        onMinimize = {
                            nativeSettingsOpen = false
                            miniFloatingOpen = true
                        }
                    )
                }
                if (audioDiagnosticsOpen && !pipMode && !miniFloatingOpen) {
                    LiveAudioDiagnosticsSheet(
                        entries = audioDiagnostics,
                        onDismiss = { audioDiagnosticsOpen = false }
                    )
                }
                media3Player?.let { player ->
                    LiveMedia3PlayerOverlay(
                        player = player,
                        title = media3Title,
                        status = media3Status,
                        onClose = { closeMedia3Player() }
                    )
                }
                streamInfoUi?.let { state ->
                    LiveStreamInfoDialog(
                        state = state,
                        onRetry = { requestStreamInfo() },
                        onDismiss = { dismissStreamInfo() }
                    )
                }
                BackHandler {
                    when {
                        streamInfoUi != null -> dismissStreamInfo()
                        media3Player != null -> closeMedia3Player()
                        audioDiagnosticsOpen -> audioDiagnosticsOpen = false
                        nativeSettingsOpen -> nativeSettingsOpen = false
                        miniFloatingOpen -> miniFloatingOpen = false
                        else -> requestLeave()
                    }
                }
            }
        }
    }

    private fun sendNativeQualitySettings(
        action: String? = null,
        includeCamera: Boolean = true,
        includeScreen: Boolean = true,
        includePush: Boolean = false
    ) {
        val webView = roomWebView ?: return
        val payload = mutableMapOf<String, Any?>()
        if (includeCamera) payload["camera"] = nativeQualityState.camera
        if (includeScreen) payload["screen"] = nativeQualityState.screen
        if (includePush) payload["push"] = nativeQualityState.push
        if (action != null) payload["action"] = action
        logAudioDiagnostic("设置面板-下发",
            "sendNativeQualitySettings action=" + action + " includeScreen=" + includeScreen +
                " screen.audioMode=" + nativeQualityState.screen.audioMode)
        val script = "if (window.liveApplySettings) window.liveApplySettings(${Gson().toJson(payload)});"
        webView.evaluateJavascript(script, null)
    }

    private fun startPushStream(profile: LivePushQualityProfile) {
        if (destroyed || leaving) return
        if (profile.source == "screen" && !nativeQualityState.screenSharing) {
            android.widget.Toast.makeText(
                this, "请先开始屏幕共享，再选择屏幕来源推流", android.widget.Toast.LENGTH_LONG
            ).show()
            return
        }
        val token = roomConfig.userToken.trim()
        val roomId = roomConfig.roomId.trim()
        if (token.isEmpty() || roomId.isEmpty()) {
            android.widget.Toast.makeText(
                this, "当前房间缺少登录凭据或房间号，请重新进入房间后再试", android.widget.Toast.LENGTH_LONG
            ).show()
            return
        }
        logAudioDiagnostic("推流", "正在获取最新推流码用于应用内推流，source=" + profile.source)
        streamInfoExecutor.execute {
            val result = runCatching { fetchStreamInfo(token, roomId) }
            runOnUiThread {
                if (destroyed || leaving) return@runOnUiThread
                result.fold(
                    onSuccess = { info ->
                        val payload = mapOf(
                            "url" to info.second,
                            "streamKey" to info.first,
                            "profile" to profile
                        )
                        val script = "if (window.liveStartPushStream) window.liveStartPushStream(${Gson().toJson(payload)});"
                        roomWebView?.evaluateJavascript(script, null)
                    },
                    onFailure = { error ->
                        val message = error.message?.takeIf { it.isNotBlank() } ?: "获取推流码失败"
                        logAudioDiagnostic("推流", "获取推流码失败：$message")
                        android.widget.Toast.makeText(this@LiveRoomActivity, message, android.widget.Toast.LENGTH_LONG).show()
                    }
                )
            }
        }
    }

    private fun stopPushStream() {
        if (destroyed) return
        roomWebView?.evaluateJavascript(
            "if (window.liveStopPushStream) window.liveStopPushStream();",
            null
        )
    }

    private fun sendNativeRoomAction(action: String) {
        if (destroyed || leaving) return
        val encoded = Gson().toJson(action)
        roomWebView?.evaluateJavascript(
            "if (window.liveNativeAction) window.liveNativeAction($encoded);",
            null
        )
    }

    private fun openMedia3Player() {
        if (media3Player != null || leaving || destroyed || isInPictureInPictureMode) return
        nativeSettingsOpen = false
        media3Title = "直播画面"
        media3Status = "正在接收直播画面…"
        media3Player = LiveFrameMedia3Player()
        roomWebView?.evaluateJavascript(
            "if (window.liveStartMedia3Display) window.liveStartMedia3Display();",
            null
        )
    }

    private fun closeMedia3Player() {
        if (media3Player == null) return
        media3Player = null
        media3Status = ""
        if (!destroyed) {
            roomWebView?.evaluateJavascript(
                "if (window.liveStopMedia3Display) window.liveStopMedia3Display();",
                null
            )
        }
    }

    private fun requestStreamInfo() {
        if (destroyed || leaving) return
        if (streamInfoUi?.loading == true) return
        val token = roomConfig.userToken.trim()
        val roomId = roomConfig.roomId.trim()
        if (token.isEmpty() || roomId.isEmpty()) {
            streamInfoUi = LiveStreamInfoUiState(
                error = "当前房间缺少登录凭据或房间号，请重新进入房间后再试"
            )
            return
        }
        val requestId = ++streamInfoRequestSeq
        streamInfoUi = LiveStreamInfoUiState(loading = true)
        streamInfoExecutor.execute {
            val result = runCatching { fetchStreamInfo(token, roomId) }
            runOnUiThread {
                if (destroyed || leaving || requestId != streamInfoRequestSeq ||
                    streamInfoUi == null
                ) return@runOnUiThread
                streamInfoUi = result.fold(
                    onSuccess = { info ->
                        LiveStreamInfoUiState(
                            streamKey = info.first,
                            url = info.second
                        )
                    },
                    onFailure = { error ->
                        LiveStreamInfoUiState(
                            error = error.message?.takeIf { it.isNotBlank() }
                                ?: "获取推流码失败"
                        )
                    }
                )
            }
        }
    }

    private fun dismissStreamInfo() {
        streamInfoRequestSeq += 1
        streamInfoUi = null
    }

    private fun fetchStreamInfo(token: String, roomId: String): Pair<String, String> {
        val payload = Gson().toJson(mapOf("roomId" to roomId))
        val request = Request.Builder()
            .url(STREAM_INFO_URL)
            .header("token", token)
            .header("Accept", "application/json")
            .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()
        profileClient.newCall(request).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            val root = runCatching { JsonParser.parseString(raw).asJsonObject }.getOrNull()
            val message = root?.get("msg")
                ?.takeIf { it.isJsonPrimitive }
                ?.asString
                ?.trim()
                .orEmpty()
            if (!response.isSuccessful) {
                throw IOException(
                    "获取推流码失败：HTTP ${response.code}" +
                        if (message.isNotEmpty()) "，$message" else ""
                )
            }
            if (root == null) throw IOException("获取推流码失败：服务器返回无效数据")
            val code = runCatching { root.get("code")?.asInt }.getOrNull()
            if (code != 1) {
                throw IOException(message.ifBlank { "获取推流码失败（code=${code ?: "未知"}）" })
            }
            val data = root.get("data")
                ?.takeIf { it.isJsonObject }
                ?.asJsonObject
                ?: throw IOException("获取推流码失败：服务器未返回推流信息")
            val streamKey = data.get("streamKey")
                ?.takeIf { it.isJsonPrimitive }
                ?.asString
                ?.trim()
                .orEmpty()
            val url = data.get("url")
                ?.takeIf { it.isJsonPrimitive }
                ?.asString
                ?.trim()
                .orEmpty()
            if (streamKey.isEmpty() || url.isEmpty()) {
                throw IOException("获取推流码失败：服务器未返回推流码或推流地址")
            }
            return streamKey to url
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createRoomWebView(): WebView {
        val webView = WebView(this)
        webView.layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        roomWebView = webView
        webView.setBackgroundColor(android.graphics.Color.rgb(7, 11, 20))
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = false
            allowFileAccess = false
            allowContentAccess = false
            javaScriptCanOpenWindowsAutomatically = false
            setSupportMultipleWindows(false)
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        }
        webView.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(
                view: WebView?,
                request: WebResourceRequest?
            ): WebResourceResponse? {
                val resourceRequest = request ?: return null
                val url = resourceRequest.url
                val host = url.host ?: return null
                if (resourceRequest.method == "GET" && url.scheme == "https" && host == ASSET_HOST) {
                    when (url.path) {
                        "/assets/live/screen-video" -> return streamResponse(
                            "video/avc",
                            LiveScreenCaptureBus.claimVideo()
                        )
                        "/assets/live/screen-audio" -> return streamResponse(
                            "application/octet-stream",
                            LiveScreenCaptureBus.claimAudio()
                        )
                    }
                }
                if (resourceRequest.method == "GET" && isTrustedImageHost(host)) {
                    return interceptImage(resourceRequest)
                }
                if (url.scheme != "https" || url.host != ASSET_HOST) return null
                return when (url.path) {
                    "/assets/live/room.html" -> assetResponse("text/html", ROOM_PAGE_ASSET)
                    LIVEKIT_SCRIPT_PATH -> assetResponse("application/javascript", LIVEKIT_SCRIPT_ASSET)
                    else -> null
                }
            }

            override fun shouldOverrideUrlLoading(
                view: WebView?,
                request: WebResourceRequest?
            ): Boolean {
                val url = request?.url ?: return true
                return !(url.scheme == "https" && url.host == ASSET_HOST &&
                    url.path?.startsWith("/assets/live/") == true)
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                super.onPageStarted(view, url, favicon)
                if (url == LIVE_PAGE_URL) {
                    configSent = false
                }
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                if (url == LIVE_PAGE_URL) {
                    sendRoomConfig()
                }
            }
        }
        webView.webChromeClient = object : WebChromeClient() {
            override fun onPermissionRequest(request: PermissionRequest?) {
                val permissionRequest = request ?: return
                runOnUiThread {
                    handleWebPermissionRequest(permissionRequest)
                }
            }
        }
        webView.addJavascriptInterface(LiveJsBridge(), "AndroidLive")
        webView.loadUrl(LIVE_PAGE_URL)
        return webView
    }

    private fun assetResponse(mimeType: String, assetPath: String): WebResourceResponse? {
        return runCatching {
            WebResourceResponse(mimeType, "utf-8", assets.open(assetPath))
        }.getOrNull()
    }

    private fun streamResponse(mimeType: String, stream: java.io.InputStream?): WebResourceResponse {
        if (stream == null) {
            return WebResourceResponse(
                "text/plain",
                "utf-8",
                404,
                "No active capture stream",
                mapOf("Cache-Control" to "no-store"),
                java.io.ByteArrayInputStream(ByteArray(0))
            )
        }
        return WebResourceResponse(
            mimeType,
            null,
            200,
            "OK",
            mapOf("Cache-Control" to "no-store", "Connection" to "keep-alive"),
            stream
        )
    }

    private fun isTrustedImageHost(host: String): Boolean {
        return host.equals("jwznb.com", ignoreCase = true) ||
            host.endsWith(".jwznb.com", ignoreCase = true)
    }

    /**
     * The chat image host requires the desktop web Referer. Loading the image through
     * the WebView interceptor keeps the room page on its local origin and also covers
     * avatars fetched from the user profile endpoint.
     */
    private fun interceptImage(original: WebResourceRequest): WebResourceResponse? {
        var url = original.url.toString().toHttpUrlOrNull() ?: return null
        return runCatching {
            var redirects = 0
            while (redirects <= MAX_AVATAR_REDIRECTS) {
                if (url.scheme != "https" || !isTrustedImageHost(url.host)) return null
                val builder = Request.Builder()
                    .url(url)
                    .header("Referer", IMAGE_REFERER)
                    .header("User-Agent", IMAGE_USER_AGENT)
                original.requestHeaders?.forEach { (name, value) ->
                    if (name.equals("Range", ignoreCase = true)) builder.header(name, value)
                }
                val response = imageClient.newCall(builder.get().build()).execute()
                val redirect = if (response.isRedirect) {
                    response.header("Location")?.let { url.resolve(it) }
                } else {
                    null
                }
                if (redirect != null) {
                    response.close()
                    if (!isTrustedImageHost(redirect.host)) return null
                    url = redirect
                    redirects += 1
                    continue
                }
                val body = response.body
                if (!response.isSuccessful || body == null) {
                    response.close()
                    return null
                }
                val contentType = body.contentType()
                val mime = contentType?.let { "${it.type}/${it.subtype}" } ?: "image/jpeg"
                if (!mime.startsWith("image/") && mime != "application/octet-stream") {
                    response.close()
                    return null
                }
                val headers = mutableMapOf("Cache-Control" to "public, max-age=300")
                response.header("Content-Range")?.let { headers["Content-Range"] = it }
                response.header("Accept-Ranges")?.let { headers["Accept-Ranges"] = it }
                return WebResourceResponse(
                    mime,
                    null,
                    response.code,
                    response.message.ifBlank { "OK" },
                    headers,
                    body.byteStream()
                )
            }
            null
        }.getOrNull()
    }

    private fun loadUserProfile(userId: String) {
        if (destroyed || leaving) return
        if (!Regex("^\\d{1,20}$").matches(userId)) return
        val cached = profileCache[userId]
        if (cached != null && System.currentTimeMillis() - cached.fetchedAt < PROFILE_CACHE_MILLIS) {
            sendProfileResult(cached, userId)
            return
        }
        if (!loadingProfiles.add(userId)) return
        profileExecutor.execute {
            val client = profileClient
            val result = runCatching {
                val url = USER_HOMEPAGE_URL.toHttpUrlOrNull()
                    ?.newBuilder()
                    ?.addQueryParameter("userId", userId)
                    ?.build()
                    ?: throw IllegalStateException("无效的接口地址")
                val request = Request.Builder()
                    .url(url)
                    .header("Accept", "application/json")
                    .header("User-Agent", IMAGE_USER_AGENT)
                    .get()
                    .build()
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) throw IllegalStateException("HTTP ${response.code}")
                    val body = response.body?.string()
                        ?: throw IllegalStateException("用户资料为空")
                    val root = JsonParser.parseString(body).asJsonObject
                    if (root.get("code")?.asInt != 1) {
                        throw IllegalStateException(
                            root.get("msg")?.takeIf { !it.isJsonNull }?.asString ?: "获取用户信息失败"
                        )
                    }
                    val user = root.getAsJsonObject("data")
                        ?.getAsJsonObject("user")
                        ?: throw IllegalStateException("用户资料为空")
                    CachedProfile(
                        name = user.get("nickname")?.takeIf { !it.isJsonNull }?.asString?.trim().orEmpty(),
                        avatarUrl = normalizeAvatarUrl(
                            user.get("avatarUrl")?.takeIf { !it.isJsonNull }?.asString?.trim().orEmpty()
                        ),
                        fetchedAt = System.currentTimeMillis()
                    )
                }
            }
            loadingProfiles.remove(userId)
            if (destroyed) return@execute
            result.onSuccess { profile ->
                profileCache[userId] = profile
                sendProfileResult(profile, userId)
            }.onFailure {
                sendProfileFailure(userId)
            }
        }
    }

    private fun sendProfileResult(profile: CachedProfile, userId: String? = null) {
        val id = userId ?: return
        val payload = Gson().toJson(
            mapOf(
                "id" to id,
                "ok" to true,
                "name" to profile.name,
                "avatarUrl" to profile.avatarUrl
            )
        )
        sendProfileCallback(payload)
    }

    private fun sendProfileFailure(userId: String) {
        val payload = Gson().toJson(mapOf("id" to userId, "ok" to false))
        sendProfileCallback(payload)
    }

    private fun sendProfileCallback(payload: String) {
        if (destroyed) return
        runOnUiThread {
            if (destroyed || leaving) return@runOnUiThread
            roomWebView?.evaluateJavascript(
                "if (window.liveProfileResult) window.liveProfileResult($payload);",
                null
            )
        }
    }

    private fun normalizeAvatarUrl(url: String): String {
        if (url.isBlank()) return ""
        return if (url.startsWith("https://", ignoreCase = true) ||
            url.startsWith("http://", ignoreCase = true)
        ) {
            url
        } else {
            "https://chat-img.jwznb.com/${url.trimStart('/')}"
        }
    }

    private fun sendRoomConfig() {
        if (configSent) return
        val webView = roomWebView ?: return
        configSent = true
        val payload = Gson().toJson(
            mapOf(
                "token" to roomConfig.joinToken,
                "title" to roomConfig.roomTitle.ifBlank { "语音房间" },
                "roomId" to roomConfig.roomId,
                "hostNickname" to roomConfig.hostNickname,
                "roomAvatarUrl" to roomConfig.roomAvatarUrl,
                "userId" to roomConfig.currentUserId,
                "autoMic" to roomConfig.autoMic
            )
        )
        webView.evaluateJavascript("window.startLiveRoom($payload);", null)
    }

    private fun handleWebPermissionRequest(request: PermissionRequest) {
        val supported = request.resources?.filter {
            it == PermissionRequest.RESOURCE_AUDIO_CAPTURE || it == PermissionRequest.RESOURCE_VIDEO_CAPTURE
        }.orEmpty()
        if (supported.isEmpty()) {
            runCatching { request.deny() }
            return
        }

        val missing = supported.mapNotNull { permissionForResource(it) }
            .filterNot { hasRuntimePermission(it) }
            .distinct()
        if (missing.isEmpty()) {
            runCatching { request.grant(supported.toTypedArray()) }
            return
        }

        pendingWebPermission?.let { runCatching { it.deny() } }
        pendingWebPermission = request
        permissionLauncher.launch(missing.toTypedArray())
    }

    private fun permissionForResource(resource: String): String? = when (resource) {
        PermissionRequest.RESOURCE_AUDIO_CAPTURE -> Manifest.permission.RECORD_AUDIO
        PermissionRequest.RESOURCE_VIDEO_CAPTURE -> Manifest.permission.CAMERA
        else -> null
    }

    private fun hasRuntimePermission(permission: String): Boolean {
        return ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED
    }

    private fun logAudioDiagnostic(source: String, message: String) {
        if (destroyed) return
        audioDiagnostics = (audioDiagnostics + LiveAudioDiagnostic(
            atMillis = System.currentTimeMillis(),
            source = source.take(32),
            message = message.take(600)
        )).takeLast(60)
    }

    private fun requestNativeScreenShare(rawOptions: String) {
        if (destroyed || leaving || pendingScreenShareOptions != null) {
            logAudioDiagnostic("共享请求", "被忽略：destroyed=$destroyed leaving=$leaving 已有待处理请求=${pendingScreenShareOptions != null}")
            return
        }
        if (isInPictureInPictureMode) {
            logAudioDiagnostic("共享请求", "被忽略：当前处于小窗模式")
            return
        }
        val options = ScreenCaptureOptions.parse(rawOptions)
        logAudioDiagnostic("共享请求", "原生已收到请求，audioMode=${options.audioMode}")
        if (options.audioMode != "none" &&
            !hasRuntimePermission(Manifest.permission.RECORD_AUDIO)
        ) {
            pendingScreenShareOptions = options
            logAudioDiagnostic("录音权限", "尚未授权，正在弹出系统权限请求")
            permissionLauncher.launch(arrayOf(Manifest.permission.RECORD_AUDIO))
        } else {
            launchScreenProjection(options)
        }
    }

    private fun continuePendingScreenShare() {
        val options = pendingScreenShareOptions ?: return
        if (options.audioMode != "none" &&
            !hasRuntimePermission(Manifest.permission.RECORD_AUDIO)
        ) {
            pendingScreenShareOptions = null
            logAudioDiagnostic("录音权限", "用户拒绝了录音权限，共享未发起")
            LiveScreenCaptureBus.emit("error", "未授权录音，无法携带共享音频")
            return
        }
        launchScreenProjection(options)
    }

    private fun launchScreenProjection(options: ScreenCaptureOptions) {
        if (destroyed || leaving) return
        pendingScreenShareOptions = options
        logAudioDiagnostic("屏幕授权", "正在弹出系统屏幕共享授权对话框")
        val manager = getSystemService(MediaProjectionManager::class.java)
        runCatching {
            screenCaptureLauncher.launch(manager.createScreenCaptureIntent())
        }.onFailure {
            pendingScreenShareOptions = null
            logAudioDiagnostic("屏幕授权", "无法打开系统授权对话框：${it.message ?: it.javaClass.simpleName}")
            LiveScreenCaptureBus.emit("error", "无法打开屏幕共享授权：${it.message ?: it.javaClass.simpleName}")
        }
    }

    private fun enterMiniWindow() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        if (!packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) return
        if (isInPictureInPictureMode || leaving) return
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        nativeImmersive = false
        runCatching {
            WindowCompat.getInsetsController(window, window.decorView)
                .show(WindowInsetsCompat.Type.systemBars())
        }
        runCatching {
            enterPictureInPictureMode(
                PictureInPictureParams.Builder()
                    .setAspectRatio(Rational(16, 9))
                    .build()
            )
        }
    }

    private fun grantPendingWebPermission() {
        val pending = pendingWebPermission ?: return
        pendingWebPermission = null
        val grantedResources = pending.resources?.filter { resource ->
            permissionForResource(resource)?.let { hasRuntimePermission(it) } == true
        }.orEmpty()
        runCatching {
            if (grantedResources.isEmpty()) pending.deny() else pending.grant(grantedResources.toTypedArray())
        }
    }

    private fun requestLeave() {
        if (leaving) return
        leaving = true
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        nativeImmersive = false
        runCatching {
            WindowCompat.getInsetsController(window, window.decorView)
                .show(WindowInsetsCompat.Type.systemBars())
        }
        roomWebView?.evaluateJavascript(
            "if (window.closeLiveRoom) window.closeLiveRoom();",
            null
        )
        viewModel.leaveRoom { finish() }
    }

    private inner class LiveJsBridge {
        @JavascriptInterface
        fun hangUp() {
            runOnUiThread { requestLeave() }
        }

        @JavascriptInterface
        fun setFullscreen(fullscreen: Boolean) {
            runOnUiThread {
                if (leaving) return@runOnUiThread
                requestedOrientation = if (fullscreen) {
                    ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                } else {
                    ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                }
                nativeImmersive = fullscreen
                val controller = WindowCompat.getInsetsController(window, window.decorView)
                if (fullscreen) {
                    controller.systemBarsBehavior =
                        WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    controller.hide(WindowInsetsCompat.Type.systemBars())
                } else {
                    controller.show(WindowInsetsCompat.Type.systemBars())
                }
            }
        }

        @JavascriptInterface
        fun loadUser(userId: String) {
            val id = userId.trim()
            if (id.length !in 1..20 || !id.all { it.isDigit() }) return
            runOnUiThread {
                if (!destroyed && !leaving) loadUserProfile(id)
            }
        }

        @JavascriptInterface
        fun requestScreenShare(optionsJson: String) {
            runOnUiThread {
                if (!destroyed && !leaving) requestNativeScreenShare(optionsJson)
            }
        }

        @JavascriptInterface
        fun stopScreenShare() {
            runOnUiThread {
                if (!destroyed && !leaving) {
                    pendingScreenShareOptions = null
                    LiveScreenCaptureService.stop(this@LiveRoomActivity)
                }
            }
        }

        @JavascriptInterface
        fun media3Frame(base64: String, width: Int, height: Int) {
            if (base64.isEmpty() || base64.length > 8_000_000) return
            val bytes = runCatching { Base64.decode(base64, Base64.DEFAULT) }.getOrNull()
                ?: return
            if (bytes.isEmpty() || bytes.size > 4_000_000) return
            val bitmap = runCatching {
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            }.getOrNull() ?: return
            runOnUiThread {
                val player = media3Player
                if (destroyed || leaving || player == null) {
                    bitmap.recycle()
                } else {
                    player.submitFrame(bitmap)
                }
            }
        }

        @JavascriptInterface
        fun media3Event(raw: String) {
            val event = runCatching {
                JsonParser.parseString(raw).asJsonObject
            }.getOrNull() ?: return
            val state = runCatching {
                event.get("state")?.takeIf { it.isJsonPrimitive }?.asString
            }.getOrNull() ?: return
            val message = runCatching { event.get("message")?.asString }.getOrNull().orEmpty()
            val title = runCatching { event.get("title")?.asString }.getOrNull().orEmpty()
            runOnUiThread {
                if (destroyed || leaving || media3Player == null) return@runOnUiThread
                when (state) {
                    "active" -> {
                        media3Title = title.ifBlank { "直播画面" }
                        media3Status = message.ifBlank { "Media3 实时接收中" }
                    }
                    "error" -> media3Status = message.ifBlank { "无法投射直播画面" }
                    "stopped" -> media3Status = message.ifBlank { "画面源已结束" }
                }
            }
        }

        @JavascriptInterface
        fun enterMiniWindow() {
            runOnUiThread { if (!destroyed && !leaving) enterMiniWindow() }
        }

        @JavascriptInterface
        fun openSettings(stateJson: String) {
            runOnUiThread {
                if (destroyed || leaving) return@runOnUiThread
                nativeQualityState = LiveQualityPanelState.parse(stateJson)
                nativeSettingsOpen = true
            }
        }

        @JavascriptInterface
        fun openStreamInfo() {
            runOnUiThread {
                if (!destroyed && !leaving) requestStreamInfo()
            }
        }

        @JavascriptInterface
        fun onQualityStateChanged(stateJson: String) {
            runOnUiThread {
                if (destroyed || leaving) return@runOnUiThread
                nativeQualityState = LiveQualityPanelState.parse(stateJson)
            }
        }

        @JavascriptInterface
        fun onPushStateChanged(stateJson: String) {
            val obj = runCatching { JsonParser.parseString(stateJson).asJsonObject }.getOrNull()
            val active = runCatching { obj?.get("active")?.takeIf { !it.isJsonNull }?.asBoolean }
                .getOrNull() ?: false
            val error = runCatching { obj?.get("error")?.takeIf { !it.isJsonNull }?.asString }
                .getOrNull().orEmpty()
            val message = runCatching { obj?.get("message")?.takeIf { !it.isJsonNull }?.asString }
                .getOrNull().orEmpty()
            runOnUiThread {
                if (destroyed) return@runOnUiThread
                nativeQualityState = nativeQualityState.copy(pushActive = active)
                if (error.isNotBlank()) {
                    android.widget.Toast.makeText(this@LiveRoomActivity, error.take(200), android.widget.Toast.LENGTH_LONG).show()
                    logAudioDiagnostic("推流", error.take(600))
                } else if (message.isNotBlank()) {
                    logAudioDiagnostic("推流", message.take(600))
                }
            }
        }

        @JavascriptInterface
        fun onNativeRoomStateChanged(stateJson: String) {
            runOnUiThread {
                if (destroyed || leaving) return@runOnUiThread
                nativeRoomState = LiveNativeRoomState.parse(stateJson)
            }
        }

        @JavascriptInterface
        fun onAudioDiagnostic(source: String, message: String) {
            val safeSource = source.take(32).ifBlank { "音频" }
            val safeMessage = message.take(600).ifBlank { "未知音频事件" }
            runOnUiThread {
                if (destroyed) return@runOnUiThread
                audioDiagnostics = (audioDiagnostics + LiveAudioDiagnostic(
                    atMillis = System.currentTimeMillis(),
                    source = safeSource,
                    message = safeMessage
                )).takeLast(60)
            }
        }

        @JavascriptInterface
        fun recordingStart(sessionId: String, label: String) {
            recordingStore.start(sessionId, label)
        }

        @JavascriptInterface
        fun recordingChunk(sessionId: String, base64: String) {
            recordingStore.append(sessionId, base64)
        }

        @JavascriptInterface
        fun recordingStop(sessionId: String) {
            recordingStore.stop(sessionId)
        }

        @JavascriptInterface
        fun nativeToast(message: String) {
            if (message.isBlank()) return
            runOnUiThread {
                if (!destroyed) {
                    android.widget.Toast.makeText(this@LiveRoomActivity, message, android.widget.Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        pipMode = isInPictureInPictureMode
        roomWebView?.evaluateJavascript(
            "if (window.livePipMode) window.livePipMode($isInPictureInPictureMode);",
            null
        )
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (isInPictureInPictureMode || leaving || pendingScreenShareOptions != null) return
        if (configSent) enterMiniWindow()
    }

    override fun onDestroy() {
        destroyed = true
        media3Player?.release()
        media3Player = null
        recordingStore.shutdownAndFinalizeAll()
        LiveScreenCaptureBus.listener = null
        LiveScreenCaptureService.stop(this)
        LiveScreenCaptureBus.closePipes()
        profileExecutor.shutdownNow()
        streamInfoExecutor.shutdownNow()
        pendingWebPermission?.let { runCatching { it.deny() } }
        pendingWebPermission = null
        roomWebView?.let { webView ->
            webView.stopLoading()
            webView.removeJavascriptInterface("AndroidLive")
            (webView.parent as? ViewGroup)?.removeView(webView)
            webView.destroy()
        }
        roomWebView = null
        super.onDestroy()
    }
}
