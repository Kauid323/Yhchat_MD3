package com.yhchat.canary.data.translation

import android.content.Context
import android.content.SharedPreferences
import dev.spght.encryptedprefs.EncryptedSharedPreferences
import dev.spght.encryptedprefs.MasterKey
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.local.SecureTokenStorage
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Only explicitly sanitized failures may reach the UI. */
internal class TranslationFailure(message: String) : Exception(message)

/** Keep credentials out of public models and generated data-class methods. */
internal class TranslationSnapshot(val config: TranslationConfig, private val keys: Map<String, String>) {
    fun keyFor(provider: TranslationProvider, replacement: String? = null): String {
        if (replacement != null) {
            if (replacement.any { it !in '!'..'~' }) throw TranslationFailure("密钥只能包含可见 ASCII 字符")
            return replacement
        }
        val saved = keys[provider.id]?.takeIf { it.isNotEmpty() } ?: return ""
        if (config.providers.none { it.id == provider.id && it.baseUrl == provider.baseUrl.trim() }) {
            throw TranslationFailure("地址已更改，请重新输入或明确清除密钥")
        }
        return saved
    }

    // Explicit field names keep the encrypted format stable across minified builds.
    fun encode(): String = JsonObject().apply {
        addProperty("language", config.targetLanguage)
        add("providers", JsonArray().apply {
            for (p in config.providers) add(JsonObject().apply {
                addProperty("id", p.id)
                addProperty("name", p.name)
                addProperty("url", p.baseUrl)
                addProperty("protocol", p.protocol.name)
                addProperty("model", p.model)
                add("models", JsonArray().apply { p.models.forEach { add(it) } })
                addProperty("enabled", p.enabled)
                addProperty("key", keys.getValue(p.id))
            })
        })
    }.toString()
}

/** Unscoped: an editor and each client remain pinned to their original login. */
class TranslationStore @Inject constructor(
    @ApplicationContext private val context: Context,
    internal val owner: SessionOwner
) {
    private companion object {
        val lock = Any()
        var encrypted: SharedPreferences? = null
    }

    // Only called under lock, on IO. Never open a plaintext fallback on keystore failure.
    private fun preferences(): SharedPreferences = encrypted ?: EncryptedSharedPreferences.create(
        context, "yhchat_translation",
        MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
    ).also { encrypted = it }

    internal fun account(): String = owner.currentUserId()
        ?: throw TranslationFailure("登录状态已变化，请重新打开页面")

    internal suspend fun <T> checked(fallback: String, block: suspend () -> T): Result<T> = try {
        val value = withContext(Dispatchers.IO) {
            account()
            block()
        }
        // Check again on the caller's dispatcher, after any queued UI-thread handoff.
        currentCoroutineContext().ensureActive()
        account()
        Result.success(value)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        currentCoroutineContext().ensureActive()
        Result.failure(failure as? TranslationFailure ?: TranslationFailure(fallback))
    }

    internal fun snapshot(): TranslationSnapshot = synchronized(lock) {
        val raw = preferences().getString("account:${account()}", null)
            ?: return@synchronized TranslationSnapshot(TranslationConfig(), emptyMap())
        val root = JsonParser.parseString(raw).asJsonObject
        val keys = mutableMapOf<String, String>()
        val providers = checkNotNull(root.getAsJsonArray("providers")).map { entry ->
            val p = entry.asJsonObject
            fun field(name: String) = checkNotNull(p.string(name))
            val id = field("id")
            val key = field("key")
            keys[id] = key
            TranslationProvider(
                id, field("name"), field("url"), TranslationProtocol.valueOf(field("protocol")),
                checkNotNull(p.getAsJsonArray("models")).map { it.asString }, field("model"),
                checkNotNull(p["enabled"]).asBoolean, key.isNotEmpty()
            )
        }
        TranslationSnapshot(TranslationConfig(providers, checkNotNull(root.string("language"))), keys)
    }

    suspend fun load(): Result<TranslationConfig> = checked("无法读取加密翻译设置") { snapshot().config }

    suspend fun save(
        config: TranslationConfig,
        providerId: String? = null,
        apiKey: String? = null
    ): Result<TranslationConfig> = checked("无法加密保存翻译设置") {
        val coroutine = currentCoroutineContext()
        synchronized(lock) {
            val previous = snapshot()
            val keys = mutableMapOf<String, String>()
            if (config.targetLanguage.isBlank()) throw TranslationFailure("请填写目标语言")
            val providers = config.providers.map { p ->
                if (p.id.isBlank() || p.id in keys) throw TranslationFailure("供应商标识为空或重复")
                if (p.name.isBlank()) throw TranslationFailure("请填写供应商名称")
                translationBase(p.baseUrl)
                val key = previous.keyFor(p, if (p.id == providerId) apiKey else null)
                keys[p.id] = key
                p.copy(
                    name = p.name.trim(), baseUrl = p.baseUrl.trim(), model = p.model.trim(),
                    models = p.models.map { it.trim() }.filter { it.isNotEmpty() }.distinct(),
                    hasApiKey = key.isNotEmpty()
                )
            }
            if (apiKey != null && (providerId == null || providerId !in keys)) {
                throw TranslationFailure("未找到要更新密钥的供应商")
            }
            val updated = TranslationConfig(providers, config.targetLanguage.trim())
            // Replacing one per-user record also removes keys for deleted providers.
            val encoded = TranslationSnapshot(updated, keys).encode()
            val edit = preferences().edit().putString("account:${account()}", encoded)
            // Check and commit under the same monitor as login/logout.
            synchronized(SecureTokenStorage.getInstance(context)) {
                coroutine.ensureActive()
                account()
                check(edit.commit())
            }
            updated
        }
    }
}
