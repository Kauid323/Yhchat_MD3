package com.yhchat.canary

import android.app.ActivityManager
import android.app.Application
import android.content.Context
import android.os.Process
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import coil.imageLoader
import com.yhchat.canary.cache.CacheCleanup
import com.yhchat.canary.crash.CrashHandler
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

@HiltAndroidApp
class CanaryApplication : Application(),
    com.yhchat.canary.ui.components.htmltext.HtmlImageRequestFactory,
    com.yhchat.canary.ui.live.LiveThemeHost,
    org.avium.screenshotedit.ui.theme.ScreenshotThemeHost {

    @androidx.compose.runtime.Composable
    override fun appColorScheme() = com.yhchat.canary.ui.theme.rememberAppColorScheme()

    override fun createHtmlImageRequest(context: Context, url: String) =
        com.yhchat.canary.ui.components.ImageUtils.createImageRequest(context, url)

    @javax.inject.Inject
    lateinit var pluginWebSocketService: com.yhchat.canary.data.websocket.WebSocketService

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        CrashHandler.install(this)
        coil.Coil.setImageLoader {
            com.yhchat.canary.ui.components.ImageUtils.createImageLoader(this)
        }
        com.yhchat.canary.ui.base.SystemBarUtils.installNavigationBarPolicy(this)
        com.yhchat.canary.ui.base.CupertinoPredictiveBack.install(this)
        AppForegroundTracker.init(this)
        com.yhchat.canary.data.websocket.WebSocketHostRegistry.install(DataWebSocketHost)
        com.yhchat.canary.data.local.SecureTokenStorage.onAccountChanged = { context ->
            com.yhchat.canary.plugin.PluginSystem.dispatchAccountChanged(context)
        }
        // Do not run imported plugins in the separate crash-report process.
        val processName = if (android.os.Build.VERSION.SDK_INT >= 28) getProcessName() else {
            (getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).runningAppProcesses
                ?.firstOrNull { it.pid == Process.myPid() }?.processName
        }
        if (processName == packageName) {
            com.yhchat.canary.plugin.PluginSystem.start(this, pluginWebSocketService)
            startMemoryAutoCleanLoop()
            appScope.launch(Dispatchers.IO) { CacheCleanup.restore(this@CanaryApplication) }
        }

        // 上次开着本地 API 的话，重启后自动恢复。
        // 放到后台线程做：绑定端口是阻塞操作，不能在 onCreate 里卡主线程。
        appScope.launch {
            runCatching {
                com.yhchat.canary.utils.localapi.LocalApiServer.restoreIfEnabled(this@CanaryApplication)
            }
        }
    }

    private fun startMemoryAutoCleanLoop() {
        appScope.launch {
            while (isActive) {
                runCatching {
                    val prefs = getSharedPreferences("display_settings", Context.MODE_PRIVATE)
                    val enabled = prefs.getBoolean("memory_auto_clean_enabled", false)
                    if (!enabled) return@runCatching

                    val thresholdValue = prefs.getFloat("memory_auto_clean_threshold_value", 512f)
                    val unit = prefs.getString("memory_auto_clean_threshold_unit", "MB") ?: "MB"
                    val thresholdBytes = when (unit.uppercase()) {
                        "GB" -> (thresholdValue * 1024f * 1024f * 1024f).toLong()
                        else -> (thresholdValue * 1024f * 1024f).toLong()
                    }
                    if (thresholdBytes <= 0L) return@runCatching

                    val currentBytes = getCurrentProcessPssBytes()
                    if (currentBytes > thresholdBytes) {
                        imageLoader.memoryCache?.clear()
                    }
                }

                delay(60_000L)
            }
        }
    }

    private fun getCurrentProcessPssBytes(): Long {
        val am = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val pid = Process.myPid()
        val memInfo = am.getProcessMemoryInfo(intArrayOf(pid))
        val pssKb = memInfo.firstOrNull()?.totalPss?.toLong() ?: 0L
        return pssKb * 1024L
    }

}

object AppForegroundTracker {
    @Volatile
    var isInForeground: Boolean = false
        private set

    @Volatile
    private var initialized: Boolean = false

    fun init(context: Context) {
        if (initialized) return
        initialized = true

        ProcessLifecycleOwner.get().lifecycle.addObserver(
            object : DefaultLifecycleObserver {
                private var hasEnteredForeground = false

                override fun onStart(owner: LifecycleOwner) {
                    isInForeground = true
                    if (hasEnteredForeground) {
                        com.yhchat.canary.plugin.PluginDispatcher.dispatchAppEvent(context.applicationContext, "app.foreground")
                    }
                    hasEnteredForeground = true
                }

                override fun onStop(owner: LifecycleOwner) {
                    isInForeground = false
                }
            }
        )
    }
}
