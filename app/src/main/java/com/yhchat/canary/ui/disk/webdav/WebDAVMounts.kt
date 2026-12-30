package com.yhchat.canary.ui.disk.webdav

import com.yhchat.canary.data.model.MountSetting
import com.yhchat.canary.data.model.MountSettingRequest
import com.yhchat.canary.data.sync.MountSync
import com.yhchat.canary.utils.RSAEncryptionUtil
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

// Keep the existing Android codec and its ephemeral parameters local to one request.
internal suspend fun MountSync.loadMounts(groupId: String, ownOnly: Boolean): Result<List<MountSetting>> = try {
    check(isCurrent()) { "请重新登录或重新打开页面" }
    val (key, iv, raw) = RSAEncryptionUtil.prepareEncryptionParams() ?: error("准备加密参数失败")
    val mounts = load(MountSettingRequest(groupId, key, iv), ownOnly).getOrThrow()
    val decoded = mounts.map { item ->
        currentCoroutineContext().ensureActive()
        val password = RSAEncryptionUtil.decryptWebDAVPassword(item.webdavPassword, raw.first, raw.second)
        item.copy(webdavPassword = password.orEmpty())
    }
    currentCoroutineContext().ensureActive()
    check(isCurrent()) { "当前账号已切换" }
    Result.success(decoded)
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (failure: Exception) {
    Result.failure(failure)
}
