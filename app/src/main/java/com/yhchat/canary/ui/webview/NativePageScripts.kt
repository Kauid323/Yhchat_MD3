package com.yhchat.canary.ui.webview

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/** App-side boundary: the HTML/CSS screen does not link to a script engine. */
internal interface NativePageScriptSession : AutoCloseable {
    val updates: Flow<NativePageScriptResult?>
    val loadingStage: StateFlow<String>
    val uiActions: Flow<NativePageScriptActions>
    val animationFrameRequested: StateFlow<Boolean>

    suspend fun initialize(width: Double, height: Double): NativePageScriptResult
    suspend fun dispatch(eventId: String): NativePageScriptResult
    suspend fun updateViewport(
        width: Double, height: Double, scrollX: Double, scrollY: Double,
        bounds: Map<String, List<Double>>
    ): NativePageScriptResult
    suspend fun dispatchAnimationFrame(frameTimeNanos: Long): NativePageScriptResult
}

internal data class NativePageScriptResult(
    val html: String,
    val diagnostics: List<String>,
    val navigationUrl: String?,
    val revision: Long
)

internal data class NativePageScrollRequest(
    val x: Double?,
    val y: Double?,
    val nodeToken: String?,
    val behavior: String,
    val block: String
)

internal data class NativePageScriptActions(
    val scrollRequest: NativePageScrollRequest?,
    val externalOpenUrl: String?
)
