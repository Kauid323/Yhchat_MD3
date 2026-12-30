package com.yhchat.canary.data.sync

import android.content.Context
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.endpoint.mountsetting.CreateMountSetting
import com.yhchat.canary.data.endpoint.mountsetting.DeleteMountSetting
import com.yhchat.canary.data.endpoint.mountsetting.ListMountSetting
import com.yhchat.canary.data.local.SecureTokenStorage
import com.yhchat.canary.data.model.MountSetting
import com.yhchat.canary.data.model.MountSettingCreateRequest
import com.yhchat.canary.data.model.MountSettingDeleteRequest
import com.yhchat.canary.data.model.MountSettingRequest
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** A page may browse shared mounts, but can only manage mounts owned by its session. */
class MountSync @Inject constructor(
    @ApplicationContext context: Context,
    private val list: ListMountSetting,
    private val create: CreateMountSetting,
    private val remove: DeleteMountSetting
) {
    private val storage = SecureTokenStorage.getInstance(context)
    private val ownerId = storage.getUserId().orEmpty()
    private val version = storage.version()

    fun isCurrent(): Boolean = ownerId.isNotBlank() && storage.getUserId() == ownerId && storage.version() == version

    suspend fun load(request: MountSettingRequest, ownOnly: Boolean): Result<List<MountSetting>> =
        bound { session ->
            require(request.groupId.isNotBlank()) { "群 ID 为空" }
            list(session, request).getOrThrow().filter {
                it.groupId == request.groupId && (!ownOnly || it.userId == ownerId)
            }
        }

    suspend fun delete(groupId: String, mount: MountSetting): Result<Unit> = bound { session ->
        deleteOwned(session, groupId, mount)
    }

    suspend fun save(request: MountSettingCreateRequest, original: MountSetting?): Result<Unit> = bound { session ->
        require(request.groupId.isNotBlank()) { "群 ID 为空" }
        if (original != null) deleteOwned(session, request.groupId, original)
        currentCoroutineContext().ensureActive()
        val result = create(session, request)
        if (original != null && result.isFailure) throw IncompleteEdit()
        result.getOrThrow()
    }

    // No update endpoint exists. Do not repeat a delete when the second step failed.
    class IncompleteEdit : IllegalStateException("原挂载点已删除，新挂载点未确认创建。请先核对列表，再决定是否重新保存。")

    private suspend fun deleteOwned(session: AccountSession, groupId: String, mount: MountSetting) {
        check(groupId.isNotBlank() && mount.groupId == groupId && mount.userId == session.userId) {
            "只能管理本群中自己创建的挂载点"
        }
        remove(session, MountSettingDeleteRequest(mount.id)).getOrThrow()
    }

    private suspend fun <T> bound(action: suspend (AccountSession) -> T): Result<T> = try {
        val session = storage.session(ownerId)
        check(session.version == version) { "当前账号已切换" }
        val value = action(session)
        check(storage.isCurrent(session)) { "当前账号已切换" }
        Result.success(value)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        Result.failure(failure)
    }
}
