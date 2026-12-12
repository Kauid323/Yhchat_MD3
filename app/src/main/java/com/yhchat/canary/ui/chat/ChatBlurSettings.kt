package com.yhchat.canary.ui.chat

import android.content.Context

/** Split the old mutually-exclusive selector once, preserving its previous visible effect. */
fun migrateChatBlurSettings(context: Context) {
    val prefs = context.getSharedPreferences("layout_settings", Context.MODE_PRIVATE)
    if (prefs.getBoolean("chat_blur_split_v2", false)) return
    val oldEnabled = prefs.getBoolean("input_background_blur_enabled", false)
    val oldProgressive = prefs.getString("input_background_blur_type", "uniform") == "progressive"
    prefs.edit()
        .putBoolean("chat_wallpaper_blur_enabled", oldEnabled && oldProgressive)
        .putFloat("chat_wallpaper_blur_radius", prefs.getFloat("input_background_blur_radius", 24f))
        .putBoolean("input_background_blur_enabled", oldEnabled && !oldProgressive)
        .putString("input_background_blur_type", "uniform")
        .putBoolean("chat_blur_split_v2", true)
        .apply()
}
