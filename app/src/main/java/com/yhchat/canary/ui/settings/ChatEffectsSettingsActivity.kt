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
import androidx.compose.runtime.Composable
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
    Scaffold(topBar = {
        TopAppBar(title = { Text("聊天背景与模糊") }, navigationIcon = {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回") }
        })
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())
            .padding(bottom = 24.dp)) {
            Text("按区域设置外观。纯色跟随 Material 3 主题；普通模糊让整块背景均匀变糊；渐进模糊让清晰与模糊平滑过渡。颜色渐变只改变颜色，与模糊分开控制。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(20.dp))
            ChatBlurSettingsGroup(context)
        }
    }
}
