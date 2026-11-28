package com.yhchat.canary.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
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

@Composable
internal fun MarkdownTabsContent(group: MarkdownTabs, body: @Composable (String) -> Unit) {
    val shared = LocalMarkdownTabSelections.current
    val default = group.tabs.firstOrNull { it.active } ?: group.tabs.firstOrNull() ?: return
    var local by remember(group) { mutableStateOf(default.value) }
    val selected = group.id?.let { shared?.get(it) } ?: local
    val tab = group.tabs.firstOrNull { it.value == selected } ?: default
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
            group.tabs.forEach { item ->
                FilterChip(
                    selected = item === tab,
                    onClick = {
                        local = item.value
                        if (group.id != null && shared != null) shared[group.id] = item.value
                    },
                    label = { Text(item.title) },
                    modifier = Modifier.padding(end = 8.dp)
                )
            }
        }
        body(tab.content)
    }
}
