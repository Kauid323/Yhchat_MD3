package com.yhchat.canary.ui.components

import android.content.Context
import android.content.SharedPreferences
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import android.telephony.TelephonyManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.intercept.Interceptor
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.request.ImageResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal enum class ImageKind(val title: String) {
    AVATAR("头像"), DIRECT("私聊图片"), GROUP("群聊图片"), STICKER("表情与贴纸"),
    BOT("机器人图片"), BOARD("分区图片"), WALLPAPER("聊天背景"), OTHER("其他网络图片"), MANUAL("手动查看")
}

internal enum class ImageNetwork(val title: String) {
    WIFI("Wi-Fi"), MOBILE("移动数据"), ROAMING("漫游数据"), OTHER("其他网络")
}

internal data class ImageConnection(val network: ImageNetwork?, val metered: Boolean, val restricted: Boolean) {
    val label get() = network?.let { it.title + (if (metered) " · 按流量计费" else " · 不计费") } ?: "无可用网络"
}

internal data class ImageRules(
    val enabled: Boolean = false,
    val allowed: Set<String> = emptySet(),
    val skipMeteredWifi: Boolean = true,
    val followSystem: Boolean = true,
    val skipAnimated: Boolean = false,
    val limitKb: Int = 0,
    val skipUnknown: Boolean = false
) {
    fun permits(connection: ImageConnection, kind: ImageKind, url: String, size: Long? = null): Boolean {
        if (!enabled || kind == ImageKind.MANUAL || !isRemote(url)) return true
        val network = connection.network ?: return false
        if (connection.metered && (followSystem && connection.restricted || skipMeteredWifi && network == ImageNetwork.WIFI)) return false
        if (key(network, kind) !in allowed) return false
        if (skipAnimated && url.substringBefore('?').substringBefore('#').substringAfterLast('.').lowercase() in animated) return false
        if (limitKb > 0 && kind in messageKinds) {
            if (size == null || size <= 0) return !skipUnknown
            if (size > limitKb * 1024L) return false
        }
        return true
    }

    companion object {
        private val animated = setOf("gif", "tgs", "apng")
        private val messageKinds = setOf(ImageKind.DIRECT, ImageKind.GROUP, ImageKind.STICKER, ImageKind.BOT)
        fun isRemote(data: String) = data.startsWith("https://", true) || data.startsWith("http://", true)
        fun key(network: ImageNetwork, kind: ImageKind) = "${network.name}:${kind.name}"
        val kinds = ImageKind.entries.filterNot { it == ImageKind.MANUAL }
        val wifi = kinds.mapTo(mutableSetOf()) { key(ImageNetwork.WIFI, it) }
        fun read(prefs: SharedPreferences): ImageRules {
            val enabled = prefs.getBoolean("data_saver", false)
            // An old enabled switch meant no downloads. Do not silently opt such users into Wi-Fi.
            val fallback = if (enabled) emptySet() else wifi
            return ImageRules(enabled, prefs.getStringSet("image_allow", fallback).orEmpty().toSet(),
                prefs.getBoolean("image_skip_metered_wifi", true), prefs.getBoolean("image_system", true),
                prefs.getBoolean("image_skip_animated", false), prefs.getInt("image_limit_kb", 0),
                prefs.getBoolean("image_skip_unknown", false))
        }
    }
}

/** One process-wide observer, shared by the settings screen, chat thumbnails and Coil. */
internal class ImageLoadPolicy private constructor(private val app: Context) : Interceptor {
    private val prefs = app.getSharedPreferences("display_settings", Context.MODE_PRIVATE)
    private val cm = app.getSystemService(ConnectivityManager::class.java)
    private val settings = MutableStateFlow(ImageRules.read(prefs))
    val rules = settings.asStateFlow()
    private val network = MutableStateFlow(connection())
    val current = network.asStateFlow()
    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == null || key == "data_saver" || key.startsWith("image_")) settings.value = ImageRules.read(prefs)
    }

    init {
        prefs.registerOnSharedPreferenceChangeListener(listener)
        runCatching {
            cm?.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) = refresh()
                override fun onLost(network: Network) = refresh()
                override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) = refresh()
            })
        }
        androidx.core.content.ContextCompat.registerReceiver(app, object : android.content.BroadcastReceiver() {
            override fun onReceive(context: Context, intent: android.content.Intent) = refresh()
        }, android.content.IntentFilter(ConnectivityManager.ACTION_RESTRICT_BACKGROUND_CHANGED),
            androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    fun save(value: ImageRules) {
        prefs.edit().putBoolean("data_saver", value.enabled).putStringSet("image_allow", value.allowed.toSet())
            .putBoolean("image_skip_metered_wifi", value.skipMeteredWifi).putBoolean("image_system", value.followSystem)
            .putBoolean("image_skip_animated", value.skipAnimated).putInt("image_limit_kb", value.limitKb)
            .putBoolean("image_skip_unknown", value.skipUnknown).apply()
        settings.value = value
    }

    private fun connection(): ImageConnection {
        val offline = ImageConnection(null, true, true)
        return runCatching {
            val manager = cm ?: return offline
            val caps = manager.getNetworkCapabilities(manager.activeNetwork) ?: return offline
            if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) return offline
            val type = when {
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> {
                    val roaming = if (Build.VERSION.SDK_INT >= 28) !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_ROAMING)
                        else app.getSystemService(TelephonyManager::class.java)?.isNetworkRoaming != false
                    if (roaming) ImageNetwork.ROAMING else ImageNetwork.MOBILE
                }
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> ImageNetwork.WIFI
                else -> ImageNetwork.OTHER
            }
            ImageConnection(type, !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED),
                manager.restrictBackgroundStatus == ConnectivityManager.RESTRICT_BACKGROUND_STATUS_ENABLED)
        }.getOrDefault(offline)
    }

    fun refresh() { network.value = connection() }

    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        val request = chain.request
        val rule = settings.value
        if (!rule.enabled || request.context is ImageUtils.ImageExportContext) return chain.proceed(request)
        val url = request.data.toString()
        if (!ImageRules.isRemote(url)) return chain.proceed(request)
        val kind = request.parameters.value<ImageKind>(KIND) ?: ImageKind.OTHER
        val size = request.parameters.value<Long>(BYTES)
        // Recheck the active transport at dispatch, including requests built before a network handoff.
        if (kind == ImageKind.MANUAL || rule.permits(connection(), kind, url, size)) return chain.proceed(request)
        return chain.proceed(request.newBuilder().networkCachePolicy(CachePolicy.DISABLED).build())
    }

    companion object {
        const val KIND = "canary.image.kind"
        const val BYTES = "canary.image.bytes"
        @Volatile private var singleton: ImageLoadPolicy? = null
        fun get(context: Context): ImageLoadPolicy = singleton ?: synchronized(this) {
            singleton ?: ImageLoadPolicy(context.applicationContext).also { singleton = it }
        }
    }
}

internal fun ImageRequest.Builder.imageKind(kind: ImageKind, bytes: Long? = null): ImageRequest.Builder = apply {
    setParameter(ImageLoadPolicy.KIND, kind, null)
    if (bytes != null) setParameter(ImageLoadPolicy.BYTES, bytes, null)
}

@Composable
internal fun canAutoLoadImage(kind: ImageKind, url: String, bytes: Long? = null): Boolean {
    val context = LocalContext.current
    if (context is ImageUtils.ImageExportContext || !ImageRules.isRemote(url)) return true
    val policy = ImageLoadPolicy.get(context)
    val rules by policy.rules.collectAsStateWithLifecycle()
    if (!rules.enabled) return true
    val network by policy.current.collectAsStateWithLifecycle()
    return rules.permits(network, kind, url, bytes)
}
