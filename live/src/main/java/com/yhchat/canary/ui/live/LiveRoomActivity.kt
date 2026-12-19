package com.yhchat.canary.ui.live

import android.Manifest
import android.annotation.SuppressLint
import android.app.PictureInPictureParams
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Bitmap
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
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
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.google.gson.Gson
import com.google.gson.JsonParser
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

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
    private var nativeSettingsOpen by mutableStateOf(false)
    private var nativeQualityState by mutableStateOf(LiveQualityPanelState())

    private data class CachedProfile(
        val name: String,
        val avatarUrl: String,
        val fetchedAt: Long
    )

    private val profileCache = ConcurrentHashMap<String, CachedProfile>()
    private val loadingProfiles = ConcurrentHashMap.newKeySet<String>()
    private val profileExecutor = Executors.newFixedThreadPool(4)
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
        if (options == null) return@registerForActivityResult
        if (result.resultCode != RESULT_OK || result.data == null) {
            LiveScreenCaptureBus.emit("error", "已取消屏幕共享授权")
            return@registerForActivityResult
        }
        if (options.audioMode != "none" && !hasRuntimePermission(Manifest.permission.RECORD_AUDIO)) {
            LiveScreenCaptureBus.emit("error", "没有录音权限，无法携带共享音频")
            return@registerForActivityResult
        }
        LiveScreenCaptureBus.resetPipes()
        runCatching {
            LiveScreenCaptureService.start(this, result.resultCode, result.data!!, options)
        }.onFailure {
            LiveScreenCaptureBus.closePipes()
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
            MaterialTheme {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xFF070B14))
                        .systemBarsPadding()
                ) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { createRoomWebView() }
                    )
                }
                if (nativeSettingsOpen && !pipMode) {
                    LiveRoomSettingsSheet(
                        state = nativeQualityState,
                        onDismiss = { nativeSettingsOpen = false },
                        onApplyCamera = { camera ->
                            nativeQualityState = nativeQualityState.copy(camera = camera)
                            sendNativeQualitySettings()
                        },
                        onApplyScreen = { screen ->
                            val restart = nativeQualityState.screenSharing
                            nativeQualityState = nativeQualityState.copy(screen = screen)
                            sendNativeQualitySettings(if (restart) "restart-screen" else null)
                        },
                        onStartScreen = { screen ->
                            nativeQualityState = nativeQualityState.copy(screen = screen)
                            sendNativeQualitySettings("start-screen")
                        },
                        onStopScreen = {
                            sendNativeQualitySettings("stop-screen")
                        },
                        onMinimize = {
                            nativeSettingsOpen = false
                            window.decorView.postDelayed({
                                if (!destroyed && !leaving) enterMiniWindow()
                            }, 220L)
                        }
                    )
                }
                BackHandler {
                    if (nativeSettingsOpen) nativeSettingsOpen = false else requestLeave()
                }
            }
        }
    }

    private fun sendNativeQualitySettings(action: String? = null) {
        val webView = roomWebView ?: return
        val payload = mutableMapOf<String, Any?>(
            "camera" to nativeQualityState.camera,
            "screen" to nativeQualityState.screen
        )
        if (action != null) payload["action"] = action
        val script = "if (window.liveApplySettings) window.liveApplySettings(${Gson().toJson(payload)});"
        webView.evaluateJavascript(script, null)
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

    private fun requestNativeScreenShare(rawOptions: String) {
        if (destroyed || leaving || pendingScreenShareOptions != null) return
        if (isInPictureInPictureMode) return
        val options = ScreenCaptureOptions.parse(rawOptions)
        if (options.audioMode != "none" &&
            !hasRuntimePermission(Manifest.permission.RECORD_AUDIO)
        ) {
            pendingScreenShareOptions = options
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
            LiveScreenCaptureBus.emit("error", "未授权录音，无法携带共享音频")
            return
        }
        launchScreenProjection(options)
    }

    private fun launchScreenProjection(options: ScreenCaptureOptions) {
        if (destroyed || leaving) return
        pendingScreenShareOptions = options
        val manager = getSystemService(MediaProjectionManager::class.java)
        runCatching {
            screenCaptureLauncher.launch(manager.createScreenCaptureIntent())
        }.onFailure {
            pendingScreenShareOptions = null
            LiveScreenCaptureBus.emit("error", "无法打开屏幕共享授权：${it.message ?: it.javaClass.simpleName}")
        }
    }

    private fun enterMiniWindow() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        if (!packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) return
        if (isInPictureInPictureMode || leaving) return
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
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
        fun onQualityStateChanged(stateJson: String) {
            runOnUiThread {
                if (destroyed || leaving) return@runOnUiThread
                nativeQualityState = LiveQualityPanelState.parse(stateJson)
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
        recordingStore.shutdownAndFinalizeAll()
        LiveScreenCaptureBus.listener = null
        LiveScreenCaptureService.stop(this)
        LiveScreenCaptureBus.closePipes()
        profileExecutor.shutdownNow()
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
