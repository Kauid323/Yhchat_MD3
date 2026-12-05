package com.yhchat.canary.ui.settings

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

/** 搜索指定的具体设置行；分组区分同页中同名的设置。 */
internal data class SettingsHighlightTarget(
    val title: String,
    val section: String? = null
)

internal val LocalSettingsHighlightTarget =
    compositionLocalOf<SettingsHighlightTarget?> { null }

internal val LocalSettingsHighlightSection = compositionLocalOf<String?> { null }

internal const val SettingsHighlightDurationMillis = 1800L

internal fun SettingsHighlightTarget?.matches(title: String, section: String?): Boolean =
    this?.title == title && (this.section == null || this.section == section)

/** 等目标行完成布局并滚入可见区域后，再开始短暂高亮。 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun Modifier.settingsSearchHighlight(title: String): Modifier {
    val target = LocalSettingsHighlightTarget.current
    val active = target.matches(title, LocalSettingsHighlightSection.current)
    val requester = remember { BringIntoViewRequester() }
    var placed by remember { mutableStateOf(false) }
    var highlighted by remember { mutableStateOf(false) }

    LaunchedEffect(target, active) {
        highlighted = false
        if (active) {
            snapshotFlow { placed }.first { it }
            withFrameNanos { }
            requester.bringIntoView()
            highlighted = true
            delay(SettingsHighlightDurationMillis)
            highlighted = false
        }
    }

    val alpha by animateFloatAsState(
        targetValue = if (highlighted) 1f else 0f,
        animationSpec = tween(durationMillis = 220),
        label = "settingsSearchHighlightAlpha"
    )
    return this
        .bringIntoViewRequester(requester)
        .onGloballyPositioned { placed = true }
        .clip(RoundedCornerShape(4.dp))
        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f * alpha))
}

/** 页面保留定位目标；高亮倒计时由已滚入视野的目标行管理。 */
@Composable
internal fun SettingsHighlightProvider(
    title: String?,
    section: String? = null,
    content: @Composable () -> Unit
) {
    androidx.compose.runtime.CompositionLocalProvider(
        LocalSettingsHighlightTarget provides title?.let { SettingsHighlightTarget(it, section) },
        content = content
    )
}
