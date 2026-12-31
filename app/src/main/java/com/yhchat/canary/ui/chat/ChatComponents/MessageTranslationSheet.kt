package com.yhchat.canary.ui.chat.ChatComponents

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import com.yhchat.canary.data.model.ChatMessage
import com.yhchat.canary.data.translation.TranslationClient
import com.yhchat.canary.data.translation.TranslationResult
import com.yhchat.canary.ui.settings.TranslationSettingsActivity
import com.yhchat.canary.utils.splitfile.RickkobeSplitProtocol
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jsoup.Jsoup

// Never pass operationText: it can include attachment URLs, identifiers and other metadata.
internal fun ChatMessage.translationSource(): String? = when (contentType) {
    1 -> content.text?.takeIf { RickkobeSplitProtocol.parse(it) == null }
    3, 8 -> content.text
    6 -> listOfNotNull(content.postTitle, content.postContent).joinToString("\n")
    else -> null
}?.takeIf { it.isNotBlank() }

@HiltViewModel
class MessageTranslationViewModel @Inject constructor(private val client: TranslationClient) : ViewModel() {
    // The sheet owns this suspend call: closing it cancels the request and any provider fallback.
    suspend fun translate(source: String, html: Boolean): Result<TranslationResult> {
        val text = if (html) withContext(Dispatchers.Default) {
            val document = Jsoup.parseBodyFragment(source)
            document.select("script,style,template,head,noscript,[hidden]").remove()
            document.body().wholeText().trim()
        } else source
        if (text.isBlank()) return Result.failure(IllegalArgumentException("这条消息没有可翻译的文字"))
        return client.translate(text)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MessageTranslationSheet(
    source: String,
    html: Boolean,
    onDismiss: () -> Unit,
    viewModel: MessageTranslationViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    var attempt by remember { mutableIntStateOf(0) }
    var result by remember(source, attempt) { mutableStateOf<Result<TranslationResult>?>(null) }
    LaunchedEffect(source, attempt) {
        result = viewModel.translate(source, html)
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
        )
    ) {
        val response = result
        val translation = response?.getOrNull()
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("消息翻译", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                TextButton(onClick = onDismiss) { Text("关闭") }
            }
            HorizontalDivider()
            Column(Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when {
                    response == null -> Row(verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                        Text("正在翻译…")
                    }
                    translation == null -> Text(
                        response.exceptionOrNull()?.message ?: "翻译失败，请检查供应商设置",
                        color = MaterialTheme.colorScheme.error
                    )
                    else -> {
                        SelectionContainer { Text(translation.text, style = MaterialTheme.typography.bodyLarge) }
                        Text("${translation.providerName} · ${translation.model}",
                            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically) {
                TextButton(enabled = response != null, onClick = {
                    context.startActivity(Intent(context, TranslationSettingsActivity::class.java))
                }) { Text("翻译 AI 设置") }
                if (translation != null) {
                    FilledTonalButton(onClick = {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        clipboard.setPrimaryClip(ClipData.newPlainText("译文", translation.text))
                        Toast.makeText(context, "已复制译文", Toast.LENGTH_SHORT).show()
                    }) { Text("复制译文") }
                } else if (response != null) {
                    FilledTonalButton(onClick = { attempt++ }) { Text("重试") }
                }
            }
        }
    }
}
