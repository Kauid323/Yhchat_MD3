package com.yhchat.canary.data.sync

import android.content.Context
import com.yhchat.canary.data.core.network.PendingLogin
import com.yhchat.canary.data.endpoint.user.EmailLogin
import com.yhchat.canary.data.endpoint.user.GetUserInfo
import com.yhchat.canary.data.endpoint.user.VerificationLogin
import com.yhchat.canary.data.endpoint.user.VerificationRegister
import com.yhchat.canary.data.local.SecureTokenStorage
import com.yhchat.canary.data.store.AccountStore
import com.yhchat.canary.data.store.LegacyLoginStore
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Only verified identities become active. Neither the login callback nor UI state contains a credential. */
@Singleton
class LoginSync @Inject constructor(
    @ApplicationContext context: Context,
    private val accounts: AccountStore,
    private val legacyLogins: LegacyLoginStore,
    private val info: GetUserInfo,
    private val emailLogin: EmailLogin,
    private val smsLogin: VerificationLogin,
    private val registration: VerificationRegister
) {
    private val storage = SecureTokenStorage.getInstance(context)
    private val logins = Mutex()

    suspend fun email(email: String, password: String) = signIn {
        emailLogin(email, password, UUID.randomUUID().toString()).getOrThrow()
    }

    suspend fun sms(mobile: String, captcha: String) = signIn {
        smsLogin(mobile, captcha, UUID.randomUUID().toString()).getOrThrow()
    }

    suspend fun register(mobile: String, captcha: String, nickname: String, inviteCode: String) = signIn {
        registration(mobile, captcha, UUID.randomUUID().toString(), nickname, inviteCode).getOrThrow()
    }

    /** The input field creates this single-use action. Its contents are private to the SDK. */
    class ManualSignIn(input: String) {
        private var value: String? = input.trim()

        @Synchronized
        internal fun consume(): PendingLogin {
            val current = checkNotNull(value) { "请重新输入登录凭据" }
            value = null
            return PendingLogin(current)
        }
    }

    suspend fun manual(action: ManualSignIn) = signIn { action.consume() }

    suspend fun restore(): String? {
        val version = storage.version()
        val id = storage.getUserId()
        // Older installations may have saved a synthetic ID or a credential without an ID.
        if (!id.isNullOrBlank() && !(id.startsWith("user_") && id.length == 13) && storage.hasValidToken()) {
            return id.takeIf { storage.version() == version }
        }
        val legacy = storage.getUserToken()?.takeIf { it.isNotBlank() }
            ?: legacyLogins.read(id)?.takeIf { it.isNotBlank() } ?: return null
        return signIn(version) { PendingLogin(legacy) }.getOrNull()
    }

    private suspend fun signIn(
        version: Long = storage.version(),
        obtain: suspend () -> PendingLogin
    ): Result<String> = try {
        logins.withLock {
            check(storage.version() == version) { "账号状态已变化，请重新登录" }
            val pending = obtain()
            val profile = info.verify(pending).getOrThrow()
            currentCoroutineContext().ensureActive()
            val session = storage.activate(version, pending.value, profile.userId)
            try {
                accounts.remember(profile)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // The credential is already persisted. A missing account card can be restored later.
                android.util.Log.w("LoginSync", "账号已登录，保存本地资料失败")
            }
            check(storage.isCurrent(session)) { "当前账号已切换" }
            Result.success(profile.userId)
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        Result.failure(failure)
    }
}
