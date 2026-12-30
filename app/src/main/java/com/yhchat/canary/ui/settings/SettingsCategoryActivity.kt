package com.yhchat.canary.ui.settings

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import com.yhchat.canary.MainActivity
import com.yhchat.canary.data.di.RepositoryFactory
import com.yhchat.canary.ui.base.BaseActivity
import com.yhchat.canary.ui.theme.YhchatCanaryTheme
import dagger.hilt.android.AndroidEntryPoint

enum class SettingsCategory(val title: String, val summary: String) {
    Appearance("外观与界面", "主题、布局、字体与个性化"),
    Chat("聊天与交互", "消息菜单、滑动操作与聊天动画"),
    Content("内容与文件", "内容显示、文件与外部分享"),
    Account("账户与安全", "账号切换、密码与登录设备"),
    Notifications("通知与推送", "消息通知、系统通知与外部推送"),
    Voice("语音与朗读", "文字转语音、朗读与已保存的语音"),
    Network("网络与性能", "WebSocket、省流量与内存清理"),
    Tools("工具与高级", "云湖工具、本地 API 与高级功能"),
    About("关于应用", "应用信息、版本与项目地址")
}

/** 各设置分类共享主题、仓库初始化与退出登录逻辑。 */
abstract class SettingsCategoryActivity : BaseActivity() {
    protected abstract val category: SettingsCategory

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val navigationRepository = RepositoryFactory.getNavigationRepository(this)
        val tokenRepository = RepositoryFactory.getTokenRepository(this)
        val accountRepository = RepositoryFactory.getAccountRepository(this)
        val initialHighlightTitle = intent.getStringExtra(SettingsHighlightExtra)
        val initialHighlightSection = intent.getStringExtra(SettingsHighlightSectionExtra)

        setContent {
            YhchatCanaryTheme {
                val settingsViewModel: SettingsViewModel = hiltViewModel()
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    SettingsScreen(
                        navigationRepository = navigationRepository,
                        tokenRepository = tokenRepository,
                        accountRepository = accountRepository,
                        onLogout = {
                            settingsViewModel.logout {
                                val mainIntent = Intent(this@SettingsCategoryActivity, MainActivity::class.java).apply {
                                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                                }
                                startActivity(mainIntent)
                                finish()
                            }
                        },
                        onBackClick = { finish() },
                        modifier = Modifier.fillMaxSize(),
                        category = category,
                        initialHighlightTitle = initialHighlightTitle,
                        initialHighlightSection = initialHighlightSection
                    )
                }
            }
        }
    }

    companion object {
        fun start(
            context: Context,
            category: SettingsCategory,
            highlightTitle: String? = null,
            highlightSection: String? = null
        ) {
            val activityClass = when (category) {
                SettingsCategory.Appearance -> AppearanceSettingsActivity::class.java
                SettingsCategory.Chat -> ChatInteractionSettingsActivity::class.java
                SettingsCategory.Content -> ContentSettingsActivity::class.java
                SettingsCategory.Account -> AccountSettingsActivity::class.java
                SettingsCategory.Notifications -> NotificationSettingsActivity::class.java
                SettingsCategory.Voice -> VoiceSettingsActivity::class.java
                SettingsCategory.Network -> NetworkSettingsActivity::class.java
                SettingsCategory.Tools -> ToolsSettingsActivity::class.java
                SettingsCategory.About -> AboutSettingsActivity::class.java
            }
            val intent = Intent(context, activityClass).apply {
                highlightTitle?.let { putExtra(SettingsHighlightExtra, it) }
                highlightSection?.let { putExtra(SettingsHighlightSectionExtra, it) }
                if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }
}

@AndroidEntryPoint
class AppearanceSettingsActivity : SettingsCategoryActivity() {
    override val category: SettingsCategory = SettingsCategory.Appearance
}

@AndroidEntryPoint
class ChatInteractionSettingsActivity : SettingsCategoryActivity() {
    override val category: SettingsCategory = SettingsCategory.Chat
}

@AndroidEntryPoint
class ContentSettingsActivity : SettingsCategoryActivity() {
    override val category: SettingsCategory = SettingsCategory.Content
}

@AndroidEntryPoint
class AccountSettingsActivity : SettingsCategoryActivity() {
    override val category: SettingsCategory = SettingsCategory.Account
}

@AndroidEntryPoint
class NotificationSettingsActivity : SettingsCategoryActivity() {
    override val category: SettingsCategory = SettingsCategory.Notifications
}

@AndroidEntryPoint
class VoiceSettingsActivity : SettingsCategoryActivity() {
    override val category: SettingsCategory = SettingsCategory.Voice
}

@AndroidEntryPoint
class NetworkSettingsActivity : SettingsCategoryActivity() {
    override val category: SettingsCategory = SettingsCategory.Network
}

@AndroidEntryPoint
class ToolsSettingsActivity : SettingsCategoryActivity() {
    override val category: SettingsCategory = SettingsCategory.Tools
}

@AndroidEntryPoint
class AboutSettingsActivity : SettingsCategoryActivity() {
    override val category: SettingsCategory = SettingsCategory.About
}
