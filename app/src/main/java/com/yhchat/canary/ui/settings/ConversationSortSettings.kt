package com.yhchat.canary.ui.settings

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.graphicsLayer
import com.yhchat.canary.ui.components.rememberBooleanPreference
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.yhchat.canary.ui.components.rememberSharedPreferences
import com.yhchat.canary.ui.conversation.ConversationSort
import com.yhchat.canary.ui.conversation.rememberConversationSort
import com.yhchat.canary.ui.conversation.rememberPinDragEnabled
import sh.calvin.reorderable.ReorderableCollectionItemScope
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

@Composable
internal fun ConversationSortSettings(
    quickAccess: Boolean = false,
    legacyPinOrder: Boolean? = null,
    onLegacyPinOrderChange: (Boolean) -> Unit = {},
    updatingPins: Boolean = false
) {
    val settings = rememberConversationSort()
    val prefs = rememberSharedPreferences(ConversationSort.PREFS)
    val dragEnabled by rememberPinDragEnabled()
    val showPins by rememberBooleanPreference(ConversationSort.PREFS, "show_sticky_conversations", true)
    val order = settings.order
    fun move(from: Int, to: Int) {
        val updated = order.toMutableList().apply { add(to, removeAt(from)) }
        prefs.edit().putString(ConversationSort.ORDER, updated.joinToString(",") { it.id }).apply()
    }
    val ruleListState = rememberLazyListState()
    val reorderState = rememberReorderableLazyListState(ruleListState) { from, to ->
        move(from.index, to.index)
    }

    SettingsGroup(title = "会话列表 - 排序", items = buildList {
        if (quickAccess) add {
            SettingsSwitchItem(Icons.Default.PushPin, "显示置顶会话", "在消息页顶部显示置顶区", showPins,
                { prefs.edit().putBoolean("show_sticky_conversations", it).apply() })
        }
        add {
            SettingsSwitchItem(
                icon = Icons.Default.PushPin,
                title = "置顶会话自由排序",
                subtitle = when {
                    !showPins -> "先开启「显示置顶会话」才能拖动"
                    !dragEnabled -> "关闭拖动，按服务器顺序显示"
                    legacyPinOrder == true -> "长按拖动置顶会话，顺序仅在本机生效"
                    quickAccess -> "长按拖动置顶会话，松手后同步到服务器"
                    else -> "长按会话拖到置顶区，拖动已置顶项可换位"
                },
                checked = dragEnabled, enabled = showPins && !updatingPins,
                onCheckedChange = { prefs.edit().putBoolean(ConversationSort.PIN_DRAG, it).apply() }
            )
        }
        if (legacyPinOrder != null && dragEnabled) add {
            SettingsSwitchItem(
                icon = Icons.Default.DragHandle,
                title = "使用旧版本机排序",
                subtitle = "仅本账号生效。关闭后使用服务器顺序，不上传旧排序。",
                checked = legacyPinOrder, enabled = showPins && !updatingPins,
                onCheckedChange = onLegacyPinOrderChange
            )
        }
        add {
            SettingsSwitchItem(
                icon = Icons.AutoMirrored.Filled.List,
                title = "会话排序",
                subtitle = if (settings.enabled) "拖动规则左侧把手调整优先级；关闭单项会跳过该规则。" else "关闭时沿用原有顺序，仅在本机生效。",
                checked = settings.enabled,
                onCheckedChange = { prefs.edit().putBoolean(ConversationSort.ENABLED, it).apply() }
            )
        }
        if (settings.enabled) {
            add {
                LazyColumn(state = ruleListState, modifier = Modifier.fillMaxWidth().height(64.dp * order.size)) {
                    itemsIndexed(order, key = { _, rule -> rule.id }) { _, rule ->
                        ReorderableItem(reorderState, key = rule.id) { isDragging ->
                            ConversationRuleRow(
                                rule = rule,
                                checked = rule.id !in settings.disabled,
                                dragging = isDragging,
                                onCheckedChange = { checked ->
                                    val disabled = if (checked) settings.disabled - rule.id else settings.disabled + rule.id
                                    prefs.edit().putString(ConversationSort.DISABLED, disabled.joinToString(",")).apply()
                                }
                            )
                        }
                    }
                }
            }
            add {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "普通和免打扰只区分未读消息。按顺序比较，时间越新越靠前，置顶区不变。", Modifier.weight(1f),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    TextButton(onClick = {
                        prefs.edit().remove(ConversationSort.ORDER).remove(ConversationSort.DISABLED).apply()
                    }) { Text("恢复默认") }
                }
            }
        }
    })
}

@Composable
private fun ReorderableCollectionItemScope.ConversationRuleRow(
    rule: com.yhchat.canary.ui.conversation.ConversationRule,
    checked: Boolean,
    dragging: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().height(64.dp)
            .graphicsLayer { alpha = if (dragging) .82f else 1f }
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            Icons.Default.DragHandle,
            contentDescription = "拖动排序${rule.label}",
            modifier = Modifier.draggableHandle().padding(end = 10.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(rule.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
