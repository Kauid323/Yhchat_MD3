package com.yhchat.canary.ui.base

import android.app.Activity
import android.graphics.Color
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.ui.graphics.Color as ComposeColor

/**
 * 系统导航栏工具类
 * 用于统一设置系统导航栏颜色和手势线适配
 */
object SystemBarUtils {
    @Suppress("DEPRECATION")
    fun transparentNavigationBar(window: android.view.Window) {
        // Transparency alone only reveals the window background when decor still fits
        // system bars. Let the app draw underneath; controls keep their own inset padding.
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.navigationBarColor = Color.TRANSPARENT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.navigationBarDividerColor = Color.TRANSPARENT
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
    }

    /** Covers activities that do not inherit BaseActivity, including library activities. */
    fun installNavigationBarPolicy(application: android.app.Application) {
        application.registerActivityLifecycleCallbacks(object : android.app.Application.ActivityLifecycleCallbacks {
            private fun apply(activity: Activity) {
                transparentNavigationBar(activity.window)
                activity.window.decorView.post {
                    if (!activity.isDestroyed) transparentNavigationBar(activity.window)
                }
            }
            override fun onActivityCreated(activity: Activity, state: android.os.Bundle?) = apply(activity)
            override fun onActivityResumed(activity: Activity) = apply(activity)
            override fun onActivityStarted(activity: Activity) = Unit
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivityStopped(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, state: android.os.Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit
        })
    }

    /**
     * 设置系统导航栏为透明，并适配深色/浅色主题
     */
    @Suppress("DEPRECATION")
    fun setupTransparentSystemBars(activity: Activity) {
        // 全局开启沉浸式，系统手势条区域透明
        WindowCompat.setDecorFitsSystemWindows(activity.window, false)
        activity.window.statusBarColor = Color.TRANSPARENT
        transparentNavigationBar(activity.window)
    }
    
    // AndroidX 按系统版本设置图标明暗；不要再混写旧版 systemUiVisibility。
    private fun updateNavigationBar(activity: Activity, darkIcons: Boolean) {
        val window = activity.window
        transparentNavigationBar(window)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightNavigationBars = darkIcons
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    @Composable
    fun SetSystemNavigationBarColor(activity: Activity) {
        val darkIcons = !isSystemInDarkTheme()
        SideEffect { updateNavigationBar(activity, darkIcons) }
    }

    @Composable
    fun ApplyNavigationBarColor(activity: Activity, color: ComposeColor, darkIcons: Boolean) {
        val defaultDarkIcons = !isSystemInDarkTheme()
        SideEffect { updateNavigationBar(activity, darkIcons) }
        DisposableEffect(activity, color, darkIcons, defaultDarkIcons) {
            onDispose { updateNavigationBar(activity, defaultDarkIcons) }
        }
    }
}
