package com.yhchat.canary.ui.share

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.yhchat.canary.ui.theme.YhchatCanaryTheme

/** 只接受应用内已解析的参数。取消、返回或点弹窗外均不执行链接动作。 */
class LinkConfirmationActivity : ComponentActivity() {
    companion object {
        private const val AD_ID = "ad_id"
        private const val CHAT_IDS = "chat_ids"
        private const val OFFICIAL_PACKAGE = "com.yhchat.app"

        fun showAd(context: Context, id: String) {
            show(context, Intent().putExtra(AD_ID, id))
        }

        fun previewMessage(context: Context, text: String, chatIds: List<String>) {
            show(context, Intent().putExtra(Intent.EXTRA_TEXT, text).putExtra(CHAT_IDS, chatIds.joinToString("、")))
        }

        private fun show(context: Context, intent: Intent) {
            intent.setClass(context, LinkConfirmationActivity::class.java)
            if (context !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val adId = intent.getStringExtra(AD_ID)
        val message = intent.getStringExtra(Intent.EXTRA_TEXT)?.let { SendToChatContent.Text(it) }
        val chatIds = intent.getStringExtra(CHAT_IDS).orEmpty()
        if (adId == null && message == null) {
            finish()
            return
        }

        setContent {
            YhchatCanaryTheme {
                AlertDialog(
                    onDismissRequest = { finish() },
                    title = { Text(if (adId != null) "广告提示" else "发送预览") },
                    text = {
                        if (adId != null) {
                            Text("这是广告，是否跳转至官方云湖观看并领取激励？")
                        } else if (message != null) {
                            MessagePreview(message.text, chatIds)
                        }
                    },
                    dismissButton = { TextButton(onClick = { finish() }) { Text("取消") } },
                    confirmButton = {
                        TextButton(onClick = { confirm(adId, message) }) {
                            Text(if (adId != null) "前往官方云湖" else "选择会话")
                        }
                    }
                )
            }
        }
    }

    private fun confirm(adId: String?, message: SendToChatContent.Text?) {
        if (isFinishing) return
        try {
            if (adId != null) {
                openOfficialAd(adId)
            } else if (message != null) {
                SendToChatActivity.start(this, message, "选择会话")
            }
        } catch (_: Exception) {
            val error = if (adId != null) "无法打开广告，请安装或更新官方云湖" else "无法打开会话选择页"
            Toast.makeText(this, error, Toast.LENGTH_SHORT).show()
        } finally {
            finish()
        }
    }

    private fun openOfficialAd(id: String) {
        // 不透传链接中的其他参数，也不允许系统将广告分发给其他应用或本客户端。
        val uri = Uri.Builder().scheme("yunhu").authority("ad").appendQueryParameter("id", id).build()
        startActivity(Intent(Intent.ACTION_VIEW, uri).setPackage(OFFICIAL_PACKAGE))
    }
}

@Composable
private fun MessagePreview(text: String, chatIds: String) {
    Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("消息来自外部链接，请核对全文。不要替陌生人发送验证码、转账请求或可疑链接。",
            color = MaterialTheme.colorScheme.error)
        if (chatIds.isNotEmpty()) Text("链接建议的会话 ID：$chatIds")
        Text("收件人由你在下一步选择，点击发送后才会发出。")
        // 显示与发送页相同的原文，不解析链接、图片或富文本。
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surfaceContainerHighest
        ) {
            Text(text, modifier = Modifier.padding(12.dp), style = MaterialTheme.typography.bodyMedium)
        }
    }
}
