package com.yhchat.canary.ui.webview

import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.endpoint.huodong.zhouzhouchou.GetLuckyCode
import com.yhchat.canary.data.endpoint.huodong.zhouzhouchou.GetWeeklyDraw
import com.yhchat.canary.data.endpoint.huodong.zhouzhouchou.GetWinResult
import dagger.hilt.android.scopes.ActivityRetainedScoped
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.runBlocking

/** Only the explicit coin-menu entry uses this bridge. Never forward a browser URL or headers. */
@ActivityRetainedScoped
class WeeklyDrawWebSession @Inject constructor(
    private val owner: SessionOwner,
    private val index: GetWeeklyDraw,
    private val results: GetWinResult,
    private val draw: GetLuckyCode
) {
    companion object {
        private const val ORIGIN = "https://huodong.yhchat.com"
        const val INDEX = "$ORIGIN/zhouzhouchou/index"
        private const val RESULTS = "$ORIGIN/zhouzhouchou/win-result"
        private const val DRAW = "$ORIGIN/zhouzhouchou/get-lucky-code"

        fun isPage(url: String) = url == INDEX || url == RESULTS
    }

    fun belongsTo(userId: String) = owner.currentUserId() == userId

    // WebView calls this synchronously on a worker thread. Cancel requests with the Activity.
    fun intercept(request: WebResourceRequest, pageJob: Job): WebResourceResponse? {
        val url = request.url.toString()
        val action: suspend () -> Result<String> = when {
            request.isForMainFrame && request.method == "GET" && url == INDEX -> index::invoke
            request.isForMainFrame && request.method == "GET" && url == RESULTS -> results::invoke
            url == DRAW -> {
                fun header(name: String) = request.requestHeaders.entries.firstOrNull { it.key.equals(name, true) }?.value
                val origin = header("Origin")
                val referrer = header("Referer")
                if (request.isForMainFrame || request.method != "POST" ||
                    (origin != null && origin != ORIGIN) || (referrer != null && referrer != INDEX) ||
                    (origin == null && referrer == null)
                ) return failure()
                draw::invoke
            }
            request.isForMainFrame -> return failure()
            else -> return null // public images and assets stay entirely in WebView
        }
        val body = try {
            runBlocking(pageJob) { action().getOrNull() }
        } catch (_: CancellationException) {
            null
        } ?: return failure() // A failed draw must never be replayed by the browser.
        val mime = if (url == DRAW) "application/json" else "text/html"
        return WebResourceResponse(mime, "UTF-8", 200, "OK", mapOf("Cache-Control" to "no-store"), body.byteInputStream())
    }

    private fun failure() = WebResourceResponse(
        "text/plain", "UTF-8", 503, "Unavailable", mapOf("Cache-Control" to "no-store"),
        "活动暂不可用，请重新打开页面".byteInputStream()
    )
}
