package com.yhchat.canary.ui.chat

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

/** The screen owns the status bar because only it knows the currently drawn wallpaper. */
@Composable
@Suppress("DEPRECATION")
internal fun ChatStatusBar(darkIcons: Boolean, enabled: Boolean) {
    val context = LocalContext.current
    val view = LocalView.current
    val activity = context.chatActivity() ?: return
    DisposableEffect(activity, view, darkIcons, enabled) {
        if (!enabled) return@DisposableEffect onDispose { }
        val window = activity.window
        val controller = WindowCompat.getInsetsController(window, view)
        val previousIcons = controller.isAppearanceLightStatusBars
        val previousColor = window.statusBarColor
        val previousContrast = if (Build.VERSION.SDK_INT >= 29) window.isStatusBarContrastEnforced else false
        window.statusBarColor = android.graphics.Color.TRANSPARENT
        controller.isAppearanceLightStatusBars = darkIcons
        if (Build.VERSION.SDK_INT >= 29) window.isStatusBarContrastEnforced = false
        onDispose {
            controller.isAppearanceLightStatusBars = previousIcons
            window.statusBarColor = previousColor
            if (Build.VERSION.SDK_INT >= 29) window.isStatusBarContrastEnforced = previousContrast
        }
    }
}

private tailrec fun Context.chatActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> if (baseContext === this) null else baseContext.chatActivity()
    else -> null
}
