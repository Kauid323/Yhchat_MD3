package com.yhchat.canary.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

internal val LocalMarkdownTabSelections = compositionLocalOf<SnapshotStateMap<String, String>?> { null }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MarkdownTabsContent(group: MarkdownTabs, body: @Composable (String) -> Unit) {
    val shared = LocalMarkdownTabSelections.current
    val default = group.tabs.firstOrNull { it.active } ?: group.tabs.firstOrNull() ?: return
    var local by remember(group) { mutableStateOf(default.value) }
    val selected = group.id?.let { shared?.get(it) } ?: local
    val selectedIndex = group.tabs.indexOfFirst { it.value == selected }.takeIf { it >= 0 }
        ?: group.tabs.indexOf(default)
    Column(Modifier.fillMaxWidth()) {
        PrimaryScrollableTabRow(selectedTabIndex = selectedIndex, edgePadding = 0.dp) {
            group.tabs.forEachIndexed { index, item ->
                Tab(
                    selected = index == selectedIndex,
                    onClick = {
                        local = item.value
                        if (group.id != null && shared != null) shared[group.id] = item.value
                    },
                    text = { Text(item.title) }
                )
            }
        }
        body(group.tabs[selectedIndex].content)
    }
}
