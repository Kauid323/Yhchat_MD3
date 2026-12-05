package com.yhchat.canary.plugin

// Adapted from murexide-project/Murexide (GPL-3.0), commit 8d6819159dc0b723e4337643e68adbd66103056e.

import android.app.Activity
import android.app.Application
import android.os.Bundle

class PluginActivityCallbacks : Application.ActivityLifecycleCallbacks {

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
        dispatch(activity, "created")
    }

    override fun onActivityStarted(activity: Activity) {
        dispatch(activity, "started")
    }

    override fun onActivityResumed(activity: Activity) {
        dispatch(activity, "resumed")
    }

    override fun onActivityPaused(activity: Activity) {
        dispatch(activity, "paused")
    }

    override fun onActivityStopped(activity: Activity) {
        dispatch(activity, "stopped")
    }

    override fun onActivityDestroyed(activity: Activity) {
        PluginFloatingViews.clearActivity(activity)
        dispatch(activity, "destroyed")
    }

    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {
        dispatch(activity, "saveInstanceState")
    }

    private fun dispatch(activity: Activity, event: String) {
        try {
            PluginDispatcher.dispatchActivityEvent(activity, event)
        } catch (t: Throwable) {
            PluginLogger.error(activity, "plugin", "page event $event failed: ${t.message}")
        }
    }
}