package com.yhchat.canary.ui.settings

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.yhchat.canary.ui.chat.migrateChatBlurSettings
import com.yhchat.canary.ui.components.rememberBooleanPreference
import com.yhchat.canary.ui.components.rememberFloatPreference
import com.yhchat.canary.ui.components.rememberStringPreference

@Composable
internal fun ChatBlurSettingsGroup(context: Context) {
    val prefs = remember(context) {
        migrateChatBlurSettings(context)
        context.getSharedPreferences("layout_settings", Context.MODE_PRIVATE)
    }
    val global by rememberBooleanPreference("layout_settings", "chat_blur_enabled", true)
    val wallpaperOnly by rememberBooleanPreference("layout_settings", "blur_only_with_wallpaper", false)
    EffectSection("全局", "这里的开关只控制模糊，不影响纯色、颜色渐变或各区域已保存的设置。") {
        EffectSwitch("启用聊天界面模糊", global) { prefs.edit().putBoolean("chat_blur_enabled", it).apply() }
        EffectSwitch("仅有背景壁纸时模糊", wallpaperOnly, enabled = global) {
            prefs.edit().putBoolean("blur_only_with_wallpaper", it).apply()
        }
        if (!global) EffectHint("模糊已暂停。选择模糊背景的区域将使用主题底色。")
    }
    EffectSection("顶栏", "聊天标题、返回键所在的顶部区域。M3 纯色完全遮住后方内容，并跟随深浅主题。") {
        RegionBackground("顶栏背景", "chat_top_background_mode", "chat_top_blur", "top", global)
        GradientControls("顶栏", "chat_top", "chat_top_background_mode")
    }
    EffectSection("底部底板", "输入框、附件和表情面板下面的整块底板；不包含输入框自己的圆角背景。") {
        RegionBackground("底部底板背景", "input_background_mode", "input_background_blur", "input", global)
        GradientControls("底部", "input_background", "input_background_mode")
    }
    EffectSection("输入框圆角条", "文字输入框和两侧按钮共用的小圆角背景，独立于底部底板。") {
        val mode by rememberStringPreference("layout_settings", "input_pill_background_mode", "legacy")
        EffectChoices("输入框圆角条背景", mode, listOf("legacy" to "保持原设置", "solid" to "M3 纯色", "blur" to "普通模糊", "transparent" to "透明")) {
            prefs.edit().putString("input_pill_background_mode", it).apply()
        }
        if (mode == "legacy") {
            val blur by rememberBooleanPreference("layout_settings", "input_inner_blur_enabled", false)
            EffectSwitch("输入框内模糊", blur, global) { prefs.edit().putBoolean("input_inner_blur_enabled", it).apply() }
        }
        if (mode == "legacy" || mode == "blur") {
            PreferenceSlider("输入框圆角条不透明度", "input_pill_opacity", 0.8f)
            PreferenceSlider("输入框内模糊程度", "input_inner_blur_radius", 24f, 60f, global)
            if (mode == "legacy") AdvancedEffects { ChatBlurMapEditor("inner", "圆角条渐进模糊映射", global) }
        }
    }
    EffectSection("机器人看板", "群聊与单机器人聊天中的看板。普通模糊保持整块看板的模糊程度一致。") {
        RegionBackground("机器人看板背景", "group_board_background_mode", "group_board_blur", "group_board", global)
    }
    EffectSection("聊天壁纸", "这里只处理壁纸图片，不会模糊消息文字。普通模糊需要 Android 12+；壁纸渐进模糊需要 Android 13+。") {
        val enabled by rememberBooleanPreference("layout_settings", "chat_wallpaper_blur_enabled", false)
        val type by rememberStringPreference("layout_settings", "chat_wallpaper_blur_type", "progressive")
        EffectChoices("壁纸模糊", if (!enabled) "off" else type,
            listOf("off" to "关闭", "uniform" to "普通模糊", "progressive" to "渐进模糊")) {
            prefs.edit().putBoolean("chat_wallpaper_blur_enabled", it != "off")
                .putString("chat_wallpaper_blur_type", if (it == "off") type else it).apply()
        }
        if (enabled) {
            PreferenceSlider("壁纸模糊程度", "chat_wallpaper_blur_radius", 24f, 60f, global)
            if (type == "progressive") {
                val reverse by rememberBooleanPreference("layout_settings", "chat_wallpaper_blur_reverse", false)
                EffectSwitch("反转壁纸模糊方向", reverse, global) { prefs.edit().putBoolean("chat_wallpaper_blur_reverse", it).apply() }
                AdvancedEffects {
                    ChatBlurMapEditor("wallpaper", "壁纸渐进模糊映射", global)
                    val map = com.yhchat.canary.ui.chat.rememberChatBlurMap("wallpaper")
                    if (map.mode == "legacy") {
                        val start by rememberFloatPreference("layout_settings", "chat_background_blur_start", 0.65f)
                        val radius by rememberFloatPreference("layout_settings", "chat_wallpaper_blur_radius", 24f)
                        var preview by rememberSaveable { mutableStateOf(false) }
                        TextButton(onClick = { preview = true }, enabled = global,
                            modifier = Modifier.settingsSearchHighlight("壁纸模糊范围")) { Text("预览并调整壁纸模糊范围") }
                        if (preview) ChatBlurPreviewDialog(start, radius, reverse,
                            onDismiss = { preview = false }, onSave = {
                                prefs.edit().putFloat("chat_background_blur_start", it).apply()
                                preview = false
                            })
                    }
                }
            }
        }
        val monet by rememberBooleanPreference("layout_settings", "chat_wallpaper_monet_enabled", false)
        EffectSwitch("壁纸莫奈取色", monet) { prefs.edit().putBoolean("chat_wallpaper_monet_enabled", it).apply() }
        EffectHint("开启取色后，聊天界面的 M3 主题颜色随当前壁纸变化。")
    }
    EffectSection("壁纸上的文字", "调整直接显示在壁纸上的昵称、时间等标签，不影响气泡里的正文。") {
        val adaptive by rememberBooleanPreference("layout_settings", "chat_wallpaper_text_adaptive", true)
        val backing by rememberBooleanPreference("layout_settings", "chat_wallpaper_label_enabled", false)
        EffectSwitch("文字自适应壁纸", adaptive) { prefs.edit().putBoolean("chat_wallpaper_text_adaptive", it).apply() }
        if (adaptive) PreferenceSlider("文字自适应强度", "chat_wallpaper_text_strength", 1f)
        EffectSwitch("壁纸文字衬底", backing) { prefs.edit().putBoolean("chat_wallpaper_label_enabled", it).apply() }
        if (backing) PreferenceSlider("文字衬底不透明度", "chat_wallpaper_label_opacity", 0.3f)
    }
}

@Composable
private fun RegionBackground(title: String, modeKey: String, blurPrefix: String, mapTarget: String, global: Boolean) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("layout_settings", Context.MODE_PRIVATE) }
    val mode by rememberStringPreference("layout_settings", modeKey, "legacy")
    val oldEnabled by rememberBooleanPreference("layout_settings", "${blurPrefix}_enabled", false)
    val type by rememberStringPreference("layout_settings", "${blurPrefix}_type", if (mapTarget == "input") "uniform" else "progressive")
    EffectChoices(title, mode, listOf("legacy" to "保持原设置", "solid" to "M3 纯色", "transparent" to "透明", "blur" to "普通模糊", "progressive" to "渐进模糊")) {
        prefs.edit().putString(modeKey, it).apply()
    }
    if (mode == "legacy") {
        EffectHint("保持升级前的外观。选择一种背景样式即可使用新的独立设置。")
        EffectChoices("原有模糊", if (!oldEnabled) "off" else type, listOf("off" to "关闭", "uniform" to "普通", "progressive" to "渐进")) {
            prefs.edit().putBoolean("${blurPrefix}_enabled", it != "off")
                .putString("${blurPrefix}_type", if (it == "off") type else it).apply()
        }
    }
    val blurred = mode == "blur" || mode == "progressive" || (mode == "legacy" && oldEnabled)
    val progressive = mode == "progressive" || (mode == "legacy" && oldEnabled && type == "progressive")
    if (blurred) PreferenceSlider("${title.removeSuffix("背景")}模糊程度", "${blurPrefix}_radius", 24f, 60f, global)
    if (progressive) {
        val reverseKey = "${blurPrefix}_reverse"
        val reverse by rememberBooleanPreference("layout_settings", reverseKey, false)
        EffectSwitch("反转模糊方向", reverse, global) { prefs.edit().putBoolean(reverseKey, it).apply() }
        AdvancedEffects { ChatBlurMapEditor(mapTarget, when (mapTarget) {
            "top" -> "顶栏渐进模糊映射"
            "input" -> "输入区渐进模糊映射"
            else -> "群看板渐进模糊映射"
        }, global) }
    }
}

@Composable
private fun GradientControls(label: String, prefix: String, modeKey: String) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("layout_settings", Context.MODE_PRIVATE) }
    val mode by rememberStringPreference("layout_settings", modeKey, "legacy")
    if (mode == "solid") {
        EffectHint("M3 纯色使用不透明的主题底色；切换其他背景样式后可设置颜色渐变。")
        return
    }
    val enabled by rememberBooleanPreference("layout_settings", "${prefix}_gradient_enabled", true)
    val custom by rememberBooleanPreference("layout_settings", "${prefix}_gradient_custom_color_enabled", false)
    EffectSwitch("${label}背景渐变", enabled) { prefs.edit().putBoolean("${prefix}_gradient_enabled", it).apply() }
    if (enabled) {
        PreferenceSlider("${label}背景渐变强度", "${prefix}_gradient_strength", 1f)
        EffectSwitch("${label}自定义渐变颜色", custom) { prefs.edit().putBoolean("${prefix}_gradient_custom_color_enabled", it).apply() }
        if (custom) GradientColorSetting("${label}渐变颜色", "${prefix}_gradient_color")
        else EffectHint("颜色自动跟随主题或壁纸明暗。开启自定义可选择任意颜色。")
    }
}

@Composable
internal fun EffectSection(title: String, description: String, content: @Composable ColumnScope.() -> Unit) {
    CompositionLocalProvider(LocalSettingsHighlightSection provides title) {
        Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                EffectHint(description)
                content()
            }
        }
    }
}

@Composable
internal fun EffectHint(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
internal fun EffectSwitch(title: String, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().settingsSearchHighlight(title), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EffectChoices(title: String, value: String, options: List<Pair<String, String>>, onChange: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().settingsSearchHighlight(title)) {
        Text(title, style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { (key, label) -> FilterChip(selected = value == key, onClick = { onChange(key) }, label = { Text(label) }) }
        }
    }
}

@Composable
private fun PreferenceSlider(title: String, key: String, fallback: Float, max: Float = 1f, enabled: Boolean = true) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("layout_settings", Context.MODE_PRIVATE) }
    val stored by rememberFloatPreference("layout_settings", key, fallback)
    val value = if (stored.isFinite()) stored.coerceIn(0f, max) else fallback
    var draft by remember(stored) { mutableStateOf(value) }
    Column(Modifier.fillMaxWidth().settingsSearchHighlight(title)) {
        Text("$title · ${(draft / max * 100).toInt()}%", style = MaterialTheme.typography.labelLarge)
        Slider(value = draft, onValueChange = { draft = it }, onValueChangeFinished = {
            prefs.edit().putFloat(key, draft).apply()
        }, valueRange = 0f..max, enabled = enabled)
    }
}

@Composable
private fun AdvancedEffects(content: @Composable ColumnScope.() -> Unit) {
    val target = LocalSettingsHighlightTarget.current
    val section = LocalSettingsHighlightSection.current
    val reveal = target != null && (target.section == null || target.section == section)
    var expanded by rememberSaveable(reveal) { mutableStateOf(reveal) }
    TextButton(onClick = { expanded = !expanded }, contentPadding = PaddingValues(horizontal = 0.dp)) {
        Text(if (expanded) "收起高级设置" else "高级：自定义模糊分布")
    }
    if (expanded) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        EffectHint("映射决定哪些位置清晰、哪些位置模糊。默认即可使用；需要特殊方向或形状时再调整。")
        content()
    }
}
