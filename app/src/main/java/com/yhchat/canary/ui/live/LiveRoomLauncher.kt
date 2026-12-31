package com.yhchat.canary.ui.live

import android.app.Activity
import android.content.Context
import android.content.Intent
import com.yhchat.canary.BuildConfig
import com.yhchat.canary.data.model.LiveRoomLaunchPayload

object LiveRoomLauncher {
    private const val ROOM_ACTIVITY_CLASS = "com.yhchat.canary.ui.live.LiveRoomActivity"

    fun open(context: Context, payload: LiveRoomLaunchPayload): Boolean {
        if (!BuildConfig.WITH_LIVE) return false

        return runCatching {
            val activityClass = Class.forName(ROOM_ACTIVITY_CLASS)
            val intent = Intent(context, activityClass).apply {
                putExtra(LiveRoomLaunchPayload.EXTRA_LAUNCH_ID, payload.launchId)
                if (context !is Activity) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            context.startActivity(intent)
        }.isSuccess
    }
}
