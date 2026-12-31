package com.yhchat.canary.data.store

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** The installed app version belongs to this installation, not to a login. */
@Singleton
class UpdateStore @Inject constructor(@ApplicationContext context: Context) {
    companion object {
        const val DEFAULT_VERSION_TAG = "v0.0.21-8"
        private const val VERSION_KEY = "current_version"
    }

    private val prefs = context.getSharedPreferences("update_prefs", Context.MODE_PRIVATE)

    var currentVersion: String
        get() = prefs.getString(VERSION_KEY, null) ?: DEFAULT_VERSION_TAG
        set(value) { prefs.edit().putString(VERSION_KEY, value).apply() }
}
