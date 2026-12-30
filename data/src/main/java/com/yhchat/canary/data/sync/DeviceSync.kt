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
import kotlinx.coroutines.sync.withLock

/** Owns one device-management screen's account snapshot and local synchronization. */
class DeviceSync @Inject constructor(
    @ApplicationContext context: Context,
    private val list: GetOnlineDevices,
    private val offline: OfflineDevice,
    private val store: DeviceStore
) {
    private val storage = SecureTokenStorage.getInstance(context)
    private val version = storage.version()
    private val ownerId = storage.getUserId().orEmpty()

    fun userId(): String? = ownerId.takeIf { it.isNotBlank() && isCurrent() }

    // A read-only Room snapshot need not wait for an in-flight startup request.
    suspend fun local(): List<DeviceInfo> = try {
        val id = userId()
        if (id == null) emptyList() else store.getLocalDevices(id).takeIf { isCurrent() }.orEmpty()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        emptyList()
    }

    suspend fun refresh(): Result<List<DeviceInfo>> = bound { session ->
        val online = list(session).getOrThrow()
        check(storage.isCurrent(session)) { "当前账号已切换" }
        store.mergeOnlineDevices(ownerId, online)
    }

    suspend fun offline(deviceId: String): Result<Unit> = bound { session ->
        offline(session, deviceId).getOrThrow()
        check(storage.isCurrent(session)) { "当前账号已切换" }
        store.markOffline(ownerId, deviceId)
    }

    private suspend fun <T> bound(action: suspend (AccountSession) -> T): Result<T> = try {
        check(ownerId.isNotBlank()) { "未登录" }
        store.lockFor(ownerId).withLock {
            val session = storage.session(ownerId)
            check(session.version == version) { "当前账号已切换，请重新打开页面" }
            val value = action(session)
            check(storage.isCurrent(session)) { "当前账号已切换" }
            Result.success(value)
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        Result.failure(failure)
    }

    private fun isCurrent(): Boolean =
        ownerId.isNotBlank() && storage.getUserId() == ownerId && storage.version() == version
}
