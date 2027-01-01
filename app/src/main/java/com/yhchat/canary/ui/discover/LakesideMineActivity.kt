@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.yhchat.canary.ui.discover

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.hilt.navigation.compose.hiltViewModel
import dagger.hilt.android.AndroidEntryPoint
import com.yhchat.canary.ui.base.SystemBarUtils
import com.yhchat.canary.ui.base.TransitionActivity
import com.yhchat.canary.ui.theme.YhchatCanaryTheme

@AndroidEntryPoint
class LakesideMineActivity : TransitionActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        SystemBarUtils.setupTransparentSystemBars(this)
        setContent {
            val model: LakesideMineViewModel = hiltViewModel()
            YhchatCanaryTheme { LakesideMineScreen(model, onBack = { finish() }) }
        }
    }
}

@Composable
private fun LakesideMineScreen(model: LakesideMineViewModel, onBack: () -> Unit) {
    val state by model.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    Scaffold(topBar = {
        TopAppBar(
            title = { Text("我发布的") },
            navigationIcon = {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回") }
            },
            actions = {
                IconButton(onClick = model::refresh, enabled = !state.loading) { Icon(Icons.Default.Refresh, "刷新") }
            }
        )
    }) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            if (state.cards.isEmpty()) {
                when {
                    state.loading -> CenteredFeedState("正在加载我的发布…", loading = true)
                    state.error != null -> CenteredFeedState(state.error.orEmpty(), onRetry = model::refresh)
                    else -> CenteredFeedState("还没有在湖畔发布过内容")
                }
            } else {
                val entrance = rememberLakesideEntrance()
                LazyVerticalStaggeredGrid(
                    columns = StaggeredGridCells.Adaptive(144.dp),
                    contentPadding = PaddingValues(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalItemSpacing = 12.dp,
                    modifier = Modifier.fillMaxSize()
                ) {
                    itemsIndexed(state.cards, key = { _, card -> card.id }) { index, card ->
                        LakesideFeedCard(card, Modifier.animateItem().lakesideEntrance(entrance, index)) {
                            LakesideDetailActivity.start(context, card.id)
                        }
                    }
                    item(span = StaggeredGridItemSpan.FullLine) {
                        Column(Modifier.fillMaxWidth().padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            when {
                                state.loading -> CircularProgressIndicator()
                                state.error != null -> {
                                    Text(state.error.orEmpty())
                                    TextButton(onClick = model::refresh) { Text("重新加载") }
                                }
                                state.more -> TextButton(onClick = model::more) { Text("加载更多") }
                            }
                        }
                    }
                }
            }
        }
    }
}
