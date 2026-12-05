package com.yhchat.canary.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.yhchat.canary.data.local.AvatarFrameStore
import java.io.File

/** 与历史设置保持兼容；没有导入并选中资源时只显示头像。 */
const val AvatarFramePrefsKey = "show_avatar_frame"

/** 聊天使用当前选中的本地资源与其独立保存的尺寸。 */
@Composable
fun FramedAvatar(
    avatarSize: Dp,
    showFrame: Boolean,
    modifier: Modifier = Modifier,
    frameScale: Float? = null,
    reserveFrameSpace: Boolean = true,
    avatar: @Composable () -> Unit
) {
    val context = LocalContext.current
    val store = remember(context.applicationContext) { AvatarFrameStore.getInstance(context) }
    val state by store.state.collectAsStateWithLifecycle()
    val selected = state.selected.takeIf { showFrame }
    AvatarFrameLayout(
        avatarSize = avatarSize,
        frameFile = selected?.let(store::fileFor),
        frameScale = frameScale ?: selected?.scale ?: AvatarFrameStore.DEFAULT_SCALE,
        modifier = modifier,
        reserveFrameSpace = reserveFrameSpace,
        avatar = avatar
    )
}

/**
 * 设置预览和聊天共享同一套叠加几何关系。等比完整显示资源，不裁剪透明边缘。
 * frameScale 表示框画布的最长边 / 头像直径，而不是在已经放大的图上再次缩放。
 */
@Composable
fun AvatarFrameLayout(
    avatarSize: Dp,
    frameFile: File?,
    modifier: Modifier = Modifier,
    frameScale: Float = AvatarFrameStore.DEFAULT_SCALE,
    reserveFrameSpace: Boolean = true,
    avatar: @Composable () -> Unit
) {
    val scale = frameScale.takeIf { it.isFinite() }
        ?.coerceIn(AvatarFrameStore.MIN_SCALE, AvatarFrameStore.MAX_SCALE)
        ?: AvatarFrameStore.DEFAULT_SCALE
    val frameSize = avatarSize * scale
    Box(
        modifier = modifier.size(if (frameFile != null && reserveFrameSpace) maxOf(avatarSize, frameSize) else avatarSize),
        contentAlignment = Alignment.Center
    ) {
        avatar()
        if (frameFile != null) {
            AsyncImage(
                model = frameFile,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.requiredSize(frameSize)
            )
        }
    }
}
