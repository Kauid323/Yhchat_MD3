package com.yhchat.canary.plugin

import android.content.Context
import com.yhchat.canary.BuildConfig
import com.yhchat.canary.data.di.RepositoryFactory
import com.yhchat.canary.data.local.SecureTokenStorage
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Captured before an event enters the Lua queue, so account switches cannot reassign it. */
data class PluginAccountSnapshot(val id: String?) {
    companion object {
        fun capture(context: Context): PluginAccountSnapshot {
            val storage = SecureTokenStorage.getInstance(context)
            return PluginAccountSnapshot(storage.getUserId()?.takeIf { !storage.getUserToken().isNullOrBlank() })
        }
    }
}

/** Murexide's public script environment; account credentials are never exposed to Lua. */
class PluginContext(
    private val context: Context,
    private val pluginId: String,
    private val page: String? = null,
    private val event: String? = null,
    private val extras: Map<String, Any?> = emptyMap(),
    private val accountSnapshot: PluginAccountSnapshot? = null
) {
    fun toEnv(): LinkedHashMap<String, Any?> = linkedMapOf<String, Any?>().apply {
        put("event", event)
        put("page", page)
        put("plugin.id", pluginId)
        PluginManager.manifestById(pluginId)?.let {
            put("plugin.name", it.name)
            put("plugin.author", it.author)
            put("plugin.version", it.version)
        }
        put("network.online", PluginSystem.isNetworkOnline(context))
        put("ws.connected", PluginSystem.isWsConnected())
        val permissions = PluginSession.findPlugin(pluginId)?.manifest?.permissions.orEmpty()
        if ("all" in permissions || "readAccount" in permissions) {
            val id = (accountSnapshot ?: PluginAccountSnapshot.capture(context)).id
            put("account.loggedIn", !id.isNullOrBlank())
            if (!id.isNullOrBlank()) {
                val account = runCatching {
                    runBlocking { RepositoryFactory.getAccountRepository(context).getAllAccounts().first().firstOrNull { it.userId == id } }
                }.getOrNull()
                put("account.id", id)
                put("account.username", account?.name.orEmpty())
                put("account.avatar", account?.avatarUrl.orEmpty())
            }
        }
        val now = Date()
        put("time.now", now.time)
        for ((key, pattern) in listOf("date" to "yyyy-MM-dd", "time" to "HH:mm:ss", "datetime" to "yyyy-MM-dd HH:mm:ss")) {
            put("time.$key", SimpleDateFormat(pattern, Locale.getDefault()).format(now))
        }
        put("app.version", BuildConfig.VERSION_NAME)
        put("app.versionCode", BuildConfig.VERSION_CODE)
        put("app.package", context.packageName)
        extras.forEach { (key, value) -> put(key, value); put("extra.$key", value) }
        PluginSession.varsFor(pluginId).forEach { (key, value) -> put("var.$key", value) }
    }
}
