package com.yhchat.canary.ui.live

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.automirrored.filled.ScreenShare
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.automirrored.filled.StopScreenShare
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VideocamOff
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Surface
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.google.gson.JsonObject
import com.google.gson.JsonParser


internal data class LiveQualityProfile(
    val width: Int = 1920,
    val height: Int = 1080,
    val fps: Int = 30,
    val mbps: Int = 0
) {
    fun normalized(): LiveQualityProfile {
        val safeHeight = if (height == 0) 0 else height.coerceIn(240, 4320).let { it - it % 2 }
        val safeWidth = width.coerceIn(160, 7680).let { it - it % 2 }
        return copy(
            width = safeWidth,
            height = safeHeight,
            fps = if (fps == 0) 0 else fps.coerceIn(1, 120),
            mbps = mbps.coerceIn(0, 100)
        )
    }
}

internal data class LiveNativeRoomState(
    val connected: Boolean = false,
    val connecting: Boolean = true,
    val reconnecting: Boolean = false,
    val micOn: Boolean = false,
    val camOn: Boolean = false,
    val screenSharing: Boolean = false,
    val paused: Boolean = false,
    val participantCount: Int = 0,
    val micBusy: Boolean = false,
    val camBusy: Boolean = false,
    val audioStatus: String = "",
    val joinedAtMs: Long = 0L
) {
    companion object {
        fun parse(raw: String?): LiveNativeRoomState {
            val json = runCatching { JsonParser.parseString(raw.orEmpty()).asJsonObject }.getOrNull()
                ?: return LiveNativeRoomState()
            fun bool(key: String, fallback: Boolean = false) =
                runCatching { json.get(key)?.asBoolean }.getOrNull() ?: fallback
            fun int(key: String, fallback: Int = 0) =
                runCatching { json.get(key)?.asInt }.getOrNull() ?: fallback
            fun long(key: String, fallback: Long = 0L) =
                runCatching { json.get(key)?.asLong }.getOrNull() ?: fallback
            return LiveNativeRoomState(
                connected = bool("connected"),
                connecting = bool("connecting", !bool("connected")),
                reconnecting = bool("reconnecting"),
                micOn = bool("micOn"),
                camOn = bool("camOn"),
                screenSharing = bool("screenSharing"),
                paused = bool("paused"),
                participantCount = int("participantCount"),
                micBusy = bool("micBusy"),
                camBusy = bool("camBusy"),
                audioStatus = runCatching { json.get("audioStatus")?.asString }.getOrNull().orEmpty(),
                joinedAtMs = long("joinedAtMs")
            )
        }
    }
}

internal data class LiveAudioDiagnostic(
    val atMillis: Long,
    val source: String,
    val message: String
)

@Composable
internal fun LiveNativeRoomControls(
    title: String,
    state: LiveNativeRoomState,
    pipMode: Boolean,
    onAction: (String) -> Unit,
    onSettings: () -> Unit,
    onAudioDetails: () -> Unit,
    onMinimize: () -> Unit,
    onLeave: () -> Unit,
    onTopBarHeightChanged: (Dp) -> Unit = {},
    onBottomBarHeightChanged: (Dp) -> Unit = {}
) {
    if (pipMode) return
    val density = LocalDensity.current
    Column(Modifier.fillMaxSize()) {
        Surface(
            modifier = Modifier.fillMaxWidth()
                .statusBarsPadding()
                .onSizeChanged { size ->
                    onTopBarHeightChanged(with(density) { size.height.toDp() })
                },
            color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.96f),
            shape = RoundedCornerShape(bottomStart = 18.dp, bottomEnd = 18.dp),
            shadowElevation = 3.dp
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Column(Modifier.weight(1f)) {
                    Text(title.ifBlank { "语音房间" }, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleSmall)
                    val status = when {
                        state.reconnecting -> "连接中断，正在恢复…"
                        state.connected -> "${state.participantCount} 人 · 已连接"
                        state.connecting -> "正在连接…"
                        else -> "连接已断开"
                    }
                    Text(status, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (state.reconnecting || !state.connected) MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.onSurfaceVariant)
                }
                FilledTonalIconButton(onClick = onAudioDetails, modifier = Modifier.size(38.dp)) {
                    Icon(Icons.Filled.GraphicEq, contentDescription = "音频诊断", modifier = Modifier.size(19.dp))
                }
                FilledTonalIconButton(onClick = onSettings, enabled = state.connected, modifier = Modifier.size(38.dp)) {
                    Icon(Icons.Filled.Settings, contentDescription = "设置", modifier = Modifier.size(19.dp))
                }
                FilledTonalIconButton(onClick = onMinimize, enabled = state.connected, modifier = Modifier.size(38.dp)) {
                    Icon(Icons.Filled.PictureInPictureAlt, contentDescription = "小窗", modifier = Modifier.size(19.dp))
                }
            }
        }
        Spacer(Modifier.weight(1f))
        Surface(
            modifier = Modifier.fillMaxWidth()
                .onSizeChanged { size ->
                    onBottomBarHeightChanged(with(density) { size.height.toDp() })
                },
            color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.96f),
            shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp),
            shadowElevation = 3.dp
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                    .navigationBarsPadding().padding(horizontal = 8.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp, alignment = Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically
            ) {
                NativeLiveAction(Icons.Filled.Mic, Icons.Filled.MicOff, if (state.micOn) "已开" else "已关",
                    state.connected && !state.micBusy, state.micOn, { onAction("microphone") })
                NativeLiveAction(Icons.Filled.Videocam, Icons.Filled.VideocamOff, if (state.camOn) "已开" else "已关",
                    state.connected && !state.camBusy, state.camOn, { onAction("camera") })
                NativeLiveAction(Icons.AutoMirrored.Filled.ScreenShare, Icons.AutoMirrored.Filled.StopScreenShare, if (state.screenSharing) "停止" else "共享",
                    state.connected, state.screenSharing, { onAction("screen") })
                NativeLiveAction(Icons.Filled.Pause, Icons.Filled.PlayArrow, if (state.paused) "继续" else "暂停",
                    state.connected, state.paused, { onAction("playback") }, invertIconOnSelected = true)
                NativeLiveAction(Icons.Filled.Fullscreen, Icons.Filled.FullscreenExit, "画面",
                    state.connected, false, { onAction("fullscreen") })
                NativeLiveAction(Icons.Filled.CallEnd, Icons.Filled.CallEnd, "房间",
                    true, false, onLeave, danger = true)
            }
        }
    }
}

/**
 * A custom in-app floating mini window: a small draggable card showing the room title,
 * avatar, online count and live duration, with a maximize button plus mic/camera/hang-up
 * controls — unlike Android's system Picture-in-Picture, this is a Compose overlay this
 * app fully styles itself. It replaces the full room UI while active and stays confined
 * to this room screen (tap the maximize button, or drag it, to return to the full UI);
 * it does not persist while navigating to other screens of the app the way a real
 * system overlay window would.
 */
@Composable
internal fun LiveFloatingMiniWindow(
    title: String,
    avatarUrl: String,
    state: LiveNativeRoomState,
    onAction: (String) -> Unit,
    onMaximize: () -> Unit,
    onLeave: () -> Unit
) {
    var elapsedLabel by remember { mutableStateOf("00:00") }
    LaunchedEffect(state.joinedAtMs) {
        while (true) {
            val joined = state.joinedAtMs
            elapsedLabel = if (joined > 0) {
                val totalSeconds = ((System.currentTimeMillis() - joined) / 1000).coerceAtLeast(0)
                val minutes = totalSeconds / 60
                val seconds = totalSeconds % 60
                val hours = minutes / 60
                if (hours > 0) {
                    "%d:%02d:%02d".format(hours, minutes % 60, seconds)
                } else {
                    "%02d:%02d".format(minutes, seconds)
                }
            } else {
                "00:00"
            }
            kotlinx.coroutines.delay(1000)
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val maxWidthPx = with(density) { maxWidth.toPx() }
        val maxHeightPx = with(density) { maxHeight.toPx() }
        var offsetX by remember { mutableStateOf(with(density) { 16.dp.toPx() }) }
        var offsetY by remember { mutableStateOf(with(density) { 90.dp.toPx() }) }
        val cardWidthPx = with(density) { 220.dp.toPx() }
        val cardHeightPx = with(density) { 148.dp.toPx() }
        Surface(
            modifier = Modifier
                .offset { IntOffset(offsetX.toInt(), offsetY.toInt()) }
                .width(220.dp)
                .pointerInputDrag { dx, dy ->
                    offsetX = (offsetX + dx).coerceIn(0f, (maxWidthPx - cardWidthPx).coerceAtLeast(0f))
                    offsetY = (offsetY + dy).coerceIn(0f, (maxHeightPx - cardHeightPx).coerceAtLeast(0f))
                },
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(20.dp),
            shadowElevation = 10.dp,
            border = androidx.compose.foundation.BorderStroke(
                1.dp, MaterialTheme.colorScheme.outlineVariant
            )
        ) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (avatarUrl.isNotBlank()) {
                        AsyncImage(
                            model = avatarUrl,
                            contentDescription = null,
                            modifier = Modifier.size(36.dp).clip(CircleShape)
                        )
                    } else {
                        Box(
                            Modifier.size(36.dp).clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primaryContainer)
                        )
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            title.ifBlank { "语音房间" }.let { if (it.endsWith("的房间")) it else "${it}的房间" },
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            "${state.participantCount}人在线 · $elapsedLabel",
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    FilledTonalIconButton(onClick = onMaximize, modifier = Modifier.size(30.dp)) {
                        Icon(Icons.Filled.OpenInFull, contentDescription = "展开", modifier = Modifier.size(15.dp))
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp, alignment = Alignment.CenterHorizontally)
                ) {
                    FilledTonalIconButton(
                        onClick = { onAction("microphone") },
                        enabled = state.connected && !state.micBusy,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            if (state.micOn) Icons.Filled.Mic else Icons.Filled.MicOff,
                            contentDescription = "麦克风", modifier = Modifier.size(18.dp)
                        )
                    }
                    FilledTonalIconButton(
                        onClick = { onAction("camera") },
                        enabled = state.connected && !state.camBusy,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            if (state.camOn) Icons.Filled.Videocam else Icons.Filled.VideocamOff,
                            contentDescription = "摄像头", modifier = Modifier.size(18.dp)
                        )
                    }
                    FilledIconButton(
                        onClick = onLeave,
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError
                        ),
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(Icons.Filled.CallEnd, contentDescription = "挂断", modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}

private fun Modifier.pointerInputDrag(onDrag: (Float, Float) -> Unit): Modifier =
    this.pointerInput(Unit) {
        detectDragGestures { _, dragAmount ->
            onDrag(dragAmount.x, dragAmount.y)
        }
    }



@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LiveAudioDiagnosticsSheet(
    entries: List<LiveAudioDiagnostic>,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().heightIn(max = 620.dp)
                .verticalScroll(rememberScrollState()).navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("音频采集与发送记录", style = MaterialTheme.typography.titleLarge)
            Text(
                "本机采集事件和 LiveKit 发布结果会分别记录；本机发布成功不代表远端已经订阅。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (entries.isEmpty()) {
                Text("暂无音频事件。开始麦克风或屏幕音频共享后，记录会显示在这里。",
                    modifier = Modifier.padding(vertical = 24.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                entries.asReversed().forEach { entry ->
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = MaterialTheme.shapes.medium
                    ) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                "${android.text.format.DateFormat.format("HH:mm:ss", entry.atMillis)} · ${entry.source}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(entry.message, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
            TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.End)) { Text("关闭") }
        }
    }
}

@Composable
private fun NativeLiveAction(
    onIcon: androidx.compose.ui.graphics.vector.ImageVector,
    offIcon: androidx.compose.ui.graphics.vector.ImageVector,
    subtitle: String,
    enabled: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    danger: Boolean = false,
    invertIconOnSelected: Boolean = false
) {
    val icon = if (selected != invertIconOnSelected) onIcon else offIcon
    Column(
        modifier = Modifier.widthIn(min = 56.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        when {
            danger -> FilledIconButton(
                onClick = onClick,
                enabled = enabled,
                modifier = Modifier.size(46.dp),
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer
                )
            ) { Icon(icon, contentDescription = subtitle) }
            selected -> FilledIconButton(
                onClick = onClick,
                enabled = enabled,
                modifier = Modifier.size(46.dp),
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
            ) { Icon(icon, contentDescription = subtitle) }
            else -> FilledTonalIconButton(
                onClick = onClick,
                enabled = enabled,
                modifier = Modifier.size(46.dp)
            ) { Icon(icon, contentDescription = subtitle) }
        }
        Text(subtitle, style = MaterialTheme.typography.labelSmall,
            color = if (!enabled) MaterialTheme.colorScheme.onSurface.copy(alpha = .38f)
            else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}


internal data class LiveScreenQualityProfile(
    val width: Int = 1280,
    val height: Int = 720,
    val fps: Int = 30,
    val mbps: Int = 4,
    val audioMode: String = "none",
    val videoCodec: String = "h264"
) {
    fun normalized(): LiveScreenQualityProfile = copy(
        width = width.coerceIn(320, 7680).let { it - it % 2 },
        height = height.coerceIn(240, 4320).let { it - it % 2 },
        fps = fps.coerceIn(1, 120),
        mbps = mbps.coerceIn(0, 100),
        audioMode = if (audioMode == "system" || audioMode == "mic" || audioMode == "mix") audioMode else "none",
        videoCodec = if (videoCodec == "vp8" || videoCodec == "vp9") videoCodec else "h264"
    )
}

internal data class LiveQualityPanelState(
    val camera: LiveQualityProfile = LiveQualityProfile(),
    val screen: LiveScreenQualityProfile = LiveScreenQualityProfile(),
    val screenSharing: Boolean = false,
    val push: LivePushQualityProfile = LivePushQualityProfile(),
    val pushActive: Boolean = false
) {
    companion object {
        fun parse(raw: String?): LiveQualityPanelState {
            val root = runCatching { JsonParser.parseString(raw.orEmpty()).asJsonObject }.getOrNull()
                ?: return LiveQualityPanelState()
            val camera = root.get("camera")?.takeIf { it.isJsonObject }?.asJsonObject?.let { json ->
                LiveQualityProfile(
                    width = json.intOr("width", 1920),
                    height = json.intOr("height", 1080),
                    fps = json.intOr("fps", 30),
                    mbps = json.intOr("mbps", 0)
                ).normalized()
            } ?: LiveQualityProfile()
            val screen = root.get("screen")?.takeIf { it.isJsonObject }?.asJsonObject?.let { json ->
                LiveScreenQualityProfile(
                    width = json.intOr("width", 1280),
                    height = json.intOr("height", 720),
                    fps = json.intOr("fps", 30),
                    mbps = json.intOr("mbps", 4),
                    audioMode = json.stringOr("audioMode", "none"),
                    videoCodec = json.stringOr("videoCodec", "h264")
                ).normalized()
            } ?: LiveScreenQualityProfile()
            val push = root.get("push")?.takeIf { it.isJsonObject }?.asJsonObject?.let { json ->
                LivePushQualityProfile(
                    width = json.intOr("width", 1280),
                    height = json.intOr("height", 720),
                    fps = json.intOr("fps", 30),
                    mbps = json.intOr("mbps", 4),
                    videoCodec = json.stringOr("videoCodec", "h264"),
                    source = json.stringOr("source", "camera")
                ).normalized()
            } ?: LivePushQualityProfile()
            val sharing = runCatching {
                root.get("screenSharing")?.takeIf { !it.isJsonNull }?.asBoolean == true
            }.getOrDefault(false)
            val pushActive = runCatching {
                root.get("pushActive")?.takeIf { !it.isJsonNull }?.asBoolean == true
            }.getOrDefault(false)
            return LiveQualityPanelState(camera, screen, sharing, push, pushActive)
        }

        private fun JsonObject.intOr(key: String, fallback: Int): Int {
            return runCatching { get(key)?.takeIf { !it.isJsonNull }?.asInt }.getOrNull() ?: fallback
        }

        private fun JsonObject.stringOr(key: String, fallback: String): String {
            return runCatching { get(key)?.takeIf { !it.isJsonNull }?.asString }.getOrNull() ?: fallback
        }
    }
}

internal data class LivePushQualityProfile(
    val width: Int = 1280,
    val height: Int = 720,
    val fps: Int = 30,
    val mbps: Int = 4,
    val videoCodec: String = "h264",
    // "camera" pushes the local camera (independent of whether the camera is
    // also published into the LiveKit room); "screen" reuses the active
    // screen-share capture pipeline's video source and requires screen
    // sharing to already be running.
    val source: String = "camera"
) {
    fun normalized(): LivePushQualityProfile = copy(
        width = width.coerceIn(320, 7680).let { it - it % 2 },
        height = height.coerceIn(240, 4320).let { it - it % 2 },
        fps = fps.coerceIn(1, 120),
        mbps = mbps.coerceIn(0, 100),
        videoCodec = if (videoCodec == "vp8" || videoCodec == "vp9") videoCodec else "h264",
        source = if (source == "screen") "screen" else "camera"
    )
}

private data class ProfileFields(
    val width: String = "",
    val height: String = "",
    val fps: String = "",
    val mbps: String = ""
) {
    companion object {
        fun from(profile: LiveQualityProfile) = ProfileFields(
            profile.width.toString(),
            profile.height.toString(),
            profile.fps.toString(),
            profile.mbps.toString()
        )

        fun from(profile: LiveScreenQualityProfile) = ProfileFields(
            profile.width.toString(),
            profile.height.toString(),
            profile.fps.toString(),
            profile.mbps.toString()
        )

        fun from(profile: LivePushQualityProfile) = ProfileFields(
            profile.width.toString(),
            profile.height.toString(),
            profile.fps.toString(),
            profile.mbps.toString()
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LiveRoomSettingsSheet(
    state: LiveQualityPanelState,
    onDismiss: () -> Unit,
    onApplyCamera: (LiveQualityProfile) -> Unit,
    onApplyScreen: (LiveScreenQualityProfile) -> Unit,
    onStartScreen: (LiveScreenQualityProfile) -> Unit,
    onStopScreen: () -> Unit,
    onOpenMedia3: () -> Unit,
    onOpenStreamInfo: () -> Unit,
    onApplyPush: (LivePushQualityProfile) -> Unit,
    onStartPush: (LivePushQualityProfile) -> Unit,
    onStopPush: () -> Unit,
    onMinimize: () -> Unit
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
    )
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 18.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(Modifier.weight(1f)) {
                    Text("直播画面设置", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "直接由安卓原生控件调整，实时应用到房间。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                TextButton(onClick = onMinimize) { Text("悬浮小窗") }
            }

            HorizontalDivider()

            Text("Media3 播放器", style = MaterialTheme.typography.titleMedium)
            Text(
                "将当前全屏画面（否则优先屏幕共享、本机摄像头或首个成员画面）经 WebView 实时投到项目使用的 Media3 PlayerView。点击房间画面全屏后再打开，可指定成员或屏幕。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedButton(
                onClick = onOpenMedia3,
                modifier = Modifier.fillMaxWidth()
            ) { Text("用 Media3 播放当前画面") }

            HorizontalDivider()

            Text("VIP 推流码", style = MaterialTheme.typography.titleMedium)
            Text(
                "获取本房间的推流地址和推流码，可在 OBS 等第三方推流软件中使用（标准 WHIP 协议）。仅 VIP 用户可用，非 VIP 账号请求会失败。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedButton(
                onClick = onOpenStreamInfo,
                modifier = Modifier.fillMaxWidth()
            ) { Text("获取推流码") }

            HorizontalDivider()

            var pushFields by remember { mutableStateOf(ProfileFields.from(state.push)) }
            var pushVideoCodec by remember { mutableStateOf(state.push.videoCodec) }
            var pushSource by remember { mutableStateOf(state.push.source) }
            var pushError by remember { mutableStateOf("") }
            Text("VIP 推流直播（应用内推流）", style = MaterialTheme.typography.titleMedium)
            Text(
                "直接在本机用推流码向推流地址推流（标准 WHIP 协议），无需 OBS 等第三方软件。首次推流会自动获取最新推流码，仅 VIP 用户可用。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text("推流画面来源", style = MaterialTheme.typography.titleSmall)
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf("camera" to "摄像头", "screen" to "屏幕共享").forEach { (value, label) ->
                    FilterChip(
                        selected = pushSource == value,
                        onClick = { pushSource = value },
                        label = { Text(label, maxLines = 1) }
                    )
                }
            }
            if (pushSource == "screen") {
                Text(
                    if (state.screenSharing) "将推送当前共享的屏幕画面。"
                    else "选择屏幕来源需先在上方开始屏幕共享，否则推流会失败。",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (state.screenSharing) MaterialTheme.colorScheme.onSurfaceVariant
                        else MaterialTheme.colorScheme.error
                )
            }
            PresetRow(
                presets = listOf(
                    "720p" to LiveOpticalPreset(1280, 720, 30, 4),
                    "1080p" to LiveOpticalPreset(1920, 1080, 30, 6),
                    "1440p" to LiveOpticalPreset(2560, 1440, 30, 12),
                    "2160p" to LiveOpticalPreset(3840, 2160, 30, 24)
                ),
                selected = pushFields,
                onSelect = { pushFields = it }
            )
            QualityFields(
                fields = pushFields,
                onChange = { pushFields = it },
                fpsLabel = "帧率",
                bitrateLabel = "码率 Mbps"
            )
            Text(
                "自定义分辨率（宽 320–7680、高 240–4320）、帧率和码率，和共享屏幕画质设置一致。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text("推流编码格式", style = MaterialTheme.typography.titleSmall)
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf("h264" to "H.264", "vp8" to "VP8", "vp9" to "VP9").forEach { (codec, label) ->
                    FilterChip(
                        selected = pushVideoCodec == codec,
                        onClick = { pushVideoCodec = codec },
                        label = { Text(label, maxLines = 1) }
                    )
                }
            }
            if (pushError.isNotBlank()) {
                Text(pushError, color = MaterialTheme.colorScheme.error)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        val parsed = parsePushFields(pushFields, pushVideoCodec, pushSource)
                        if (parsed == null) pushError = "请填写有效数值：宽 320–7680，高 240–4320，帧率 1–120，码率 0–100"
                        else {
                            pushError = ""
                            onApplyPush(parsed)
                        }
                    },
                    modifier = Modifier.weight(1f)
                ) { Text(if (state.pushActive) "应用并重新推流" else "应用推流画质") }
                Button(
                    onClick = {
                        if (state.pushActive) {
                            onStopPush()
                        } else {
                            val parsed = parsePushFields(pushFields, pushVideoCodec, pushSource)
                            if (parsed == null) pushError = "请填写有效数值：宽 320–7680，高 240–4320，帧率 1–120，码率 0–100"
                            else {
                                pushError = ""
                                onStartPush(parsed)
                            }
                        }
                    },
                    modifier = Modifier.weight(1f)
                ) { Text(if (state.pushActive) "停止推流" else "开始推流") }
            }
            if (state.pushActive) {
                Text(
                    "正在推流。修改分辨率、帧率、码率、编码或来源后点“应用并重新推流”会断开重连。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            HorizontalDivider()

            // Keep the user's draft while the sheet is open. A snapshot from the
            // WebView (camera/profile events) must not reset fields or audio-mode
            // selections before the user presses Apply.
            var cameraFields by remember { mutableStateOf(ProfileFields.from(state.camera)) }
            var cameraError by remember { mutableStateOf("") }
            Text("摄像头推流", style = MaterialTheme.typography.titleMedium)
            PresetRow(
                presets = listOf(
                    "720p" to LiveQualityProfile(1280, 720, 30, 0),
                    "1080p" to LiveQualityProfile(1920, 1080, 30, 0),
                    "1440p" to LiveQualityProfile(2560, 1440, 30, 0),
                    "2160p" to LiveQualityProfile(3840, 2160, 30, 0)
                ),
                selected = state.camera,
                onSelect = { cameraFields = ProfileFields.from(it) }
            )
            QualityFields(
                fields = cameraFields,
                onChange = { cameraFields = it }
            )
            Text(
                "宽/高为像素，帧率 1–120，码率 0 表示自动（最多 100 Mbps）。高度或帧率填 0 表示跟随摄像头；自定义值会被设备能力限制。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (cameraError.isNotBlank()) {
                Text(cameraError, color = MaterialTheme.colorScheme.error)
            }
            OutlinedButton(
                onClick = {
                    val parsed = parseCameraFields(cameraFields)
                    if (parsed == null) cameraError = "请填写有效数值：宽 160–7680，高 0 或 240–4320，帧率 0 或 1–120，码率 0–100"
                    else {
                        cameraError = ""
                        onApplyCamera(parsed)
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("应用摄像头画质") }

            HorizontalDivider()

            var screenFields by remember { mutableStateOf(ProfileFields.from(state.screen)) }
            var screenAudioMode by remember { mutableStateOf(state.screen.audioMode) }
            var screenVideoCodec by remember { mutableStateOf(state.screen.videoCodec) }
            var screenError by remember { mutableStateOf("") }
            Text("手机屏幕共享", style = MaterialTheme.typography.titleMedium)
            Text(
                "画面由 MediaProjection + MediaCodec 原生采集；声音由 Android AudioRecord 采集，经 WebAudio 混音后发送到 LiveKit 麦克风轨。共享音频期间会释放浏览器麦克风，避免设备争抢。系统回放仅支持 Android 10+ 且只采集允许内录的声音；部分 App、DRM 或受保护内容会被系统排除。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            PresetRow(
                presets = listOf(
                    "720p" to LiveOpticalPreset(1280, 720, 30, 4),
                    "1080p" to LiveOpticalPreset(1920, 1080, 30, 6),
                    "1440p" to LiveOpticalPreset(2560, 1440, 30, 12),
                    "2160p" to LiveOpticalPreset(3840, 2160, 30, 24)
                ),
                selected = screenFields,
                onSelect = { screenFields = it }
            )
            QualityFields(
                fields = screenFields,
                onChange = { screenFields = it },
                fpsLabel = "帧率",
                bitrateLabel = "码率 Mbps"
            )
            Text(
                "自定义分辨率（宽 320–7680、高 240–4320）、帧率和码率；画质越高越耗性能与流量。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text("共享音频来源", style = MaterialTheme.typography.titleSmall)
            val modes = listOf(
                "none" to "不带音频",
                "system" to "系统音频",
                "mic" to "仅麦克风",
                "mix" to "系统 + 麦克风"
            )
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                modes.forEach { (mode, label) ->
                    FilterChip(
                        selected = screenAudioMode == mode,
                        onClick = {
                            screenAudioMode = mode
                            // Apply immediately: otherwise this selection only lives in this
                            // sheet's draft state, and starting the share from the bottom bar's
                            // "屏幕" toggle (which reads the last-saved profile, not this draft)
                            // silently falls back to whatever audio mode was saved before.
                            val parsed = parseScreenFields(screenFields, mode, screenVideoCodec)
                            if (parsed != null) {
                                screenError = ""
                                onApplyScreen(parsed)
                            }
                        },
                        label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    )
                }
            }
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                Text(
                    "系统音频采集需要 Android 10 及以上；当前设备只能选择不带音频或仅麦克风。",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall
                )
            }
            Text("视频编码格式", style = MaterialTheme.typography.titleSmall)
            val codecs = listOf(
                "h264" to "H.264",
                "vp8" to "VP8",
                "vp9" to "VP9"
            )
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                codecs.forEach { (codec, label) ->
                    FilterChip(
                        selected = screenVideoCodec == codec,
                        onClick = {
                            screenVideoCodec = codec
                            val parsed = parseScreenFields(screenFields, screenAudioMode, codec)
                            if (parsed != null) {
                                screenError = ""
                                onApplyScreen(parsed)
                            }
                        },
                        label = { Text(label, maxLines = 1) }
                    )
                }
            }
            Text(
                "VP8/VP9 在部分机型上编码效率更高但更耗电，少数旧设备可能不支持；不确定时保持 H.264。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (screenError.isNotBlank()) {
                Text(screenError, color = MaterialTheme.colorScheme.error)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        val parsed = parseScreenFields(screenFields, screenAudioMode, screenVideoCodec)
                        if (parsed == null) screenError = "请填写有效数值：宽 320–7680，高 240–4320，帧率 1–120，码率 0–100"
                        else {
                            screenError = ""
                            onApplyScreen(parsed)
                        }
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Text(if (state.screenSharing) "应用并重启共享" else "应用共享画质")
                }
                Button(
                    onClick = {
                        if (state.screenSharing) {
                            onStopScreen()
                        } else {
                            val parsed = parseScreenFields(screenFields, screenAudioMode, screenVideoCodec)
                            if (parsed == null) screenError = "请填写有效数值：宽 320–7680，高 240–4320，帧率 1–120，码率 0–100"
                            else {
                                screenError = ""
                                onStartScreen(parsed)
                            }
                        }
                    },
                    modifier = Modifier.weight(1f)
                ) { Text(if (state.screenSharing) "停止共享" else "开始共享") }
            }
            if (state.screenSharing) {
                Text(
                    "正在共享屏幕。修改分辨率、帧率、码率或声音来源后点“应用并重启共享”，会重新弹出系统录屏授权并立即生效。可从通知栏停止，也可以点上方“停止共享”。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Spacer(Modifier.height(6.dp))
            TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) { Text("完成") }
        }
    }
}

private data class LiveOpticalPreset(
    val width: Int,
    val height: Int,
    val fps: Int,
    val mbps: Int
)

@Composable
private fun PresetRow(
    presets: List<Pair<String, LiveQualityProfile>>,
    selected: LiveQualityProfile,
    onSelect: (LiveQualityProfile) -> Unit
) {
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        presets.forEach { (label, profile) ->
            FilterChip(
                selected = selected.width == profile.width && selected.height == profile.height &&
                    selected.fps == profile.fps && selected.mbps == profile.mbps,
                onClick = { onSelect(profile) },
                label = { Text(label, maxLines = 1) }
            )
        }
    }
}

@Composable
private fun PresetRow(
    presets: List<Pair<String, LiveOpticalPreset>>,
    selected: ProfileFields,
    onSelect: (ProfileFields) -> Unit
) {
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        presets.forEach { (label, preset) ->
            val profile = ProfileFields(
                preset.width.toString(), preset.height.toString(),
                preset.fps.toString(), preset.mbps.toString()
            )
            FilterChip(
                selected = selected == profile,
                onClick = { onSelect(profile) },
                label = { Text(label, maxLines = 1) }
            )
        }
    }
}

@Composable
private fun QualityFields(
    fields: ProfileFields,
    onChange: (ProfileFields) -> Unit,
    fpsLabel: String = "帧率",
    bitrateLabel: String = "码率 Mbps"
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        NumberField("宽度 px", fields.width, Modifier.weight(1f)) {
            onChange(fields.copy(width = it))
        }
        NumberField("高度 px", fields.height, Modifier.weight(1f)) {
            onChange(fields.copy(height = it))
        }
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        NumberField(fpsLabel, fields.fps, Modifier.weight(1f)) {
            onChange(fields.copy(fps = it))
        }
        NumberField(bitrateLabel, fields.mbps, Modifier.weight(1f)) {
            onChange(fields.copy(mbps = it))
        }
    }
}

@Composable
private fun NumberField(
    label: String,
    value: String,
    modifier: Modifier,
    onChange: (String) -> Unit
) {
    OutlinedTextField(
        value = value,
        onValueChange = { raw -> onChange(raw.filter { it.isDigit() }.take(7)) },
        label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = modifier
    )
}

private fun parseCameraFields(fields: ProfileFields): LiveQualityProfile? {
    val width = fields.width.toIntOrNull() ?: return null
    val height = fields.height.toIntOrNull() ?: return null
    val fps = fields.fps.toIntOrNull() ?: return null
    val mbps = fields.mbps.toIntOrNull() ?: return null
    if (width !in 160..7680) return null
    if (height != 0 && height !in 240..4320) return null
    if (fps != 0 && fps !in 1..120) return null
    if (mbps !in 0..100) return null
    return LiveQualityProfile(width, height, fps, mbps).normalized()
}

private fun parsePushFields(fields: ProfileFields, videoCodec: String, source: String): LivePushQualityProfile? {
    val width = fields.width.toIntOrNull() ?: return null
    val height = fields.height.toIntOrNull() ?: return null
    val fps = fields.fps.toIntOrNull() ?: return null
    val mbps = fields.mbps.toIntOrNull() ?: return null
    if (width !in 320..7680) return null
    if (height !in 240..4320) return null
    if (fps !in 1..120) return null
    if (mbps !in 0..100) return null
    return LivePushQualityProfile(width, height, fps, mbps, videoCodec, source).normalized()
}

private fun parseScreenFields(fields: ProfileFields, audioMode: String, videoCodec: String = "h264"): LiveScreenQualityProfile? {
    val width = fields.width.toIntOrNull() ?: return null
    val height = fields.height.toIntOrNull() ?: return null
    val fps = fields.fps.toIntOrNull() ?: return null
    val mbps = fields.mbps.toIntOrNull() ?: return null
    if (width !in 320..7680) return null
    if (height !in 240..4320) return null
    if (fps !in 1..120) return null
    if (mbps !in 0..100) return null
    return LiveScreenQualityProfile(width, height, fps, mbps, audioMode, videoCodec).normalized()
}
