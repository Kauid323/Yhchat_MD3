package com.yhchat.canary.ui.settings

import android.content.Context
import android.content.Intent
import android.os.Bundle
import com.yhchat.canary.ui.base.TransitionActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Science
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.yhchat.canary.ui.theme.YhchatCanaryTheme

/**
 * HTML设置Activity
 */
class HtmlSettingsActivity : TransitionActivity() {
    
    companion object {
        fun start(context: Context) {
            val intent = Intent(context, HtmlSettingsActivity::class.java)
            context.startActivity(intent)
        }
    }
    
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        com.yhchat.canary.ui.base.SystemBarUtils.setupTransparentSystemBars(this)
        
        setContent {
            YhchatCanaryTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    SettingsHighlightProvider(
                        intent.getStringExtra(SettingsHighlightExtra),
                        intent.getStringExtra(SettingsHighlightSectionExtra)
                    ) {
                        HtmlSettingsScreen(onBackClick = { finish() })
                    }
                }
            }
        }
    }
}

/**
 * HTML设置界面
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HtmlSettingsScreen(
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember { 
        context.getSharedPreferences("html_settings", Context.MODE_PRIVATE) 
    }
    
    // 设置状态
    var enableJavaScript by remember { 
        mutableStateOf(prefs.getBoolean("enable_javascript", true)) 
    }
    var allowZoom by remember { 
        mutableStateOf(prefs.getBoolean("allow_zoom", true)) 
    }
    var loadImages by remember { 
        mutableStateOf(prefs.getBoolean("load_images", true)) 
    }
    var cacheMode by remember { 
        mutableStateOf(prefs.getInt("cache_mode", 0)) 
    }
    var userAgent by remember { 
        mutableStateOf(prefs.getString("user_agent", "default") ?: "default") 
    }
    
    // 缓存模式选项
    val cacheModeOptions = listOf(
        "默认缓存" to 0,
        "无缓存" to 1,
        "仅缓存" to 2,
        "缓存优先" to 3
    )
    
    // User Agent选项
    val userAgentOptions = listOf(
        "默认" to "default",
        "桌面版Chrome" to "desktop_chrome",
        "移动版Chrome" to "mobile_chrome",
        "iOS Safari" to "ios_safari"
    )
    
    // 保存设置函数
    fun saveSettings() {
        prefs.edit()
            .putBoolean("enable_javascript", enableJavaScript)
            .putBoolean("allow_zoom", allowZoom)
            .putBoolean("load_images", loadImages)
            .putInt("cache_mode", cacheMode)
            .putString("user_agent", userAgent)
            .apply()
    }
    
    Column(
        modifier = modifier.fillMaxSize()
    ) {
        TopAppBar(
            title = {
                Text(
                    text = "HTML设置",
                    fontWeight = FontWeight.SemiBold
                )
            },
            navigationIcon = {
                IconButton(onClick = onBackClick) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "返回"
                    )
                }
            },
            actions = {
                TextButton(
                    onClick = {
                        // 重置
                        enableJavaScript = true
                        allowZoom = true
                        loadImages = true
                        cacheMode = 0
                        userAgent = "default"
                        saveSettings()
                    }
                ) {
                    Text("重置")
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.background,
                scrolledContainerColor = MaterialTheme.colorScheme.background
            )
        )
        
        Column(
            modifier = Modifier.fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            androidx.compose.runtime.key("renderer_test") {
                HtmlSettingsCard(title = "渲染器测试", content = {
                    HtmlRendererTestSettingItem()
                })
            }

            // 基本设置
            androidx.compose.runtime.key("basic") {
                HtmlSettingsCard(
                    title = "基本设置",
                    content = {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                         ) {
                            // JavaScript设置
                            Row(
                                modifier = Modifier.fillMaxWidth().settingsSearchHighlight("启用JavaScript"),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "启用JavaScript",
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                    Text(
                                        text = "允许网页运行JavaScript代码",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = enableJavaScript,
                                    onCheckedChange = { 
                                        enableJavaScript = it
                                        saveSettings()
                                    }
                                )
                            }
                            
                            HorizontalDivider()
                            
                            // 缩放设置
                            Row(
                                modifier = Modifier.fillMaxWidth().settingsSearchHighlight("允许缩放"),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "允许缩放",
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                    Text(
                                        text = "允许手势缩放网页内容",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = allowZoom,
                                    onCheckedChange = { 
                                        allowZoom = it
                                        saveSettings()
                                    }
                                )
                            }
                            
                            HorizontalDivider()
                            
                            // 图片加载设置
                            Row(
                                modifier = Modifier.fillMaxWidth().settingsSearchHighlight("加载图片"),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "加载图片",
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                    Text(
                                        text = "自动加载网页中的图片",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = loadImages,
                                    onCheckedChange = { 
                                        loadImages = it
                                        saveSettings()
                                    }
                                )
                            }
                        }
                    }
                )
            }
            
            // 高级设置
            androidx.compose.runtime.key("advanced") {
                HtmlSettingsCard(
                    title = "高级设置",
                    content = {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            // 缓存模式
                            Column(Modifier.fillMaxWidth().settingsSearchHighlight("缓存模式")) {
                                Text(
                                    text = "缓存模式",
                                    style = MaterialTheme.typography.titleSmall,
                                    modifier = Modifier.padding(bottom = 8.dp)
                                )
                                
                                cacheModeOptions.forEach { (label, value) ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        RadioButton(
                                            selected = cacheMode == value,
                                            onClick = { 
                                                cacheMode = value
                                                saveSettings()
                                            }
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = label,
                                            style = MaterialTheme.typography.bodyMedium
                                        )
                                    }
                                }
                            }
                            
                            HorizontalDivider()
                            
                            // User Agent
                            Column(Modifier.fillMaxWidth().settingsSearchHighlight("User Agent")) {
                                Text(
                                    text = "User Agent",
                                    style = MaterialTheme.typography.titleSmall,
                                    modifier = Modifier.padding(bottom = 8.dp)
                                )
                                
                                userAgentOptions.forEach { (label, value) ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        RadioButton(
                                            selected = userAgent == value,
                                            onClick = { 
                                                userAgent = value
                                                saveSettings()
                                            }
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = label,
                                            style = MaterialTheme.typography.bodyMedium
                                        )
                                    }
                                }
                            }
                        }
                    }
                )
            }
            
            // 说明信息
            androidx.compose.runtime.key("description") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                    )
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp)
                ) {
                    Text(
                            text = "设置说明",
                        style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                    )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                            text = "这些设置将影响应用内所有网页的显示效果\n" +
                                  "禁用JavaScript可能导致部分网页功能异常\n" +
                                  "修改缓存模式会影响页面加载速度\n" +
                                  "更改User Agent可能影响网站兼容性",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

/** 两个设置入口共用输入弹窗，输入仅保留在本次页面内存中。 */
@Composable
internal fun HtmlRendererTestSettingItem(modifier: Modifier = Modifier) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var showDialog by remember { mutableStateOf(false) }
    var urlInput by remember { mutableStateOf("") }
    var htmlInput by remember { mutableStateOf("") }
    var inputIsUrl by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    Column(modifier = modifier) {
        SettingsItemCell(
            icon = Icons.Default.Science,
            title = "HTML 渲染器测试",
            subtitle = "输入网页链接或 HTML，测试原生渲染效果",
            onClick = {
                error = null
                showDialog = true
            }
        )
    }
    if (showDialog) {
        AlertDialog(
            onDismissRequest = { showDialog = false },
            title = { Text("HTML 渲染器测试") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    androidx.compose.foundation.layout.Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        androidx.compose.material3.FilterChip(
                            selected = inputIsUrl,
                            onClick = { inputIsUrl = true; error = null },
                            label = { Text("输入网址") }
                        )
                        androidx.compose.material3.FilterChip(
                            selected = !inputIsUrl,
                            onClick = { inputIsUrl = false; error = null },
                            label = { Text("输入 HTML 文本") }
                        )
                    }
                    Text(
                        if (inputIsUrl) "按完整 HTTP(S) 地址加载网页，服务器跳转会记录在页面日志中。"
                        else "直接渲染粘贴的 HTML 文本。",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    OutlinedTextField(
                        value = if (inputIsUrl) urlInput else htmlInput,
                        onValueChange = {
                            if (it.length <= HtmlRendererTestMaxInputLength) {
                                if (inputIsUrl) urlInput = it else htmlInput = it
                                error = null
                            } else {
                                error = "输入最多支持 128,000 个字符"
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text(if (inputIsUrl) "网址" else "HTML 文本") },
                        singleLine = inputIsUrl,
                        minLines = if (inputIsUrl) 1 else 3,
                        maxLines = if (inputIsUrl) 1 else 8,
                        isError = error != null,
                        supportingText = { Text(error ?: if (inputIsUrl) "包含完整路径，例如 https://yhchat.com/c/p/10778" else "支持最多 128,000 个字符") }
                    )
                    if (inputIsUrl) TextButton(onClick = {
                        urlInput = HtmlRendererTestExampleUrl
                        error = null
                    }) { Text("填入测试链接：战双帕弥什 Wiki") }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val value = if (inputIsUrl) urlInput.trim() else htmlInput
                    when {
                        value.isBlank() -> error = if (inputIsUrl) "请输入网址" else "请输入 HTML 文本"
                        value.length > HtmlRendererTestMaxInputLength -> error = "输入最多支持 128,000 个字符"
                        else -> {
                            try {
                                if (inputIsUrl) {
                                    com.yhchat.canary.ui.webview.WebViewActivity.startHtmlRendererTestUrl(context, value)
                                } else {
                                    com.yhchat.canary.ui.webview.WebViewActivity.startHtmlRendererTestHtml(context, value)
                                }
                                showDialog = false
                            } catch (failure: IllegalArgumentException) {
                                error = failure.message ?: "输入格式不正确"
                            } catch (_: Exception) {
                                error = "无法打开 HTML 渲染器测试，请重试"
                            }
                        }
                    }
                }) { Text("开始测试") }
            },
            dismissButton = {
                TextButton(onClick = { showDialog = false }) { Text("取消") }
            }
        )
    }
}

private const val HtmlRendererTestMaxInputLength = 128_000
private const val HtmlRendererTestExampleUrl = "https://wiki.biligame.com/zspms/%E9%A6%96%E9%A1%B5"

/**
 * HTML设置卡片组件
 */
@Composable
private fun HtmlSettingsCard(
    title: String,
    content: @Composable () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
            ) {
                Text(
                    text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 12.dp)
            )
            
            androidx.compose.runtime.CompositionLocalProvider(LocalSettingsHighlightSection provides title) {
                content()
            }
        }
    }
}
