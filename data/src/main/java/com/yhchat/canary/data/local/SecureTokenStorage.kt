package com.yhchat.canary.data.local

import android.content.Context
import android.content.SharedPreferences
import com.yhchat.canary.data.core.session.AccountSession
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/**
 * 安全的Token存储管理器
 * 使用EncryptedSharedPreferences替代SQLCipher，体积更小，安全性同样高
 */
class SecureTokenStorage(context: Context) {
    private val appContext = context.applicationContext
    
    companion object {
        private const val PREFS_NAME = "yhchat_secure_tokens"
        private const val KEY_USER_TOKEN = "user_token"
        private const val KEY_USER_ID = "user_id"
        private const val KEY_LAST_LOGIN_TIME = "last_login_time"
        private const val KEY_LEGACY_DISABLED = "legacy_login_disabled"

        /** Installed by the application; data does not depend on its plugin runtime. */
        @Volatile
        var onAccountChanged: (Context) -> Unit = {}

        @Volatile
        private var INSTANCE: SecureTokenStorage? = null

        fun getInstance(context: Context): SecureTokenStorage {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: SecureTokenStorage(context.applicationContext).also { INSTANCE = it }
            }
        }
    }
    
    private val encryptedPrefs: SharedPreferences
    private val isEncrypted: Boolean

    @Volatile
    private var memoryUserId: String? = null
    @Volatile
    private var memoryUserToken: String? = null
    private var sessionVersion = 0L

    // Capture identity and credentials under the same lock used by sign-in and sign-out.
    @Synchronized
    internal fun session(expectedUserId: String?): AccountSession {
        val id = memoryUserId?.takeIf { it.isNotBlank() } ?: error("未登录")
        check(expectedUserId == null || expectedUserId == id) { "当前账号已切换" }
        val credential = memoryUserToken?.takeIf { it.isNotBlank() } ?: error("未登录")
        return AccountSession(id, credential, sessionVersion)
    }

    @Synchronized
    internal fun isCurrent(session: AccountSession): Boolean =
        session.version == sessionVersion && session.userId == memoryUserId && session.token == memoryUserToken

    @Synchronized
    internal fun version(): Long = sessionVersion

    // A signed-out installation must not silently sign in from an old default database.
    @Synchronized
    internal fun canRestoreLegacy(): Boolean = !encryptedPrefs.getBoolean(KEY_LEGACY_DISABLED, false)

    @Synchronized
    internal fun clearTokensIfCurrent(session: AccountSession): Boolean {
        if (!isCurrent(session)) return false
        clearTokens()
        return true
    }

    // A login started before logout or a switch must not replace the newer session.
    @Synchronized
    internal fun activate(version: Long, token: String, userId: String): AccountSession {
        check(sessionVersion == version) { "账号状态已变化，请重新登录" }
        require(token.isNotBlank() && userId.isNotBlank())
        saveUserToken(token, userId)
        return session(userId)
    }
    
    init {
        var encrypted = false
        encryptedPrefs = try {
            // 创建或获取主密钥
            val masterKey = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            
            // 创建加密的SharedPreferences
            encrypted = true
            EncryptedSharedPreferences.create(
                context,
                PREFS_NAME,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        } catch (e: Throwable) {
            // 如果创建加密SharedPreferences失败，回退到普通SharedPreferences
            // 这种情况通常发生在较老的设备上（如Android 6.0/7.0或某些定制ROM）
            android.util.Log.w("SecureTokenStorage", "加密SharedPreferences创建失败，回退到普通存储: ${e.message}")
            encrypted = false
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        }
        isEncrypted = encrypted

        // 预热内存缓存，避免后续每次读取产生昂贵的硬件密钥加解密
        memoryUserId = encryptedPrefs.getString(KEY_USER_ID, null)
        memoryUserToken = encryptedPrefs.getString(KEY_USER_TOKEN, null)
    }
    
    /**
     * 保存指定用户的Token
     */
    fun saveAccountToken(userId: String, token: String) {
        encryptedPrefs.edit()
            .putString("token_$userId", token)
            .apply()
    }

    /**
     * 获取指定用户的Token
     */
    fun getAccountToken(userId: String): String? {
        return encryptedPrefs.getString("token_$userId", null)
    }

    /**
     * 删除指定用户的Token
     */
    fun removeAccountToken(userId: String) {
        encryptedPrefs.edit()
            .remove("token_$userId")
            .apply()
    }

    /**
     * 保存用户Token
     */
    @Synchronized
    fun saveUserToken(token: String, userId: String) {
        val previousId = getUserId()
        if (previousId != userId || token != memoryUserToken) sessionVersion++
        memoryUserToken = token
        memoryUserId = userId
        encryptedPrefs.edit()
            .putString(KEY_USER_TOKEN, token)
            .putString(KEY_USER_ID, userId)
            .putLong(KEY_LAST_LOGIN_TIME, System.currentTimeMillis())
            .apply()
        
        // 同时保存到账户列表Token中
        if (userId.isNotEmpty()) {
            saveAccountToken(userId, token)
        }
        if (previousId != userId) onAccountChanged(appContext)
    }
    
    /**
     * 获取用户Token
     */
    @Synchronized
    fun getUserToken(): String? {
        return memoryUserToken ?: encryptedPrefs.getString(KEY_USER_TOKEN, null)?.also { memoryUserToken = it }
    }
    
    /**
     * 获取用户ID
     */
    @Synchronized
    fun getUserId(): String? {
        return memoryUserId ?: encryptedPrefs.getString(KEY_USER_ID, null)?.also { memoryUserId = it }
    }
    
    /**
     * 获取最后登录时间
     */
    fun getLastLoginTime(): Long {
        return encryptedPrefs.getLong(KEY_LAST_LOGIN_TIME, 0L)
    }
    
    /**
     * 检查Token是否存在
     */
    fun hasValidToken(): Boolean {
        val token = getUserToken()
        return !token.isNullOrEmpty()
    }
    
    /**
     * 清除所有Token数据
     */
    @Synchronized
    fun clearTokens() {
        encryptedPrefs.edit()
            .putBoolean(KEY_LEGACY_DISABLED, true)
            .remove(KEY_USER_TOKEN)
            .remove(KEY_USER_ID)
            .remove(KEY_LAST_LOGIN_TIME)
            .apply()
        sessionVersion++
        memoryUserId = null
        memoryUserToken = null
        onAccountChanged(appContext)
    }
    
    /**
     * 清除所有数据
     */
    @Synchronized
    fun clearAll() {
        sessionVersion++
        memoryUserId = null
        memoryUserToken = null
        encryptedPrefs.edit().clear().apply()
        onAccountChanged(appContext)
    }
}
