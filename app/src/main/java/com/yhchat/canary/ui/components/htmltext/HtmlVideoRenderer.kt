package com.yhchat.canary.ui.components.htmltext

import android.net.Uri
import android.widget.MediaController
import android.widget.VideoView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

@Composable
internal fun HtmlVideoNode(node: HtmlNode.Element, baseUrl: String?) {
    val sources = remember(node, baseUrl) { htmlVideoSources(node, baseUrl) }
    var index by remember(sources) { mutableIntStateOf(-1) }
    val style = node.style
    val width = htmlVideoDimension(node.attrs["width"])
    val height = style.height ?: htmlVideoDimension(node.attrs["height"])?.dp
    val poster = node.attrs["poster"]?.let { resolveHtmlMediaUrl(it, baseUrl) }
    Box(
        Modifier.htmlBoxModel(style.copy(width = style.width ?: width?.dp, height = null))
            .fillMaxWidth()
            .then(if (height != null) Modifier.height(height) else Modifier.aspectRatio(16f / 9f))
            .background(Color.Black),
        contentAlignment = Alignment.Center
    ) {
        val source = sources.getOrNull(index)
        if (source == null) {
            if (poster != null) {
                HtmlImageNode(node.copy(tag = "img", attrs = mapOf("src" to poster), style = CssStyle(widthPercent = 1f)), null)
            }
            when {
                sources.isEmpty() -> Text("没有可播放的视频来源", color = Color.White)
                index >= sources.size -> Text("视频无法播放", color = Color.White)
                else -> FilledIconButton(onClick = { index = 0 }) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = "播放视频")
                }
            }
        } else {
            key(source) {
                val lifecycle = LocalLifecycleOwner.current.lifecycle
                val videoView = remember { arrayOfNulls<VideoView>(1) }
                DisposableEffect(lifecycle) {
                    val observer = LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_STOP) videoView[0]?.pause()
                    }
                    lifecycle.addObserver(observer)
                    onDispose { lifecycle.removeObserver(observer) }
                }
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { context ->
                        VideoView(context).apply {
                            videoView[0] = this
                            setMediaController(MediaController(context))
                            setOnPreparedListener { player ->
                                player.isLooping = "loop" in node.attrs
                                if ("muted" in node.attrs) player.setVolume(0f, 0f)
                                if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) start()
                            }
                            setOnErrorListener { _, _, _ ->
                                index++
                                true
                            }
                            setVideoURI(Uri.parse(source))
                        }
                    },
                    onReset = null,
                    onRelease = { view ->
                        view.setOnErrorListener(null)
                        view.setOnPreparedListener(null)
                        view.stopPlayback()
                        view.setMediaController(null)
                        videoView[0] = null
                    }
                )
            }
        }
    }
}

internal fun htmlVideoSources(node: HtmlNode.Element, baseUrl: String?): List<String> {
    val direct = node.attrs["src"]?.takeIf { it.isNotBlank() }
    val candidates = if (direct != null) sequenceOf(direct) else node.children.asSequence()
        .filterIsInstance<HtmlNode.Element>().filter { it.tag == "source" }.mapNotNull { it.attrs["src"] }
    return candidates.mapNotNull { resolveHtmlMediaUrl(it, baseUrl) }
        .filter { it.startsWith("https://", true) || it.startsWith("http://", true) }
        .distinct().take(8).toList()
}

private fun htmlVideoDimension(raw: String?): Float? =
    raw?.trim()?.toFloatOrNull()?.takeIf { it.isFinite() && it in 1f..4096f }
