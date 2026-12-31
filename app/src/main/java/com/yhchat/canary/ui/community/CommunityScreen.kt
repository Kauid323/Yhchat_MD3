package com.yhchat.canary.ui.community

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel

/**
 * 社区界面
 */
@Composable
fun CommunityScreen(
    modifier: Modifier = Modifier,
    viewModel: CommunityViewModel = hiltViewModel(),
    navigationState: com.yhchat.canary.ui.components.ScrollAwareNavigationState? = null
) {
    // 显示社区标签页界面
    CommunityTabScreen(
        viewModel = viewModel,
        modifier = modifier,
        navigationState = navigationState
    )
}
