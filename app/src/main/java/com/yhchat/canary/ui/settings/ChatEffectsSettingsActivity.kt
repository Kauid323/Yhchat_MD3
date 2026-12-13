package com.yhchat.canary.ui.settings

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material.icons.filled.Info
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.yhchat.canary.ui.base.TransitionActivity
import com.yhchat.canary.ui.theme.YhchatCanaryTheme

class ChatEffectsSettingsActivity : TransitionActivity() {
    companion object {
        fun start(context: Context) {
            context.startActivity(Intent(context, ChatEffectsSettingsActivity::class.java))
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        com.yhchat.canary.ui.base.SystemBarUtils.setupTransparentSystemBars(this)
        setContent {
            YhchatCanaryTheme {
                SettingsHighlightProvider(
                    intent.getStringExtra(SettingsHighlightExtra),
                    intent.getStringExtra(SettingsHighlightSectionExtra)
                ) {
                    ChatEffectsSettingsScreen { finish() }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChatEffectsSettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var showHelp by rememberSaveable { mutableStateOf(false) }
    Scaffold(topBar = {
        TopAppBar(title = { Text("聊天背景与模糊") }, navigationIcon = {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回") }
        }, actions = {
            IconButton(onClick = { showHelp = true }) { Icon(Icons.Default.Info, "背景效果说明") }
        })
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())
            .padding(top = 8.dp, bottom = 24.dp)) {
            ChatBlurSettingsGroup(context)
        }
    }
    if (showHelp) AlertDialog(onDismissRequest = { showHelp = false },
        title = { Text("背景效果说明") },
        text = { Text("M3 纯色：使用与聊天页面相同的不透明背景色，随深浅主题及聊天壁纸取色变化。\n\n普通模糊：整个区域的模糊程度相同。\n\n渐进模糊：从清晰平滑过渡到模糊，可在高级设置调整分布。\n\n背景渐变：颜色逐渐变透明，与模糊独立。顶栏和底部可分别选色。\n\n底部底板是输入区下面的整块背景；圆角条是输入框与两侧按钮共用的小背景。") },
        confirmButton = { TextButton(onClick = { showHelp = false }) { Text("知道了") } })
}
