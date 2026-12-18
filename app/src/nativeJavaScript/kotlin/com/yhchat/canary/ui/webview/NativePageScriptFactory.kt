package com.yhchat.canary.ui.webview

import com.yhchat.canary.htmltext.javascript.JavaScriptRenderResult
import com.yhchat.canary.htmltext.javascript.NativeJavaScriptSession
import com.yhchat.canary.htmltext.javascript.describeJavaScriptFailure
import kotlinx.coroutines.flow.map

internal fun createNativePageScriptSession(html: String, baseUrl: String?): NativePageScriptSession? =
    RhinoPageScriptSession(NativeJavaScriptSession(html, baseUrl))

internal val nativePagePreviewLabel = "原生 HTML / CSS / JavaScript 预览"

internal fun describeNativePageScriptFailure(prefix: String, failure: Throwable): String =
    describeJavaScriptFailure(prefix, failure)

private fun JavaScriptRenderResult.forPage() =
    NativePageScriptResult(html, diagnostics, navigationUrl, revision)

private class RhinoPageScriptSession(private val runtime: NativeJavaScriptSession) : NativePageScriptSession {
    override val updates = runtime.updates.map { it?.forPage() }
    override val loadingStage = runtime.loadingStage
    override val animationFrameRequested = runtime.animationFrameRequested
    override val uiActions = runtime.uiActions.map { action ->
        NativePageScriptActions(
            action.scrollRequest?.let { NativePageScrollRequest(it.x, it.y, it.nodeToken, it.behavior, it.block) },
            action.externalOpenUrl
        )
    }

    override suspend fun initialize(width: Double, height: Double) = runtime.initialize(width, height).forPage()
    override suspend fun dispatch(eventId: String) = runtime.dispatch(eventId).forPage()
    override suspend fun updateViewport(
        width: Double, height: Double, scrollX: Double, scrollY: Double,
        bounds: Map<String, List<Double>>
    ) = runtime.updateViewport(width, height, scrollX, scrollY, bounds).forPage()
    override suspend fun dispatchAnimationFrame(frameTimeNanos: Long) =
        runtime.dispatchAnimationFrame(frameTimeNanos).forPage()
    override fun close() = runtime.close()
}
