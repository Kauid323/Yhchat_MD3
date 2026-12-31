package com.yhchat.canary.data.store

import android.content.Context
import com.google.gson.Gson
import com.yhchat.canary.data.model.NavigationConfig
import com.yhchat.canary.data.model.NavigationItem
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** 主界面和所有设置页共享已应用的导航布局。未保存的编辑只留在各自的 ViewModel。 */
@Singleton
class NavigationStore @Inject constructor(@ApplicationContext context: Context) {
    // 历史版本中偏好文件和 JSON 键同名；保留设备级设置，切换账号时不重置。
    private val preferences = context.getSharedPreferences(KEY, Context.MODE_PRIVATE)
    private val gson = Gson()
    private val current = MutableStateFlow(restore())
    val navigationConfig: StateFlow<NavigationConfig> = current.asStateFlow()

    private fun restore(): NavigationConfig {
        val saved = try {
            val json = preferences.getString(KEY, null) ?: return NavigationConfig.getDefault()
            gson.fromJson(json, NavigationConfig::class.java)?.takeIf { config ->
                val ids = config.items.map { it.id }
                ids.none { it.isBlank() } && ids.distinct().size == ids.size && config.items.hasEntryPoint()
            }
        } catch (_: RuntimeException) {
            // 损坏或无法识别的偏好不自动覆盖，用户明确保存或重置后才写入。
            null
        } ?: return NavigationConfig.getDefault()

        val items = saved.items.map { item ->
            if (item.id == "community" && (item.name == "社群" || item.title == "社群")) {
                item.copy(name = "社区", title = "社区")
            } else item
        }
        if (items == saved.items) return saved
        return saved.copy(items = items).also(::persist)
    }

    private fun List<NavigationItem>.hasEntryPoint() = any {
        it.isVisible && (it.id == "conversation" || it.id == "profile")
    }

    private fun persist(config: NavigationConfig) {
        preferences.edit().putString(KEY, gson.toJson(config)).apply()
    }

    /** 顺序和可见性一次提交，避免主界面看到中间状态。 */
    @Synchronized
    fun applyLayout(items: List<NavigationItem>) {
        require(items.hasEntryPoint()) { "「会话」和「我的」至少保留一项" }
        val config = NavigationConfig(items.mapIndexed { order, item -> item.copy(order = order) })
        persist(config)
        current.value = config
    }

    fun resetToDefault() = applyLayout(NavigationConfig.getDefault().items)

    private companion object {
        const val KEY = "navigation_config"
    }
}
