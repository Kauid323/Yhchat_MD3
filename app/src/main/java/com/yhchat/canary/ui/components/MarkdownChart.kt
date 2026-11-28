package com.yhchat.canary.ui.components

import android.annotation.SuppressLint
import android.util.Base64
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import org.json.JSONObject
import java.io.ByteArrayInputStream

internal fun isMarkdownChartLanguage(language: String?): Boolean =
    language?.trim()?.lowercase() in setOf("mermaid", "echarts", "plantuml", "puml")

private const val MAX_CHART_SOURCE = 100_000
private val chartRuntimeLock = Any()
private val chartRuntimes = mutableMapOf<String, String>()

/** Offline chart surface, separate from the HTML message renderer. No navigation or JS bridge. */
@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun MarkdownChart(language: String, source: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val kind = language.trim().lowercase()
    if (kind != "echarts") {
        NativeDiagramChart(kind, source, modifier)
        return
    }
    val converted = remember(kind, source) {
        when {
            source.length > MAX_CHART_SOURCE -> Result.failure(IllegalArgumentException("图表内容超过 100000 字符"))
            else -> runCatching { JSONObject(source); source }
        }
    }
    val runtimeName = "echarts-5.6.0.min.js"
    val runtime = remember(runtimeName, context) {
        runCatching {
            synchronized(chartRuntimeLock) {
                chartRuntimes.getOrPut(runtimeName) {
                    context.assets.open("markdown/charts/$runtimeName").bufferedReader().use { it.readText() }
                }
            }
        }
    }
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val html = remember(kind, converted, runtime, dark) {
        if (converted.isSuccess && runtime.isSuccess) chartHtml(kind, converted.getOrThrow(), runtime.getOrThrow(), dark) else null
    }
    var showSource by remember(kind, source) { mutableStateOf(false) }
    Column(modifier) {
        if (html == null) {
            Text("图表无法渲染：${converted.exceptionOrNull()?.message ?: "离线运行库不可用"}", color = MaterialTheme.colorScheme.error)
            Text(source, style = MaterialTheme.typography.bodySmall)
        } else {
            AndroidView(
                modifier = Modifier.fillMaxWidth().height(440.dp),
                factory = { viewContext ->
                    WebView(viewContext).apply {
                        settings.javaScriptEnabled = true
                        settings.allowFileAccess = false
                        settings.allowContentAccess = false
                        settings.domStorageEnabled = false
                        settings.databaseEnabled = false
                        settings.blockNetworkLoads = true
                        settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                        settings.javaScriptCanOpenWindowsAutomatically = false
                        settings.setSupportMultipleWindows(false)
                        settings.setSupportZoom(true)
                        settings.builtInZoomControls = true
                        settings.displayZoomControls = false
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean = true
                            @Deprecated("Compatibility callback")
                            override fun shouldOverrideUrlLoading(view: WebView?, url: String?): Boolean = true
                            override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse =
                                WebResourceResponse("text/plain", "UTF-8", ByteArrayInputStream(byteArrayOf()))
                        }
                    }
                },
                update = { view ->
                    if (view.tag != html) {
                        view.tag = html
                        view.loadDataWithBaseURL("https://markdown-chart.invalid/", html, "text/html", "UTF-8", null)
                    }
                },
                onRelease = { view -> view.stopLoading(); view.destroy() }
            )
            TextButton(onClick = { showSource = !showSource }) { Text(if (showSource) "收起图表源码" else "查看图表源码") }
            if (showSource) Text(source, style = MaterialTheme.typography.bodySmall)
        }
    }
}

private fun chartHtml(kind: String, source: String, runtime: String, dark: Boolean): String {
    val background = if (dark) "#181818" else "#ffffff"
    val foreground = if (dark) "#eeeeee" else "#222222"
    val errorColor = if (dark) "#ffb4ab" else "#b3261e"
    // User content is UTF-8 base64 data, never inserted into executable JavaScript or HTML.
    val payload = Base64.encodeToString(source.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
    val trustedRuntime = runtime.replace("</script", "<\\/script", ignoreCase = true)
    val render = """
        const option = JSON.parse(source);
        const chart = echarts.init(document.getElementById('chart'), ${if (dark) "'dark'" else "null"}, {renderer:'svg'});
        chart.setOption(option);
        window.addEventListener('resize', () => chart.resize());
    """
    return """<!doctype html><html><head><meta charset="utf-8">
        <meta name="viewport" content="width=device-width, initial-scale=1">
        <meta http-equiv="Content-Security-Policy" content="default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; img-src data:; font-src data:; connect-src 'none'; frame-src 'none'; object-src 'none'; base-uri 'none'; form-action 'none'">
        <style>html,body{margin:0;background:$background;color:$foreground;font:14px sans-serif}#chart{min-width:320px;height:420px;overflow:auto}#chart svg{max-width:none}#error{white-space:pre-wrap;color:$errorColor;padding:12px}</style>
        </head><body><div id="chart"></div><div id="error" role="alert"></div>
        <script>$trustedRuntime</script><script>
        (async function(){try{
            const bytes=Uint8Array.from(atob('$payload'),c=>c.charCodeAt(0));
            const source=new TextDecoder('utf-8').decode(bytes);
            $render
        }catch(error){document.getElementById('chart').style.display='none';
            document.getElementById('error').textContent='图表语法或当前运行库不支持：'+String(error.message||error);}})();
        </script></body></html>""".trimIndent()
}
