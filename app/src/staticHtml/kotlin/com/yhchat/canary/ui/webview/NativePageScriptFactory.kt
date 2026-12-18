package com.yhchat.canary.ui.webview

/** No session, script downloads or script frame loop in the default build. */
@Suppress("UNUSED_PARAMETER")
internal fun createNativePageScriptSession(html: String, baseUrl: String?): NativePageScriptSession? = null

internal val nativePagePreviewLabel = "原生 HTML / CSS 预览"

internal fun describeNativePageScriptFailure(prefix: String, failure: Throwable): String =
    "$prefix：${failure.message ?: failure.javaClass.simpleName}"
