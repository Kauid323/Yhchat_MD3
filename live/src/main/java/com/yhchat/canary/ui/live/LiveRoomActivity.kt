package com.yhchat.canary.ui.live

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Bundle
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

        private const val ASSET_HOST = "appassets.androidplatform.net"
        private const val LIVE_PAGE_URL = "https://$ASSET_HOST/assets/live/room.html"
        private const val LIVEKIT_SCRIPT_PATH = "/assets/live/livekit-client.umd.js"
        private const val ROOM_PAGE_ASSET = "live/room.html"
        private const val LIVEKIT_SCRIPT_ASSET = "live/livekit-client.umd.js"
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
            currentUserId = intent.getStringExtra(EXTRA_CURRENT_USER_ID).orEmpty()
        )
    }

    private val viewModel: LiveRoomViewModel by viewModels {
        LiveRoomViewModel.Factory(application, roomConfig)
    }

    private var roomWebView: WebView? = null
    private var pendingWebPermission: PermissionRequest? = null
    private var configSent = false
    private var leaving = false

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        grantPendingWebPermission()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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
                BackHandler { requestLeave() }
            }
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
                val url = request?.url ?: return null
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
                "userId" to roomConfig.currentUserId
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
    }

    override fun onDestroy() {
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
