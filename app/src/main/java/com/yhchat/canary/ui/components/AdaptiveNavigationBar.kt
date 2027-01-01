package com.yhchat.canary.ui.components

import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import com.yhchat.canary.data.model.NavigationItem

/**
 * 自适应导航栏 - LibChecker风格
 * 
 * 特点：
 * - 大屏设备显示侧边导航栏（NavigationRail）
 * - 小屏设备显示底部导航栏（NavigationBar）
 * - 底栏的滚动隐藏动画由主页面与内容区域同步控制
 * - Material Design 3 风格
 *
 * @param badgeItemIds 需要在图标右上角显示红点的导航项 id 集合
 */
@Composable
fun AdaptiveNavigationBar(
    currentScreen: String,
    visibleItems: List<NavigationItem>,
    onScreenChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    badgeItemIds: Set<String> = emptySet()
) {
    val configuration = LocalConfiguration.current
    val forceDisableLargeScreenMode by rememberBooleanPreference(
        preferencesName = "layout_settings",
        key = "force_disable_large_screen_mode",
        defaultValue = false
    )
    val isLargeScreen = isLargeScreenLayout(
        configuration = configuration,
        forceDisableLargeScreenMode = forceDisableLargeScreenMode
    )
    
    if (isLargeScreen) {
        // 侧边导航栏 - 平板模式
        NavigationRailBar(
            currentScreen = currentScreen,
            visibleItems = visibleItems,
            onScreenChange = onScreenChange,
            modifier = modifier,
            badgeItemIds = badgeItemIds
        )
    } else {
        BottomNavigationBar(
            currentScreen = currentScreen,
            visibleItems = visibleItems,
            onScreenChange = onScreenChange,
            modifier = modifier,
            badgeItemIds = badgeItemIds
        )
    }
}

/**
 * 导航项图标，[hasBadge] 为 true 时在右上角叠一个红点
 */
@Composable
private fun NavItemIcon(
    item: NavigationItem,
    hasBadge: Boolean
) {
    if (hasBadge) {
        BadgedBox(badge = { Badge() }) {
            Icon(item.getIcon(), contentDescription = item.title)
        }
    } else {
        Icon(item.getIcon(), contentDescription = item.title)
    }
}

/**
 * 侧边导航栏 - 用于大屏设备
 */
@Composable
private fun NavigationRailBar(
    currentScreen: String,
    visibleItems: List<NavigationItem>,
    onScreenChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    badgeItemIds: Set<String> = emptySet()
) {
    NavigationRail(
        modifier = modifier
            .widthIn(min = 88.dp)
            .fillMaxHeight()
    ) {
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
            Spacer(Modifier.height(16.dp))

            visibleItems.forEach { item ->
                NavigationRailItem(
                    icon = { NavItemIcon(item, item.id in badgeItemIds) },
                    label = { Text(item.title, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) },
                    alwaysShowLabel = false,
                    selected = currentScreen == item.id,
                    onClick = {
                        onScreenChange(item.id)
                    }
                )
            }
        }
    }
}

/**
 * 由 NavigationBar 在背景内部处理系统栏边距，隐藏时连同这段背景一起移出。
 */
@Composable
private fun BottomNavigationBar(
    currentScreen: String,
    visibleItems: List<NavigationItem>,
    onScreenChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    badgeItemIds: Set<String> = emptySet()
) {
    NavigationBar(modifier = modifier) {
        visibleItems.forEach { item ->
            NavigationBarItem(
                icon = { NavItemIcon(item, item.id in badgeItemIds) },
                label = { Text(item.title) },
                selected = currentScreen == item.id,
                onClick = {
                    onScreenChange(item.id)
                }
            )
        }
    }
}

/**
 * 带渐变效果的底部导航栏
 */
@Composable
fun GradientBottomNavigationBar(
    currentScreen: String,
    visibleItems: List<NavigationItem>,
    onScreenChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    isVisible: Boolean = true
) {
    // 使用Material风格的tween动画
    val offsetY by animateDpAsState(
        targetValue = if (isVisible) 0.dp else 100.dp,
        animationSpec = tween(
            durationMillis = 400,
            easing = LinearOutSlowInEasing
        ),
        label = "navBarOffset"
    )
    
    Surface(
        modifier = modifier.offset(y = offsetY),
        shadowElevation = 8.dp,
        color = MaterialTheme.colorScheme.surface
    ) {
        NavigationBar {
            visibleItems.forEach { item ->
                NavigationBarItem(
                    icon = { Icon(item.getIcon(), contentDescription = item.title) },
                    label = { Text(item.title) },
                    selected = currentScreen == item.id,
                    onClick = {
                        onScreenChange(item.id)
                    }
                )
            }
        }
    }
}
