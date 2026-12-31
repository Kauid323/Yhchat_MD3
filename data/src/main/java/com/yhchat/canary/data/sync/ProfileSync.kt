package com.yhchat.canary.data.sync

import android.content.Context
import android.net.Uri
import android.util.Log
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.endpoint.user.EditAvatar
import com.yhchat.canary.data.endpoint.user.GetUserInfo
import com.yhchat.canary.data.local.SecureTokenStorage
import com.yhchat.canary.data.model.UserProfile
import com.yhchat.canary.data.store.AccountStore
import com.yhchat.canary.data.store.ProfileStore
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Bound to the page's account. Separate pages share a refresh queue only for the same account. */
class ProfileSync @Inject constructor(
    @ApplicationContext context: Context,
    private val store: ProfileStore,
    private val accounts: AccountStore,
    private val getInfo: GetUserInfo,
    private val owner: SessionOwner,
    private val uploads: UploadSync,
    private val editAvatar: EditAvatar
) {
    private companion object {
        val refreshLocks = ConcurrentHashMap<String, Mutex>()
    }

    private val storage = SecureTokenStorage.getInstance(context)
    private val ownerId = owner.currentUserId().orEmpty()

    fun isCurrent(): Boolean = ownerId.isNotBlank() && ownerId == owner.currentUserId()

    suspend fun cached(): UserProfile? = withSession { store.read(ownerId) }.getOrNull()

    suspend fun refresh(): Result<UserProfile> = withSession { session ->
        refreshLocks.getOrPut(ownerId) { Mutex() }.withLock {
            check(storage.isCurrent(session)) { "当前账号已切换" }
            val profile = getInfo(owner).getOrThrow()
            check(storage.isCurrent(session)) { "当前账号已切换" }
            try {
                store.save(ownerId, profile)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                Log.w("ProfileSync", "用户资料已更新，缓存写入失败")
            }
            check(storage.isCurrent(session)) { "当前账号已切换" }
            try {
                accounts.remember(profile)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                Log.w("ProfileSync", "账号列表资料更新失败")
            }
            profile
        }
    }

    suspend fun changeAvatar(uri: Uri): Result<Unit> = withSession { session ->
        val url = uploads.avatar(uri).getOrThrow()
        currentCoroutineContext().ensureActive()
        editAvatar(session, url).getOrThrow()
    }

    private suspend fun <T> withSession(block: suspend (AccountSession) -> T): Result<T> = try {
        val session = storage.session(ownerId)
        check(session.version == owner.version) { "当前账号已切换" }
        val result = block(session)
        check(storage.isCurrent(session)) { "当前账号已切换" }
        Result.success(result)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        Result.failure(failure)
    }
}
