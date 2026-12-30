package com.yhchat.canary.data.sync

import android.content.Context
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.endpoint.user.GetOnlineDevices
import com.yhchat.canary.data.endpoint.user.OfflineDevice
import com.yhchat.canary.data.local.SecureTokenStorage
import com.yhchat.canary.data.model.DeviceInfo
import com.yhchat.canary.data.store.DeviceStore
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CancellationException

/** Owns one device-management screen's account snapshot and local synchronization. */
class DeviceSync @Inject constructor(
    @ApplicationContext context: Context,
    private val list: GetOnlineDevices,
    private val offline: OfflineDevice,
    private val store: DeviceStore
) {
    private val storage = SecureTokenStorage.getInstance(context)
    private val ownerId = storage.getUserId().orEmpty()
    private val version = storage.version()

    fun userId(): String? = ownerId.takeIf { it.isNotBlank() && isCurrent() }

    suspend fun local(): List<DeviceInfo> =
        userId()?.let { store.getLocalDevices(it) }.orEmpty()

    suspend fun refresh(): Result<List<DeviceInfo>> = bound { session ->
        list(session).getOrThrow().let { store.mergeOnlineDevices(ownerId, it) }
    }

    suspend fun offline(deviceId: String): Result<Unit> = bound { session ->
        offline(session, deviceId).getOrThrow()
        store.markOffline(ownerId, deviceId)
    }

    private suspend fun <T> bound(action: suspend (AccountSession) -> T): Result<T> = try {
        check(ownerId.isNotBlank()) { "未登录" }
        val session = storage.session(ownerId)
        check(session.version == version) { "当前账号已切换，请重新打开页面" }
        val value = action(session)
        check(storage.isCurrent(session)) { "当前账号已切换" }
        Result.success(value)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        Result.failure(failure)
    }

    private fun isCurrent(): Boolean =
        ownerId.isNotBlank() && storage.getUserId() == ownerId && storage.version() == version
}
