package com.yhchat.canary.ui.settings

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BlurOn
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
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
    val inputEnabled by rememberBooleanPreference("layout_settings", "input_background_blur_enabled", false)
    val inputInnerEnabled by rememberBooleanPreference("layout_settings", "input_inner_blur_enabled", false)
    val inputType by rememberStringPreference("layout_settings", "input_background_blur_type", "uniform")
    val inputRadius by rememberFloatPreference("layout_settings", "input_background_blur_radius", 24f)
    val pillOpacity by rememberFloatPreference("layout_settings", "input_pill_opacity", 0.8f)
    val inputInnerRadius by rememberFloatPreference("layout_settings", "input_inner_blur_radius", 24f)
    val wallpaperEnabled by rememberBooleanPreference("layout_settings", "chat_wallpaper_blur_enabled", false)
    val wallpaperType by rememberStringPreference("layout_settings", "chat_wallpaper_blur_type", "progressive")
    val wallpaperRadius by rememberFloatPreference("layout_settings", "chat_wallpaper_blur_radius", 24f)
    val start by rememberFloatPreference("layout_settings", "chat_background_blur_start", 0.65f)
    val reverse by rememberBooleanPreference("layout_settings", "chat_wallpaper_blur_reverse", false)
    val topEnabled by rememberBooleanPreference("layout_settings", "chat_top_blur_enabled", false)
    val topType by rememberStringPreference("layout_settings", "chat_top_blur_type", "progressive")
    val topRadius by rememberFloatPreference("layout_settings", "chat_top_blur_radius", 24f)
    val topReverse by rememberBooleanPreference("layout_settings", "chat_top_blur_reverse", false)
    val groupBoardEnabled by rememberBooleanPreference("layout_settings", "group_board_blur_enabled", false)
    val groupBoardType by rememberStringPreference("layout_settings", "group_board_blur_type", "progressive")
    val groupBoardRadius by rememberFloatPreference("layout_settings", "group_board_blur_radius", 24f)
    val groupBoardReverse by rememberBooleanPreference("layout_settings", "group_board_blur_reverse", false)
    val chatBlurEnabled by rememberBooleanPreference("layout_settings", "chat_blur_enabled", true)
    val blurOnlyWithWallpaper by rememberBooleanPreference("layout_settings", "blur_only_with_wallpaper", false)
    val monet by rememberBooleanPreference("layout_settings", "chat_wallpaper_monet_enabled", false)
    val topGradient by rememberBooleanPreference("layout_settings", "chat_top_gradient_enabled", true)
    val topStrength by rememberFloatPreference("layout_settings", "chat_top_gradient_strength", 1f)
    val inputGradient by rememberBooleanPreference("layout_settings", "input_background_gradient_enabled", true)
    val inputStrength by rememberFloatPreference("layout_settings", "input_background_gradient_strength", 1f)
    val textAdaptive by rememberBooleanPreference("layout_settings", "chat_wallpaper_text_adaptive", true)
    val textStrength by rememberFloatPreference("layout_settings", "chat_wallpaper_text_strength", 1f)
    val labelEnabled by rememberBooleanPreference("layout_settings", "chat_wallpaper_label_enabled", false)
    val labelOpacity by rememberFloatPreference("layout_settings", "chat_wallpaper_label_opacity", 0.3f)
    val wallpaperMap = com.yhchat.canary.ui.chat.rememberChatBlurMap("wallpaper")
    var showRange by rememberSaveable { mutableStateOf(false) }

    SettingsGroup(title = "聊天界面 - 背景渐变", items = listOf(
        {
            SettingsSwitchItem(Icons.Default.Palette, "顶栏背景渐变",
                "与模糊独立；关闭后恢复普通 Material 3 背景", topGradient,
                { prefs.edit().putBoolean("chat_top_gradient_enabled", it).apply() })
        },
        {
            ChatEffectStrengthSetting("顶栏背景渐变强度", topStrength, topGradient) {
                prefs.edit().putFloat("chat_top_gradient_strength", it).apply()
            }
        },
        {
            SettingsSwitchItem(Icons.Default.Palette, "输入框背景渐变",
                "调节底部整块底板。关闭渐变和背景模糊后，底板完全透明。", inputGradient,
                { prefs.edit().putBoolean("input_background_gradient_enabled", it).apply() })
        },
        {
            ChatEffectStrengthSetting("输入框背景渐变强度", inputStrength, inputGradient) {
                prefs.edit().putFloat("input_background_gradient_strength", it).apply()
            }
        }
    ))
    SettingsGroup(title = "聊天界面 - 壁纸文字", items = listOf(
        {
            SettingsSwitchItem(Icons.Default.Palette, "文字自适应壁纸",
                "按壁纸色调和明暗调整昵称、时间等文字。0% 使用主题文字色，100% 使用壁纸适配色。", textAdaptive,
                { prefs.edit().putBoolean("chat_wallpaper_text_adaptive", it).apply() })
        },
        {
            ChatEffectStrengthSetting("文字自适应强度", textStrength, textAdaptive) {
                prefs.edit().putFloat("chat_wallpaper_text_strength", it).apply()
            }
        },
        {
            SettingsSwitchItem(Icons.Default.Palette, "壁纸文字衬底",
                "为昵称、时间等壁纸上的标签添加衬底，与文字自适应独立", labelEnabled,
                { prefs.edit().putBoolean("chat_wallpaper_label_enabled", it).apply() })
        },
        {
            ChatEffectStrengthSetting("文字衬底不透明度", labelOpacity, labelEnabled, fallback = 0.3f) {
                prefs.edit().putFloat("chat_wallpaper_label_opacity", it).apply()
            }
        }
    ))

    SettingsGroup(title = "聊天界面 - 全局模糊", items = listOf(
        {
            SettingsSwitchItem(Icons.Default.BlurOn, "启用聊天界面模糊",
                "总开关：关闭后，壁纸、输入区、顶栏和群看板的所有模糊效果都会关闭；各区域开关的保存状态不变。", chatBlurEnabled,
                { prefs.edit().putBoolean("chat_blur_enabled", it).apply() })
        },
        {
            SettingsSwitchItem(Icons.Default.BlurOn, "仅有背景壁纸时模糊",
                "开启后，没有聊天背景壁纸时不启用输入区、顶栏和群看板模糊。", blurOnlyWithWallpaper,
                { prefs.edit().putBoolean("blur_only_with_wallpaper", it).apply() },
                enabled = chatBlurEnabled)
        }
    ))

    SettingsGroup(title = "聊天界面 - 输入框模糊", items = listOf(
        {
            SettingsSwitchItem(Icons.Default.BlurOn, "输入框背景模糊",
                "模糊底部整块底板后方的内容", inputEnabled,
                { prefs.edit().putBoolean("input_background_blur_enabled", it).apply() })
        },
        {
            SettingsSwitchItem(Icons.Default.BlurOn, "输入框内模糊",
                "模糊输入框和两侧按钮共用的圆角条背景，文字和图标保持清晰",
                inputInnerEnabled,
                { prefs.edit().putBoolean("input_inner_blur_enabled", it).apply() })
        },
        {
            ChatEffectStrengthSetting("输入框圆角条不透明度", pillOpacity, true, fallback = 0.8f) {
                prefs.edit().putFloat("input_pill_opacity", it).apply()
            }
        },
        {
            BlurRadiusSetting("输入框内模糊程度", inputInnerRadius, inputInnerEnabled) {
                prefs.edit().putFloat("input_inner_blur_radius", it).apply()
            }
        },
        {
            SettingsSwitchItem(Icons.Default.BlurOn, "输入框渐变式模糊",
                if (inputType == "progressive") "按输入区的渐进映射调整模糊程度" else "输入区使用均匀模糊",
                inputType == "progressive",
                { prefs.edit().putString("input_background_blur_type", if (it) "progressive" else "uniform").apply() })
        },
        { ChatBlurMapEditor("inner", "圆角条渐进模糊映射", inputInnerEnabled) },
        { ChatBlurMapEditor("input", "输入区渐进模糊映射", inputEnabled && inputType == "progressive") },
        {
            BlurRadiusSetting("输入框模糊程度", inputRadius, inputEnabled) {
                prefs.edit().putFloat("input_background_blur_radius", it).apply()
            }
        }
    ))
    SettingsGroup(title = "聊天界面 - 顶栏模糊", items = listOf(
        {
            SettingsSwitchItem(Icons.Default.BlurOn, "顶栏背景模糊",
                "模糊顶栏后方的聊天内容；可选择均匀模糊或自定义渐变模糊", topEnabled,
                { prefs.edit().putBoolean("chat_top_blur_enabled", it).apply() })
        },
        {
            SettingsSwitchItem(Icons.Default.BlurOn, "顶栏渐变式模糊",
                "开启后使用顶栏自定义渐进映射；关闭时整个顶栏均匀模糊", topType == "progressive",
                { prefs.edit().putString("chat_top_blur_type", if (it) "progressive" else "uniform").apply() },
                enabled = topEnabled)
        },
        {
            SettingsSwitchItem(Icons.Default.BlurOn, "反转顶栏渐变方向",
                if (topReverse) "顶栏上方较清晰，向下逐渐模糊" else "顶栏上方较模糊，向下逐渐清晰",
                topReverse,
                { prefs.edit().putBoolean("chat_top_blur_reverse", it).apply() },
                enabled = topEnabled && topType == "progressive")
        },
        { ChatBlurMapEditor("top", "顶栏渐进模糊映射", topEnabled && topType == "progressive") },
        {
            BlurRadiusSetting("顶栏模糊程度", topRadius, topEnabled) {
                prefs.edit().putFloat("chat_top_blur_radius", it).apply()
            }
        }
    ))
    SettingsGroup(title = "聊天界面 - 群看板模糊", items = listOf(
        {
            SettingsSwitchItem(Icons.Default.BlurOn, "群看板背景模糊",
                "模糊群看板后方的聊天内容，文字和控件保持清晰", groupBoardEnabled,
                { prefs.edit().putBoolean("group_board_blur_enabled", it).apply() })
        },
        {
            SettingsSwitchItem(Icons.Default.BlurOn, "群看板渐变式模糊",
                "开启后使用群看板自定义渐进映射；关闭时整块看板均匀模糊",
                groupBoardType == "progressive",
                { prefs.edit().putString("group_board_blur_type", if (it) "progressive" else "uniform").apply() },
                enabled = groupBoardEnabled)
        },
        {
            SettingsSwitchItem(Icons.Default.BlurOn, "反转群看板渐变方向",
                if (groupBoardReverse) "看板上方较清晰，向下逐渐模糊" else "看板上方较模糊，向下逐渐清晰",
                groupBoardReverse,
                { prefs.edit().putBoolean("group_board_blur_reverse", it).apply() },
                enabled = groupBoardEnabled && groupBoardType == "progressive")
        },
        { ChatBlurMapEditor("group_board", "群看板渐进模糊映射", groupBoardEnabled && groupBoardType == "progressive") },
        {
            BlurRadiusSetting("群看板模糊程度", groupBoardRadius, groupBoardEnabled) {
                prefs.edit().putFloat("group_board_blur_radius", it).apply()
            }
        }
    ))
    SettingsGroup(title = "聊天界面 - 壁纸效果", items = listOf(
        {
            SettingsSwitchItem(Icons.Default.BlurOn, "壁纸模糊",
                "仅模糊壁纸：普通模式需 Android 12+，渐变模式需 Android 13+", wallpaperEnabled,
                { prefs.edit().putBoolean("chat_wallpaper_blur_enabled", it).apply() })
        },
        {
            SettingsSwitchItem(Icons.Default.BlurOn, "壁纸渐变式模糊",
                if (wallpaperType == "progressive") "按壁纸的渐进映射调整模糊程度" else "普通模糊：整张壁纸均匀模糊",
                wallpaperType == "progressive",
                { prefs.edit().putString("chat_wallpaper_blur_type", if (it) "progressive" else "uniform").apply() })
        },
        {
            SettingsSwitchItem(Icons.Default.BlurOn, "反转壁纸模糊方向",
                if (wallpaperMap.mode != "legacy") "翻转映射的清晰区域和模糊区域"
                else if (reverse) "分界线上方：向上越来越模糊" else "分界线下方：向下越来越模糊",
                reverse, { prefs.edit().putBoolean("chat_wallpaper_blur_reverse", it).apply() },
                enabled = wallpaperEnabled && wallpaperType == "progressive")
        },
        { ChatBlurMapEditor("wallpaper", "壁纸渐进模糊映射", wallpaperEnabled && wallpaperType == "progressive") },
        {
            TextButton(onClick = { showRange = true }, enabled = wallpaperEnabled && wallpaperType == "progressive" && wallpaperMap.mode == "legacy",
                modifier = Modifier.fillMaxWidth().settingsSearchHighlight("壁纸模糊范围")) {
                Text(if (wallpaperMap.mode == "legacy") "壁纸模糊范围 · 分界线 ${(start * 100).toInt()}%" else "模糊范围由壁纸渐进模糊映射控制")
            }
        },
        {
            BlurRadiusSetting("壁纸模糊程度", wallpaperRadius, wallpaperEnabled) {
                prefs.edit().putFloat("chat_wallpaper_blur_radius", it).apply()
            }
        },
        {
            SettingsSwitchItem(Icons.Default.Palette, "壁纸莫奈取色",
                "根据当前聊天壁纸生成聊天界面的动态配色", monet,
                { prefs.edit().putBoolean("chat_wallpaper_monet_enabled", it).apply() })
        }
    ))
    if (showRange) {
        ChatBlurPreviewDialog(
            initialStartFraction = start,
            blurRadius = wallpaperRadius,
            reverse = reverse,
            onDismiss = { showRange = false },
            onSave = { fraction ->
                prefs.edit().putFloat("chat_background_blur_start", fraction).apply()
                showRange = false
            }
        )
    }
}

@Composable
private fun ChatEffectStrengthSetting(
    title: String,
    value: Float,
    enabled: Boolean,
    fallback: Float = 1f,
    onChange: (Float) -> Unit
) {
    val safeValue = if (value.isFinite()) value.coerceIn(0f, 1f) else fallback
    Column(Modifier.fillMaxWidth().settingsSearchHighlight(title).padding(horizontal = 16.dp, vertical = 12.dp)) {
        Text("$title：${(safeValue * 100).toInt()}%", style = MaterialTheme.typography.bodyLarge)
        Slider(value = safeValue, onValueChange = onChange, valueRange = 0f..1f, enabled = enabled)
    }
}

@Composable
private fun BlurRadiusSetting(title: String, radius: Float, enabled: Boolean, onChange: (Float) -> Unit) {
    val safeRadius = if (radius.isFinite()) radius.coerceIn(0f, 60f) else 24f
    Column(Modifier.fillMaxWidth().settingsSearchHighlight(title).padding(horizontal = 16.dp, vertical = 12.dp)) {
        Text("$title：${(safeRadius / 60f * 100).toInt()}%", style = MaterialTheme.typography.bodyLarge)
        Slider(value = safeRadius, onValueChange = onChange, valueRange = 0f..60f, enabled = enabled)
    }
}
