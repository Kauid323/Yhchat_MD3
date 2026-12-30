package com.yhchat.canary.data.sync

import android.content.Context
import android.util.Log
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.endpoint.misc.GetQiniuImageToken
import com.yhchat.canary.data.endpoint.user.EditAvatar
import com.yhchat.canary.data.endpoint.user.GetUserInfo
import com.yhchat.canary.data.local.SecureTokenStorage
import com.yhchat.canary.data.model.UserProfile
import com.yhchat.canary.data.repository.AccountRepository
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
    private val accounts: AccountRepository,
    private val getInfo: GetUserInfo,
    private val getUploadTicket: GetQiniuImageToken,
    private val editAvatar: EditAvatar
) {
    private companion object {
        val refreshLocks = ConcurrentHashMap<String, Mutex>()
    }

    private val storage = SecureTokenStorage.getInstance(context)
    private val ownerId = storage.getUserId().orEmpty()

    fun isCurrent(): Boolean = ownerId.isNotBlank() && ownerId == storage.getUserId()

    suspend fun cached(): UserProfile? = withSession { store.read(ownerId) }.getOrNull()

    suspend fun refresh(): Result<UserProfile> = withSession { session ->
        refreshLocks.getOrPut(ownerId) { Mutex() }.withLock {
            check(storage.isCurrent(session)) { "当前账号已切换" }
            val profile = getInfo(ownerId).getOrThrow()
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
                accounts.rememberProfile(profile)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                Log.w("ProfileSync", "账号列表资料更新失败")
            }
            profile
        }
    }

    /** The external uploader receives only a temporary image ticket, never the account credential. */
    suspend fun changeAvatar(upload: suspend (String) -> String): Result<Unit> = withSession { session ->
        val ticket = getUploadTicket(ownerId).getOrThrow()
        check(storage.isCurrent(session)) { "当前账号已切换" }
        val key = upload(ticket)
        currentCoroutineContext().ensureActive()
        check(key.isNotBlank()) { "上传图片失败" }
        editAvatar(session, "https://chat-img.jwznb.com/$key").getOrThrow()
    }

    private suspend fun <T> withSession(block: suspend (AccountSession) -> T): Result<T> = try {
        val session = storage.session(ownerId)
        val result = block(session)
        check(storage.isCurrent(session)) { "当前账号已切换" }
        Result.success(result)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        Result.failure(failure)
    }
}
