package com.yhchat.canary.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.yhchat.canary.utils.UnifiedLinkHandler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ImageQrSheet(bitmap: Bitmap, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var result by remember(bitmap) { mutableStateOf<String?>(null) }
    var status by remember(bitmap) { mutableStateOf("正在识别…") }
    LaunchedEffect(bitmap) {
        try {
            result = withContext(Dispatchers.Default) { decodeViewerQr(bitmap) }
            status = "未识别到二维码"
        } catch (_: RuntimeException) {
            status = "无法读取图片，请重载后重试"
        }
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text("二维码识别结果", style = MaterialTheme.typography.titleLarge)
            val text = result
            if (text == null) {
                Text(status, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                SelectionContainer(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                    Text(text, style = MaterialTheme.typography.bodyLarge)
                }
                val url = text.trim()
                val canVisit = remember(url) {
                    val uri = Uri.parse(url)
                    uri.scheme?.lowercase() in setOf("http", "https", "yunhu") &&
                        !uri.host.isNullOrBlank() && url.none { it.isWhitespace() || it.isISOControl() }
                }
                Row(Modifier.align(Alignment.End), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    FilledTonalButton(onClick = {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        clipboard.setPrimaryClip(ClipData.newPlainText("二维码内容", text))
                        Toast.makeText(context, "已复制", Toast.LENGTH_SHORT).show()
                    }) { Text("复制") }
                    if (canVisit) {
                        Button(onClick = {
                            // 统一入口先匹配云湖内链，普通网页交给 WebViewActivity。
                            UnifiedLinkHandler.handleLink(context, Uri.parse(url).normalizeScheme().toString())
                            onDismiss()
                        }) { Text("访问") }
                    }
                }
            }
        }
    }
}

private fun decodeViewerQr(original: Bitmap): String? {
    // 限制像素缓冲区大小；只读取 Coil 的位图，不回收或修改它。
    val scale = minOf(1f, 2048f / maxOf(original.width, original.height))
    val width = (original.width * scale).toInt().coerceAtLeast(1)
    val height = (original.height * scale).toInt().coerceAtLeast(1)
    val scaled = Bitmap.createScaledBitmap(original, width, height, true)
    val readable = if (Build.VERSION.SDK_INT >= 26 && scaled.config == Bitmap.Config.HARDWARE) {
        checkNotNull(scaled.copy(Bitmap.Config.ARGB_8888, false))
    } else scaled
    val pixels = IntArray(width * height)
    readable.getPixels(pixels, 0, width, 0, 0, width, height)
    val source = RGBLuminanceSource(width, height, pixels)
    val hints = mapOf(DecodeHintType.TRY_HARDER to true)
    for (input in listOf(source, source.invert())) {
        try {
            return QRCodeReader().decode(BinaryBitmap(HybridBinarizer(input)), hints).text
        } catch (_: ReaderException) {
            // 浅色码深色背景时尝试反色。
        }
    }
    return null
}
