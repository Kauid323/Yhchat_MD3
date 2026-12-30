package com.yhchat.canary.data.sync

import javax.inject.Inject
import javax.inject.Provider

/** Refreshes the active account's device history after login or process restore. */
class DeviceStartupSync @Inject constructor(
    private val devices: Provider<DeviceSync>
) {
    suspend fun refresh(userId: String) {
        val sync = devices.get()
        if (sync.userId() == userId) sync.refresh()
    }
}
